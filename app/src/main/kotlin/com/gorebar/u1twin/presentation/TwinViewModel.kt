package com.gorebar.u1twin.presentation

import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gorebar.u1twin.domain.gcode.Feature
import com.gorebar.u1twin.domain.gcode.Toolpath
import com.gorebar.u1twin.domain.model.CommandRejectedException
import com.gorebar.u1twin.domain.model.PrintFile
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.model.Printer
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.domain.model.PrinterLink
import com.gorebar.u1twin.domain.model.PrinterSource
import com.gorebar.u1twin.domain.model.Vec3
import com.gorebar.u1twin.domain.model.pickObject
import com.gorebar.u1twin.domain.motion.MotionSample
import com.gorebar.u1twin.domain.motion.MotionTimeline
import com.gorebar.u1twin.domain.motion.PathTracker
import com.gorebar.u1twin.domain.repository.PrinterRepository
import com.gorebar.u1twin.domain.repository.SettingsRepository
import com.gorebar.u1twin.twin3d.CameraMode
import com.gorebar.u1twin.twin3d.ColorMode
import com.gorebar.u1twin.twin3d.nowSeconds
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

abstract class TwinViewModel : ViewModel() {
    abstract val viewState: StateFlow<ViewState>

    /** Read by the renderer on every frame, outside of the view state. */
    abstract val motion: MotionTimeline

    /** Null while there is nothing live to show. The camera is on only while collected. */
    abstract val webcam: Flow<ImageBitmap?>
    abstract fun onEvent(event: Event)

    sealed interface Event {
        /** Null goes back to live. */
        data class LayerPicked(val layer: Int?) : Event
        data class CameraPicked(val mode: CameraMode) : Event
        data class ColorPicked(val mode: ColorMode) : Event
        data class FeatureToggled(val feature: Feature) : Event
        data object GhostToggled : Event
        data object ChangePrinter : Event
        data class WatchPicked(val watch: Boolean) : Event

        /** Asks the printer for something. One thing at a time. */
        data class Send(val command: PrinterCommand) : Event
        data object ErrorShown : Event

        /** A tap on the 3D view, as a ray in bed millimetres. */
        data class Tapped(val origin: Vec3, val direction: Vec3) : Event
        data class PiecePicked(val name: String?) : Event

        /** Shows a stored file instead of the live print; null goes back. */
        data class PreviewPicked(val preview: Preview?) : Event
    }

    /** [stoppedAt] is the filament, in mm, that a failed print had used. */
    data class Preview(val file: PrintFile, val headByTool: Map<Int, Int>, val stoppedAt: Float? = null)

    enum class Link { CONNECTING, ONLINE, OFFLINE }

    data class UpcomingChange(val head: Int, val layer: Int, val minutes: Int?)

    data class View(
        val layer: Int? = null,
        val camera: CameraMode = CameraMode.FREE,
        val color: ColorMode = ColorMode.FILAMENT,
        val hiddenFeatures: Set<Feature> = emptySet(),
        val ghost: Boolean = true,
        /** Name of the highlighted piece. */
        val piece: String? = null,
    )

    data class Model(
        val toolpath: Toolpath? = null,
        /** 0..1 while downloading or about to try again, null otherwise. */
        val loading: Float? = null,
        val failed: Boolean = false,
        /** Grams this print takes from each physical head. */
        val gramsByHead: Map<Int, Float> = emptyMap(),
    )

    data class ViewState(
        val link: Link = Link.CONNECTING,
        /** Last known state; kept while reconnecting. */
        val printer: Printer? = null,
        val model: Model = Model(),
        val view: View = View(),
        val remainingMinutes: Int? = null,
        val upcomingChanges: List<UpcomingChange> = emptyList(),
        val isDemo: Boolean = false,
        /** Follow prints with the app closed. */
        val watching: Boolean = false,
        /** Waiting for the printer to do what it was told. */
        val sending: Boolean = false,
        /** Why the last command failed; empty if there is no explanation. */
        val error: String? = null,
        val preview: Preview? = null,
    ) {
        val busy: Boolean get() = printer?.status == PrintStatus.PRINTING || printer?.status == PrintStatus.PAUSED
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class TwinViewModelImpl(
    private val settings: SettingsRepository,
    private val printers: PrinterRepository,
) : TwinViewModel() {
    override val motion = MotionTimeline()

    override val webcam = settings.source.flatMapLatest { source ->
        if (source == null) flowOf(null) else printers.camera(source)
            .map<ByteArray, ImageBitmap?> { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
            .retryWhen { error, _ ->
                // A frozen picture must not pass for a live one.
                emit(null)
                delay(RETRY_MS)
                error is IOException
            }
    }.flowOn(Dispatchers.Default)

    private data class Session(
        val source: PrinterSource? = null,
        val link: Link = Link.CONNECTING,
        val printer: Printer? = null,
        /** Last point of the toolpath known to be printed. */
        val point: Int = 0,
        val sending: Boolean = false,
        val error: String? = null,
        val preview: Preview? = null,
    )

    private val session = MutableStateFlow(Session())
    private val model = MutableStateFlow(Model())
    private val view = MutableStateFlow(View())

    private var tracker: PathTracker? = null
    private var loadJob: Job? = null
    private var loadedFile = ""

    private val links = settings.source.flatMapLatest { source ->
        reset(source)
        if (source == null) emptyFlow() else printers.observe(source).onEach { onLink(source, it) }
    }

    // The connection lives only while the screen is visible.
    override val viewState = channelFlow {
        launch { links.collect() }
        combine(session, model, view, settings.watchPrints, ::toViewState).collect { send(it) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ViewState())

    override fun onEvent(event: Event) {
        when (event) {
            is Event.LayerPicked -> view.update { it.copy(layer = event.layer) }
            is Event.CameraPicked -> view.update { it.copy(camera = event.mode) }
            is Event.ColorPicked -> view.update { it.copy(color = event.mode) }
            is Event.FeatureToggled -> view.update {
                val hidden = it.hiddenFeatures
                it.copy(hiddenFeatures = if (event.feature in hidden) hidden - event.feature else hidden + event.feature)
            }
            Event.GhostToggled -> view.update { it.copy(ghost = !it.ghost) }
            is Event.WatchPicked -> viewModelScope.launch { settings.setWatchPrints(event.watch) }
            is Event.Send -> send(event.command)
            Event.ErrorShown -> session.update { it.copy(error = null) }
            is Event.Tapped -> {
                val printer = session.value.printer
                val piece = if (!viewState.value.busy || session.value.preview != null || printer == null) null else {
                    pickObject(printer.objects, event.origin, event.direction, model.value.toolpath?.bounds?.maxZ ?: 0f)
                }
                view.update { it.copy(piece = piece?.name) }
            }
            is Event.PiecePicked -> view.update { it.copy(piece = event.name) }
            is Event.PreviewPicked -> preview(event.preview)
            Event.ChangePrinter -> viewModelScope.launch { settings.setSource(null) }
        }
    }

    private fun send(command: PrinterCommand) {
        val source = session.value.source ?: return
        if (session.value.sending) return
        session.update { it.copy(sending = true, error = null) }
        viewModelScope.launch {
            val error = try {
                printers.send(source, command)
                if (command is PrinterCommand.Start) preview(null)
                if (command is PrinterCommand.ExcludeObject) view.update { it.copy(piece = null) }
                null
            } catch (e: IOException) {
                Log.w(TAG, "Command", e)
                (e as? CommandRejectedException)?.message.orEmpty()
            }
            session.update { it.copy(sending = false, error = error) }
        }
    }

    private fun preview(preview: Preview?) {
        val source = session.value.source ?: return
        if (session.value.preview == preview) return
        session.update { it.copy(preview = preview) }
        load(source, preview?.file?.path ?: session.value.printer?.fileName.orEmpty())
    }

    private fun reset(source: PrinterSource?) {
        if (session.value.source == source) return
        loadJob?.cancel()
        loadedFile = ""
        tracker = null
        motion.clear()
        model.value = Model()
        view.value = View()
        session.value = Session(source)
    }

    private fun onLink(source: PrinterSource, link: PrinterLink) {
        when (link) {
            PrinterLink.Connecting -> session.update { it.copy(link = Link.CONNECTING) }
            is PrinterLink.Offline -> session.update { it.copy(link = Link.OFFLINE) }
            is PrinterLink.Online -> onPrinter(source, link.printer)
        }
    }

    private fun onPrinter(source: PrinterSource, printer: Printer) {
        val previous = session.value.printer
        // The same name can hold a new model: a restarted clock means a new print.
        val restarted = source != PrinterSource.Demo && previous != null &&
            printer.totalDuration < previous.totalDuration - 1
        if (session.value.preview != null) return session.update { it.copy(link = Link.ONLINE, printer = printer) }
        if (printer.fileName != loadedFile || restarted) load(source, printer.fileName)

        val path = model.value.toolpath
        val position = printer.position
        val distance = tracker?.locate(position.x, position.y, printer.filePosition) ?: Double.NaN
        val readPoint = path?.pointAtOffset(printer.filePosition)?.coerceAtLeast(0) ?: 0
        val read = path?.distanceAt(readPoint) ?: 0.0
        motion.push(
            MotionSample(printer.eventTime, position.x, position.y, position.z, distance, printer.activeHead, read),
            nowSeconds(),
        )
        session.update {
            it.copy(
                link = Link.ONLINE,
                printer = printer,
                point = when {
                    path == null -> 0
                    distance.isNaN() -> if (it.point == 0) readPoint else it.point.coerceAtMost(path.size - 1)
                    else -> path.pointAtDistance(distance)
                },
            )
        }
    }

    private fun load(source: PrinterSource, fileName: String) {
        loadedFile = fileName
        loadJob?.cancel()
        tracker = null
        model.value = Model()
        motion.clear()
        session.update { it.copy(point = 0) }
        view.update { it.copy(layer = null, piece = null) }
        if (fileName.isEmpty()) return
        loadJob = viewModelScope.launch {
            model.value = Model(loading = 0f)
            while (true) {
                try {
                    val path = printers.loadToolpath(source, fileName) { progress ->
                        // One update per percent is plenty.
                        model.update { if (progress - (it.loading ?: 0f) >= .01f) it.copy(loading = progress, failed = false) else it }
                    }
                    tracker = PathTracker(path)
                    model.value = Model(toolpath = path)
                    session.value.preview?.let { preview ->
                        view.update { it.copy(layer = preview.stoppedAt?.let(path::layerAtFilament) ?: path.layerCount) }
                    }
                    break
                } catch (e: IOException) {
                    Log.w(TAG, "Toolpath", e)
                    model.value = Model(loading = 0f, failed = true)
                    delay(RETRY_MS)
                } catch (e: OutOfMemoryError) {
                    Log.w(TAG, "Toolpath too big", e)
                    model.value = Model(failed = true)
                    return@launch
                }
            }
            // Nice to have: the twin works without it.
            val grams = try {
                printers.filamentGrams(source, fileName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                Log.w(TAG, "Metadata", e)
                return@launch
            }
            val printer = session.value.printer ?: return@launch
            val byHead = grams.withIndex().groupBy({ printer.headFor(it.index) }, { it.value }).mapValues { it.value.sum() }
            model.update { it.copy(gramsByHead = byHead) }
        }
    }

    private fun toViewState(session: Session, model: Model, view: View, watching: Boolean): ViewState {
        val preview = session.preview
        // A preview wears the colours of the heads it would be printed with.
        val printer = if (preview == null) session.printer else {
            session.printer?.copy(toolMap = List(32) { preview.headByTool[it] ?: it }, objects = emptyList(), excludedObjects = emptySet())
        }
        val path = model.toolpath
        val busy = printer?.status == PrintStatus.PRINTING || printer?.status == PrintStatus.PAUSED
        val speed = printer?.speedFactor?.coerceAtLeast(.1f) ?: 1f
        val remaining = if (busy && preview == null) path?.remainingMinutesAt(session.point) else null
        return ViewState(
            link = session.link,
            printer = printer,
            model = model,
            view = view,
            remainingMinutes = remaining?.let { (it / speed).roundToInt() },
            upcomingChanges = if (printer == null || path == null || !busy || preview != null) emptyList() else {
                // toolChanges is sorted by point.
                val first = path.toolChanges.binarySearchBy(session.point + 1) { it.point }.let { if (it < 0) -it - 1 else it }
                path.toolChanges.drop(first).take(UPCOMING).map { change ->
                    val then = path.remainingMinutesAt(change.point)
                    UpcomingChange(
                        head = printer.headFor(change.tool),
                        layer = change.layer,
                        minutes = if (then == null || remaining == null) null else ((remaining - then) / speed).roundToInt(),
                    )
                }
            },
            watching = watching,
            isDemo = session.source == PrinterSource.Demo,
            sending = session.sending,
            error = session.error,
            preview = preview,
        )
    }

    private companion object {
        const val TAG = "U1Twin"
        const val RETRY_MS = 5_000L
        const val UPCOMING = 8
    }
}
