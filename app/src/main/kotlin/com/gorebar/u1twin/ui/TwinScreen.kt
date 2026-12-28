package com.gorebar.u1twin.ui

import android.Manifest
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.OpenWith
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gorebar.u1twin.domain.gcode.Feature
import com.gorebar.u1twin.domain.model.Docking
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.model.Printer
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.domain.model.Toolhead
import com.gorebar.u1twin.monitor.PrintMonitorService
import com.gorebar.u1twin.presentation.TwinViewModel
import com.gorebar.u1twin.presentation.TwinViewModel.Event
import com.gorebar.u1twin.presentation.TwinViewModel.Link
import com.gorebar.u1twin.presentation.TwinViewModel.ViewState
import com.gorebar.u1twin.twin3d.CameraMode
import com.gorebar.u1twin.twin3d.ColorMode
import com.gorebar.u1twin.twin3d.FEATURE_ARGB
import com.gorebar.u1twin.twin3d.Scene
import com.gorebar.u1twin.twin3d.TwinView
import kotlin.math.roundToInt
import org.koin.androidx.compose.koinViewModel

private enum class Sheet { XRAY, HEADS, CONTROLS, WEBCAM }

@Composable
fun TwinScreen(shared: Uri?, onSharedTaken: () -> Unit, viewModel: TwinViewModel = koinViewModel()) {
    val state by viewModel.viewState.collectAsStateWithLifecycle()
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    var library by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(shared) { if (shared != null) library = true }
    val video = rememberVideoMaker()
    CommandErrors(state, viewModel::onEvent)
    BackHandler(state.preview != null) { viewModel.onEvent(Event.PreviewPicked(null)) }

    // Only the 3D view: the panel slides away, the top bar flies off and the tools shrink into a single button.
    var immersive by rememberSaveable { mutableStateOf(false) }
    BackHandler(immersive) { immersive = false }
    HideSystemBars(immersive)
    val hidden = animateFloatAsState(if (immersive) 1f else 0f, spring(dampingRatio = .85f, stiffness = 220f), label = "hidden")
    val panelGone by remember { derivedStateOf { hidden.value >= 1f } }
    var panelSize by remember { mutableStateOf(IntSize.Zero) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val currentWide by rememberUpdatedState(wide)
        // Read while laying out and drawing only: nothing recomposes during the animation.
        val covered = {
            val left = 1 - hidden.value.coerceIn(0f, 1f)
            if (currentWide) IntOffset((panelSize.width * left).roundToInt(), 0) else IntOffset(0, (panelSize.height * left).roundToInt())
        }
        val safe = WindowInsets.safeDrawing
        Stage(state, viewModel, covered, immersive)
        Box(Modifier.fillMaxSize().padToVisible(safe, covered).padding(12.dp)) {
            AnimatedVisibility(
                !immersive,
                enter = slideInVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { -it * 2 } + fadeIn(),
                exit = slideOutVertically(MaterialTheme.motionScheme.defaultSpatialSpec()) { -it * 2 } + fadeOut(),
            ) { TopBar(state, viewModel::onEvent, onLibrary = { library = true }) }
            Column(
                Modifier.align(Alignment.BottomCenter),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ModelStatus(state, video.progress)
                PausePill(state, viewModel::onEvent)
                val piece = state.printer?.objects?.firstOrNull { it.name == state.view.piece }
                // Takes the place of the tools: above them it would cover the piece.
                if (piece != null) PieceCard(state, piece, viewModel::onEvent)
                else Tools(state, viewModel::onEvent, onXray = { sheet = Sheet.XRAY }, immersive, onImmersive = { immersive = it })
            }
        }
        if (!panelGone) Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .align(if (wide) AbsoluteAlignment.CenterRight else Alignment.BottomCenter)
                .onSizeChanged { panelSize = it }
                .graphicsLayer {
                    val away = hidden.value.coerceIn(0f, 1f)
                    if (wide) translationX = size.width * away else translationY = size.height * away
                },
        ) {
            val modifier = if (wide) {
                Modifier
                    .width(360.dp)
                    .fillMaxHeight()
                    .windowInsetsPadding(safe.only(WindowInsetsSides.Vertical + WindowInsetsSides.Right))
                    .verticalScroll(rememberScrollState())
            } else Modifier.windowInsetsPadding(safe.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
            if (state.preview != null) PreviewPanel(state, viewModel::onEvent, modifier)
            else Panel(
                state, viewModel::onEvent,
                onHeads = { sheet = Sheet.HEADS },
                onControls = { sheet = Sheet.CONTROLS },
                onWebcam = { sheet = Sheet.WEBCAM },
                onLibrary = { library = true },
                modifier = modifier,
            )
        }
    }

    when (sheet) {
        Sheet.XRAY -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            XraySheet(state, viewModel::onEvent, canMakeVideo = video.progress == null) {
                if (Build.VERSION.SDK_INT >= 29) {
                    val path = state.preview?.file?.path ?: state.printer?.fileName
                    video.make(state.scene(), path?.let(::printName) ?: "U1 Twin")
                }
                sheet = null
            }
        }
        Sheet.WEBCAM -> ModalBottomSheet(onDismissRequest = { sheet = null }) { WebcamSheet(state, viewModel) }
        Sheet.HEADS -> ModalBottomSheet(onDismissRequest = { sheet = null }) { HeadsSheet(state) }
        Sheet.CONTROLS -> ModalBottomSheet(onDismissRequest = { sheet = null }) {
            ControlsSheet(state, viewModel::onEvent) {
                viewModel.onEvent(Event.PiecePicked(it))
                sheet = null
            }
        }
        null -> Unit
    }
    // shortcut: the 3D view keeps drawing under it, stop it if the library ever becomes a place to stay.
    AnimatedVisibility(library, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
        LibraryScreen(state, viewModel::onEvent, onClose = { library = false }, shared, onSharedTaken)
    }
}

@Composable
private fun HideSystemBars(hide: Boolean) {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window, hide) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hide) bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** Leaves out what the panel covers, or the system bars where there is no panel. */
private fun Modifier.padToVisible(safe: WindowInsets, covered: () -> IntOffset) = layout { measurable, constraints ->
    val hidden = covered()
    val left = safe.getLeft(this, layoutDirection)
    val top = safe.getTop(this)
    val right = maxOf(hidden.x, safe.getRight(this, layoutDirection))
    val bottom = maxOf(hidden.y, safe.getBottom(this))
    val content = measurable.measure(constraints.offset(-left - right, -top - bottom))
    layout(constraints.maxWidth, constraints.maxHeight) { content.place(left, top) }
}

private fun ViewState.scene() = Scene(
    toolpath = model.toolpath,
    printer = printer,
    layer = view.layer,
    colorMode = view.color,
    hiddenFeatures = view.hiddenFeatures.fold(0) { mask, feature -> mask or (1 shl feature.ordinal) },
    ghost = view.ghost,
    selectedObject = view.piece,
)

@Composable
private fun Stage(state: ViewState, viewModel: TwinViewModel, covered: () -> IntOffset, immersive: Boolean) {
    val printer = state.printer
    TwinView(
        scene = state.scene(),
        cameraMode = state.view.camera,
        motion = viewModel.motion,
        onTap = { origin, direction -> viewModel.onEvent(Event.Tapped(origin, direction)) },
        description = strings.twinDescription(((printer?.progress ?: 0f) * 100).toInt(), (printer?.activeHead ?: -1) + 1),
        covered = covered,
        immersive = immersive,
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun TopBar(state: ViewState, onEvent: (Event) -> Unit, onLibrary: () -> Unit) {
    val printer = state.printer
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = .86f)) {
        Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(
                    (state.preview?.file?.path ?: printer?.fileName)?.let(::printName) ?: strings.noPrint,
                    style = MaterialTheme.typography.titleMediumEmphasized,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LiveDot(state)
                    Text(
                        if (state.preview != null) strings.preview else when (state.link) {
                            Link.CONNECTING -> strings.connecting
                            Link.OFFLINE -> strings.offline
                            Link.ONLINE -> listOfNotNull(
                                printer?.let { strings.status(it.status) },
                                strings.demo.takeIf { state.isDemo },
                                printer?.message?.ifEmpty { null },
                            ).joinToString(" · ")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            WatchButton(state, onEvent)
            IconButton(onClick = onLibrary) { Icon(Icons.Rounded.FolderOpen, strings.library) }
            IconButton(onClick = { onEvent(Event.ChangePrinter) }) { Icon(Icons.Rounded.LinkOff, strings.changePrinter) }
        }
    }
}

/** Keeps a notification with the progress after leaving the app. */
@Composable
private fun WatchButton(state: ViewState, onEvent: (Event) -> Unit) {
    val context = LocalContext.current
    val blocked = strings.notificationsBlocked
    var offerLiveUpdates by rememberSaveable { mutableStateOf(false) }
    if (offerLiveUpdates) LiveUpdatesDialog(onDismiss = { offerLiveUpdates = false })
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            onEvent(Event.WatchPicked(true))
            offerLiveUpdates = !context.canPostLiveUpdates()
        } else Toast.makeText(context, blocked, Toast.LENGTH_LONG).show()
    }
    val active = state.watching && state.busy
    LaunchedEffect(active) { if (active) PrintMonitorService.start(context) }
    IconToggleButton(
        checked = state.watching,
        onCheckedChange = { watch ->
            if (watch && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else onEvent(Event.WatchPicked(watch))
        },
    ) {
        Icon(if (state.watching) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone, strings.watch)
    }
}

/** Some makers, such as Oppo, ship Live Updates switched off for every app. */
private fun Context.canPostLiveUpdates() =
    Build.VERSION.SDK_INT < 36 || getSystemService(NotificationManager::class.java).canPostPromotedNotifications()

@Composable
private fun LiveUpdatesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.NotificationsActive, null) },
        title = { Text(strings.liveUpdatesTitle) },
        text = { Text(strings.liveUpdatesText) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    val action = if (Build.VERSION.SDK_INT >= 36) {
                        Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS
                    } else Settings.ACTION_APP_NOTIFICATION_SETTINGS
                    val settings = Intent(action)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    try {
                        context.startActivity(settings)
                    } catch (_: ActivityNotFoundException) {
                        context.startActivity(settings.setAction(Settings.ACTION_APP_NOTIFICATION_SETTINGS))
                    }
                },
            ) { Text(strings.openSettings) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.notNow) } },
    )
}

@Composable
private fun LiveDot(state: ViewState) {
    val color = when {
        state.link != Link.ONLINE -> MaterialTheme.colorScheme.outline
        state.printer?.status == PrintStatus.ERROR -> MaterialTheme.colorScheme.error
        state.printer?.status == PrintStatus.PRINTING -> Color(0xFF5BE49B)
        else -> MaterialTheme.colorScheme.tertiary
    }
    val pulse by rememberInfiniteTransition(label = "dot")
        .animateFloat(1f, .35f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
    Box(Modifier.size(8.dp).alpha(if (state.printer?.status == PrintStatus.PRINTING) pulse else 1f).background(color, CircleShape))
}

@Composable
private fun Tools(
    state: ViewState,
    onEvent: (Event) -> Unit,
    onXray: () -> Unit,
    immersive: Boolean,
    onImmersive: (Boolean) -> Unit,
) {
    HorizontalFloatingToolbar(
        expanded = !immersive,
        leadingContent = {
            for (mode in CameraMode.entries) {
                IconToggleButton(
                    checked = state.view.camera == mode,
                    onCheckedChange = { onEvent(Event.CameraPicked(mode)) },
                ) {
                    Icon(
                        when (mode) {
                            CameraMode.FREE -> Icons.Rounded.OpenWith
                            CameraMode.FOLLOW -> Icons.Rounded.CenterFocusStrong
                            CameraMode.TOP -> Icons.Rounded.GridOn
                            CameraMode.CINEMA -> Icons.Rounded.Movie
                        },
                        strings.camera(mode),
                    )
                }
            }
            IconButton(onClick = onXray) { Icon(Icons.Rounded.Layers, strings.xray) }
        },
    ) {
        FilledTonalIconButton(onClick = { onImmersive(!immersive) }) {
            AnimatedContent(immersive, label = "immersive") {
                Icon(
                    if (it) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    if (it) strings.showControls else strings.only3d,
                )
            }
        }
    }
}

@Composable
private fun ModelStatus(state: ViewState, video: Float?) {
    val loading = video ?: state.model.loading
    val text = when {
        video != null -> "${strings.makingVideo} · ${(video * 100).toInt()} %"
        state.model.failed -> strings.modelFailed
        loading != null -> "${strings.loadingModel} · ${(loading * 100).toInt()} %"
        else -> null
    }
    // Keeps the last text while it goes away.
    var shown by remember { mutableStateOf("") }
    if (text != null) shown = text
    AnimatedVisibility(text != null) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Row(
                Modifier.padding(start = if (loading != null) 8.dp else 20.dp, end = 20.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (loading != null) ContainedLoadingIndicator(Modifier.size(40.dp))
                Text(
                    shown,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun Panel(
    state: ViewState,
    onEvent: (Event) -> Unit,
    onHeads: () -> Unit,
    onControls: () -> Unit,
    onWebcam: () -> Unit,
    onLibrary: () -> Unit,
    modifier: Modifier,
) {
    val printer = state.printer
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "${((printer?.progress ?: 0f) * 100).toInt()} %",
                style = MaterialTheme.typography.displayMediumEmphasized,
                fontWeight = FontWeight.Black,
                modifier = Modifier.weight(1f),
            )
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(bottom = 6.dp)) {
                val picked = state.view.layer
                val layers = state.model.toolpath?.layerCount ?: printer?.totalLayers ?: 0
                if (layers > 0) {
                    Text(
                        strings.layer(picked ?: printer?.currentLayer ?: 0, layers),
                        style = MaterialTheme.typography.titleSmall,
                        color = if (picked != null) MaterialTheme.colorScheme.primary else Color.Unspecified,
                    )
                }
                state.remainingMinutes?.let {
                    Text(
                        strings.remaining(it),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        val progress by animateFloatAsState(printer?.progress ?: 0f, label = "progress")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LinearWavyProgressIndicator(
                progress = { progress },
                modifier = Modifier.weight(1f),
                amplitude = { if (printer?.status == PrintStatus.PRINTING) 1f else 0f },
            )
            MainAction(state, onEvent, onLibrary)
            if (!state.isDemo) {
                FilledTonalIconButton(onClick = onWebcam, enabled = printer != null) { Icon(Icons.Rounded.Videocam, strings.webcam) }
            }
            FilledTonalIconButton(onClick = onControls, enabled = printer != null) { Icon(Icons.Rounded.Tune, strings.controls) }
        }
        if (printer != null) Heads(printer, onHeads)
        state.upcomingChanges.firstOrNull()?.let { change ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Rounded.SwapHoriz, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Swatch(printer?.heads?.getOrNull(change.head)?.filamentColor)
                Text(
                    strings.head(change.head + 1) + " · " + strings.nextChange(change.layer, change.minutes),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        TimeMachine(state, onEvent)
    }
}

/** Offers to pause at the layer picked in the time machine, or tells that it will. */
@Composable
private fun PausePill(state: ViewState, onEvent: (Event) -> Unit) {
    val printer = state.printer ?: return
    if (!state.busy || state.preview != null) return
    val layers = state.model.toolpath?.layerCount ?: 0
    // After the last layer there is nothing to pause.
    val picked = state.view.layer?.takeIf { it in printer.currentLayer.coerceAtLeast(1) until layers && it != printer.pauseAfterLayer }
    val planned = printer.pauseAfterLayer
    if (picked != null) {
        FilledTonalButton(onClick = { onEvent(Event.Send(PrinterCommand.PauseAfterLayer(picked))) }, enabled = state.canCommand) {
            Icon(Icons.Rounded.Pause, null)
            Text(strings.pauseAfter(picked), Modifier.padding(start = 8.dp))
        }
    } else if (planned != null) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer) {
            Row(Modifier.padding(start = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(strings.pauseSet(planned), style = MaterialTheme.typography.labelLarge)
                IconButton(onClick = { onEvent(Event.Send(PrinterCommand.PauseAfterLayer(null))) }, enabled = state.canCommand) {
                    Icon(Icons.Rounded.Close, strings.forgetPause)
                }
            }
        }
    }
}

@Composable
private fun WebcamSheet(state: ViewState, viewModel: TwinViewModel) = SheetColumn {
    val picture by viewModel.webcam.collectAsStateWithLifecycle(null)
    Text(strings.webcam, style = MaterialTheme.typography.headlineSmallEmphasized)
    Box(
        Modifier.fillMaxWidth().aspectRatio(16f / 9).clip(MaterialTheme.shapes.large).background(Color.Black),
        contentAlignment = Alignment.Center,
    ) {
        val current = picture
        if (current != null) Image(current, strings.webcam, Modifier.fillMaxSize())
        else Text(strings.webcamWaiting, color = Color.White)
    }
    state.printer?.light?.let { on ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            val label = strings.light
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(
                on,
                { viewModel.onEvent(Event.Send(PrinterCommand.SetLight(it))) },
                Modifier.semantics { contentDescription = label },
                enabled = state.canCommand,
            )
        }
    }
}

/** Pause, resume or pick something to print. */
@Composable
private fun MainAction(state: ViewState, onEvent: (Event) -> Unit, onLibrary: () -> Unit) {
    if (state.sending) return LoadingIndicator(Modifier.size(48.dp))
    if (!state.busy) return FilledIconButton(onClick = onLibrary) { Icon(Icons.Rounded.Print, strings.pickFile) }
    val paused = state.printer?.status == PrintStatus.PAUSED
    FilledIconButton(
        onClick = { onEvent(Event.Send(if (paused) PrinterCommand.Resume else PrinterCommand.Pause)) },
        enabled = state.canCommand,
    ) {
        Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (paused) strings.resume else strings.pause)
    }
}

@Composable
private fun CommandErrors(state: ViewState, onEvent: (Event) -> Unit) {
    val error = state.error ?: return
    val context = LocalContext.current
    val text = if (error.isEmpty()) strings.commandLost else "${strings.commandRefused}: $error"
    LaunchedEffect(error) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        onEvent(Event.ErrorShown)
    }
}

@Composable
private fun PreviewPanel(state: ViewState, onEvent: (Event) -> Unit, modifier: Modifier) {
    val preview = state.preview ?: return
    Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        val layers = state.model.toolpath?.layerCount
        Text(
            listOfNotNull(
                layers?.let { strings.layer(state.view.layer ?: it, it) },
                duration(preview.file.minutes),
                strings.grams(preview.file.grams),
            ).joinToString(" · "),
            style = MaterialTheme.typography.titleMedium,
        )
        val stopped = preview.stoppedAt?.let { state.model.toolpath?.layerAtFilament(it) }
        if (stopped != null) Text(strings.stoppedAt(stopped), color = MaterialTheme.colorScheme.error)
        TimeMachine(state, onEvent, live = false)
        Button(onClick = { onEvent(Event.PreviewPicked(null)) }, modifier = Modifier.fillMaxWidth()) { Text(strings.backToLive) }
    }
}

@Composable
private fun Heads(printer: Printer, onClick: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (head in printer.heads) {
            val active = head.docking == Docking.ACTIVE
            val weight by animateFloatAsState(
                if (active) 1.5f else 1f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "weight",
            )
            val corner by animateFloatAsState(
                if (active) 32f else 18f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "corner",
            )
            val container by animateColorAsState(
                if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                label = "container",
            )
            Surface(
                onClick = onClick,
                shape = RoundedCornerShape(corner.coerceAtLeast(0f).dp),
                color = container,
                modifier = Modifier.weight(weight),
            ) {
                Column(
                    Modifier.padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    HeadBadge(head)
                    Text("${head.heater.temperature.roundToInt()}°", style = MaterialTheme.typography.titleMediumEmphasized)
                    Text(
                        if (head.hasFilament) head.filamentType else strings.empty,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Head number on its filament colour; the one in use turns. */
@Composable
internal fun HeadBadge(head: Toolhead) {
    val active = head.docking == Docking.ACTIVE
    val color = Color(head.filamentColor)
    val shape = if (active) MaterialShapes.Cookie9Sided.toShape() else CircleShape
    Box(
        Modifier
            .size(if (active) 44.dp else 36.dp)
            .background(color, shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${head.index + 1}",
            style = MaterialTheme.typography.titleMediumEmphasized,
            color = if (color.brightness() > .55f) Color.Black else Color.White,
        )
    }
}

private fun Color.brightness() = red * .299f + green * .587f + blue * .114f

@Composable
internal fun Swatch(argb: Int?) {
    Box(
        Modifier
            .size(16.dp)
            .background(argb?.let(::Color) ?: Color.Gray, CircleShape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    )
}

@Composable
private fun TimeMachine(state: ViewState, onEvent: (Event) -> Unit, live: Boolean = true) {
    val layers = state.model.toolpath?.layerCount ?: return
    if (layers < 2) return
    val picked = state.view.layer
    val label = strings.timeMachine
    // Fixed height: the 3D view above must not resize when the button appears.
    Row(
        Modifier.height(56.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val slider = remember(layers) { SliderState(trackRange = 1f..layers.toFloat()) }
        slider.value = (picked ?: state.printer?.currentLayer ?: 1).coerceIn(1, layers).toFloat()
        Slider(
            state = slider,
            onValueChange = { value: Float -> onEvent(Event.LayerPicked(value.roundToInt())) },
            modifier = Modifier.weight(1f).semantics { contentDescription = label },
        )
        if (live) AnimatedContent(picked != null, label = "live") { travelling ->
            if (travelling) {
                FilledTonalButton(onClick = { onEvent(Event.LayerPicked(null)) }) { Text(strings.backToLive) }
            } else {
                Text(
                    strings.live,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

@Composable
internal fun SheetColumn(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.verticalScroll(rememberScrollState()).padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

@Composable
private fun XraySheet(state: ViewState, onEvent: (Event) -> Unit, canMakeVideo: Boolean, onVideo: () -> Unit) = SheetColumn {
    Text(strings.xray, style = MaterialTheme.typography.headlineSmallEmphasized)
    Text(strings.colorBy, style = MaterialTheme.typography.titleSmall)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (mode in ColorMode.entries) {
            ToggleButton(checked = state.view.color == mode, onCheckedChange = { onEvent(Event.ColorPicked(mode)) }) {
                Text(strings.color(mode))
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(strings.ghost, Modifier.weight(1f))
        val label = strings.ghost
        Switch(state.view.ghost, { onEvent(Event.GhostToggled) }, Modifier.semantics { contentDescription = label })
    }
    // Before Android 10, saving to the gallery takes one more permission.
    if (Build.VERSION.SDK_INT >= 29 && (state.model.toolpath?.layerCount ?: 0) > 1) {
        FilledTonalButton(onClick = onVideo, enabled = canMakeVideo, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Rounded.Movie, null)
            Text(strings.makeVideo, Modifier.padding(start = 8.dp))
        }
    }
    val features = remember(state.model.toolpath) { state.model.toolpath?.features().orEmpty() }
    if (features.isNotEmpty()) {
        Text(strings.show, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (feature in features) {
                FilterChip(
                    selected = feature !in state.view.hiddenFeatures,
                    onClick = { onEvent(Event.FeatureToggled(feature)) },
                    label = { Text(strings.feature(feature)) },
                    leadingIcon = { Swatch(FEATURE_ARGB[feature.ordinal]) },
                )
            }
        }
    }
}

@Composable
private fun HeadsSheet(state: ViewState) = SheetColumn {
    val printer = state.printer ?: return@SheetColumn
    Text(strings.heads, style = MaterialTheme.typography.headlineSmallEmphasized)
    for (head in printer.heads) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { HeadBadge(head) }
            Column(Modifier.weight(1f)) {
                Text(
                    strings.head(head.index + 1) + if (head.docking == Docking.ACTIVE) " · ${strings.inUse}" else "",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    listOfNotNull(
                        if (head.hasFilament) head.filamentType else strings.empty,
                        state.model.gramsByHead[head.index]?.let(strings::grams),
                        "${head.switchCount} ${strings.switches}",
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Temperature(head.heater.temperature, head.heater.target)
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(strings.bed, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Temperature(printer.bed.temperature, printer.bed.target)
    }
    Text(strings.upcoming, style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.padding(top = 12.dp))
    if (state.upcomingChanges.isEmpty()) {
        Text(strings.noChanges, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    for (change in state.upcomingChanges) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Swatch(printer.heads.getOrNull(change.head)?.filamentColor)
            Text(strings.head(change.head + 1), Modifier.weight(1f))
            Text(strings.nextChange(change.layer, change.minutes), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
internal fun Temperature(current: Float, target: Float) = Text(
    "${current.roundToInt()}°" + if (target > 0) " / ${target.roundToInt()}°" else "",
    style = MaterialTheme.typography.titleMedium,
)
