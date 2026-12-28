package com.gorebar.u1twin.presentation

import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.gorebar.u1twin.domain.model.LocalFile
import com.gorebar.u1twin.domain.model.PastPrint
import com.gorebar.u1twin.domain.model.PrintFile
import com.gorebar.u1twin.domain.model.PrintResult
import com.gorebar.u1twin.domain.model.PrinterSource
import com.gorebar.u1twin.domain.repository.PrinterRepository
import com.gorebar.u1twin.domain.repository.SettingsRepository
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Files stored in the printer and what it has printed. */
abstract class LibraryViewModel : ViewModel() {
    abstract val viewState: StateFlow<ViewState>
    abstract fun onEvent(event: Event)

    /** Null if there is none. */
    abstract suspend fun picture(path: String): ImageBitmap?

    sealed interface Event {
        data object Refresh : Event
        data class Upload(val file: LocalFile) : Event
        data object UploadShown : Event
    }

    enum class UploadError { NOT_GCODE, FAILED }

    data class Totals(val prints: Int, val hours: Int, val grams: Float, val successPercent: Int)

    data class ViewState(
        /** Null until loaded. */
        val files: List<PrintFile>? = null,
        val history: List<PastPrint>? = null,
        val totals: Totals? = null,
        val failed: Boolean = false,
        /** 0..1 while sending a file. */
        val uploading: Float? = null,
        val uploadError: UploadError? = null,
        /** Path of the file just sent, until it is shown. */
        val uploaded: String? = null,
    )
}

class LibraryViewModelImpl(
    private val settings: SettingsRepository,
    private val printers: PrinterRepository,
) : LibraryViewModel() {
    override val viewState = MutableStateFlow(ViewState())
    private val pictures = LruCache<String, ImageBitmap>(60)
    private var source: PrinterSource? = null
    private var job: Job? = null

    override fun onEvent(event: Event) {
        when (event) {
            Event.Refresh -> refresh()
            is Event.Upload -> upload(event.file)
            Event.UploadShown -> viewState.update { it.copy(uploaded = null, uploadError = null) }
        }
    }

    private fun refresh() {
        job?.cancel()
        job = viewModelScope.launch {
            val current = settings.source.first() ?: return@launch
            if (current != source) {
                source = current
                viewState.update { it.copy(files = null, history = null, totals = null) }
            }
            // A file sliced again keeps its name but not its picture.
            pictures.evictAll()
            viewState.update { it.copy(failed = false) }
            try {
                coroutineScope {
                    val files = async { printers.files(current) }
                    val history = printers.history(current)
                    val stored = files.await()
                    viewState.update { it.copy(files = stored, history = history, totals = totals(history)) }
                }
            } catch (e: IOException) {
                Log.w("U1Twin", "Library", e)
                viewState.update { it.copy(failed = true) }
            }
        }
    }

    private fun upload(file: LocalFile) {
        if (viewState.value.uploading != null) return
        if (!file.name.endsWith(".gcode", ignoreCase = true)) {
            return viewState.update { it.copy(uploadError = UploadError.NOT_GCODE) }
        }
        viewState.update { it.copy(uploading = 0f, uploadError = null) }
        viewModelScope.launch {
            val path = try {
                settings.source.first()?.let { source ->
                    printers.upload(source, file) { sent -> viewState.update { it.copy(uploading = sent) } }
                }
            } catch (e: IOException) {
                Log.w("U1Twin", "Upload", e)
                null
            }
            viewState.update { it.copy(uploading = null, uploaded = path, uploadError = UploadError.FAILED.takeIf { path == null }) }
            if (path != null) refresh()
        }
    }

    private fun totals(history: List<PastPrint>): Totals? {
        val ended = history.filter { it.result != PrintResult.RUNNING }
        if (ended.isEmpty()) return null
        return Totals(
            prints = ended.size,
            hours = ended.sumOf { it.minutes } / 60,
            grams = ended.sumOf { it.grams.toDouble() }.toFloat(),
            successPercent = (ended.count { it.result == PrintResult.COMPLETED } * 100f / ended.size).roundToInt(),
        )
    }

    override suspend fun picture(path: String): ImageBitmap? {
        pictures[path]?.let { return it }
        val from = source ?: return null
        return try {
            val bytes = printers.thumbnail(from, path)
            withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }
                ?.also { pictures.put(path, it) }
        } catch (_: IOException) {
            null
        }
    }
}
