package com.gorebar.u1twin.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.DateUtils
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gorebar.u1twin.domain.model.LocalFile
import com.gorebar.u1twin.domain.model.PastPrint
import com.gorebar.u1twin.domain.model.PrintFile
import com.gorebar.u1twin.domain.model.PrintResult
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.domain.model.colorDistance
import com.gorebar.u1twin.domain.model.matchHeads
import com.gorebar.u1twin.domain.model.sameMaterial
import com.gorebar.u1twin.presentation.LibraryViewModel
import com.gorebar.u1twin.presentation.TwinViewModel.Event
import com.gorebar.u1twin.presentation.TwinViewModel.Preview
import com.gorebar.u1twin.presentation.TwinViewModel.ViewState
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.androidx.compose.koinViewModel

/** Files and history of the printer. */
@Composable
internal fun LibraryScreen(
    twin: ViewState,
    onEvent: (Event) -> Unit,
    onClose: () -> Unit,
    /** A file another app shares, to be sent to the printer. */
    shared: Uri?,
    onSharedTaken: () -> Unit,
    viewModel: LibraryViewModel = koinViewModel(),
) {
    val state by viewModel.viewState.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var picked by remember { mutableStateOf<PrintFile?>(null) }
    var stoppedAt by remember { mutableStateOf<Float?>(null) }
    val context = LocalContext.current
    var chosen by remember { mutableStateOf<Uri?>(null) }
    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { chosen = it }
    LaunchedEffect(shared) {
        if (shared != null) chosen = shared
        onSharedTaken()
    }
    LaunchedEffect(chosen) {
        chosen?.let { viewModel.onEvent(LibraryViewModel.Event.Upload(context.localFile(it))) }
        chosen = null
    }
    LaunchedEffect(state.uploaded, state.files) {
        val sent = state.files?.firstOrNull { it.path == state.uploaded } ?: return@LaunchedEffect
        stoppedAt = null
        picked = sent
        viewModel.onEvent(LibraryViewModel.Event.UploadShown)
    }
    val uploadError = when (state.uploadError) {
        LibraryViewModel.UploadError.NOT_GCODE -> strings.notGcode
        LibraryViewModel.UploadError.FAILED -> strings.uploadFailed
        null -> null
    }
    LaunchedEffect(uploadError) {
        if (uploadError == null) return@LaunchedEffect
        Toast.makeText(context, uploadError, Toast.LENGTH_LONG).show()
        viewModel.onEvent(LibraryViewModel.Event.UploadShown)
    }
    LaunchedEffect(viewModel) { viewModel.onEvent(LibraryViewModel.Event.Refresh) }
    BackHandler(onBack = onClose)

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(strings.library) },
                    navigationIcon = {
                        IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, strings.close) }
                    },
                    actions = {
                        // Android has no type for G-code: any file can be picked and the name is checked later.
                        if (!twin.isDemo) IconButton(onClick = { chooser.launch(arrayOf("*/*")) }, enabled = state.uploading == null) {
                            Icon(Icons.Rounded.UploadFile, strings.addFile)
                        }
                    },
                )
                state.uploading?.let { sent ->
                    Text(
                        "${strings.uploading} · ${(sent * 100).toInt()} %",
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    LinearProgressIndicator(progress = { sent }, modifier = Modifier.fillMaxWidth())
                }
                PrimaryTabRow(tab) {
                    listOf(strings.files, strings.history).forEachIndexed { i, label ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(label) })
                    }
                }
            }
        },
    ) { padding ->
        val files = state.files
        val history = state.history
        if (files == null || history == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                if (state.failed) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(strings.libraryFailed)
                        FilledTonalButton(onClick = { viewModel.onEvent(LibraryViewModel.Event.Refresh) }) { Text(strings.retry) }
                    }
                } else {
                    ContainedLoadingIndicator()
                }
            }
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(padding)) {
            // Out of the list, which would keep its place and leave it out of sight.
            if (state.failed) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(strings.libraryFailed, Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                    FilledTonalButton(onClick = { viewModel.onEvent(LibraryViewModel.Event.Refresh) }) { Text(strings.retry) }
                }
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (tab == 0) {
                    files(files, viewModel) {
                        stoppedAt = null
                        picked = it
                    }
                } else {
                    state.totals?.let { item(key = "totals") { Totals(it) } }
                    history(history, viewModel) { print ->
                        picked = files.firstOrNull { it.path == print.fileName }
                        stoppedAt = print.stoppedAt.takeIf { print.fileModified == picked?.modified }
                    }
                }
            }
        }
    }

    picked?.let { file ->
        ModalBottomSheet(
            onDismissRequest = { picked = null },
            // Half open, the buttons would be out of sight.
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            FileSheet(file, stoppedAt, twin, viewModel, onEvent) {
                picked = null
                onClose()
            }
        }
    }
}

private fun LazyListScope.files(files: List<PrintFile>, viewModel: LibraryViewModel, onClick: (PrintFile) -> Unit) {
    if (files.isEmpty()) item { Text(strings.nothingYet) }
    items(files, key = { it.path }) { file ->
        Entry(viewModel, file.thumbnail, printName(file.path).orEmpty(), onClick = { onClick(file) }) {
            Text(
                listOf(ago(file.modified), duration(file.minutes), strings.grams(file.grams)).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (filament in file.filaments) Swatch(filament.color)
            }
        }
    }
}

private fun LazyListScope.history(history: List<PastPrint>, viewModel: LibraryViewModel, onClick: (PastPrint) -> Unit) {
    if (history.isEmpty()) item { Text(strings.nothingYet) }
    items(history, key = { it.id }) { print ->
        Entry(
            viewModel,
            print.thumbnail.takeIf { print.available },
            printName(print.fileName).orEmpty(),
            onClick = { onClick(print) }.takeIf { print.available },
        ) {
            Text(
                strings.result(print.result) + if (print.available) "" else " · ${strings.deleted}",
                style = MaterialTheme.typography.labelLarge,
                color = when (print.result) {
                    PrintResult.COMPLETED, PrintResult.RUNNING -> MaterialTheme.colorScheme.primary
                    PrintResult.CANCELLED -> MaterialTheme.colorScheme.onSurfaceVariant
                    PrintResult.FAILED -> MaterialTheme.colorScheme.error
                },
            )
            Text(
                listOfNotNull(ago(print.startedAt), duration(print.minutes), print.grams.takeIf { it > 0 }?.let(strings::grams))
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Entry(
    viewModel: LibraryViewModel,
    picture: String?,
    title: String,
    onClick: (() -> Unit)?,
    details: @Composable () -> Unit,
) = Surface(
    onClick = onClick ?: {},
    enabled = onClick != null,
    shape = MaterialTheme.shapes.extraLarge,
    color = MaterialTheme.colorScheme.surfaceContainer,
) {
    Row(
        Modifier.fillMaxWidth().padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Picture(viewModel, picture, 72.dp)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 2, overflow = TextOverflow.Ellipsis)
            details()
        }
    }
}

@Composable
private fun Picture(viewModel: LibraryViewModel, path: String?, size: Dp) {
    val image by produceState<ImageBitmap?>(null, path) { value = path?.let { viewModel.picture(it) } }
    Box(
        Modifier.size(size).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = image
        if (bitmap != null) Image(bitmap, null, Modifier.fillMaxSize())
        else Icon(Icons.Rounded.ViewInAr, null, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun Totals(totals: LibraryViewModel.Totals) = Row(
    Modifier.fillMaxWidth().padding(bottom = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    val figures = listOf(
        "${totals.prints}" to strings.prints,
        "${totals.hours} h" to strings.printing,
        "%.1f kg".format(totals.grams / 1000) to strings.filament,
        "${totals.successPercent} %" to strings.success,
    )
    for ((figure, label) in figures) {
        Surface(Modifier.weight(1f), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
            Column(Modifier.padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(figure, style = MaterialTheme.typography.titleMediumEmphasized, maxLines = 1)
                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

/** Last stop before printing: which head takes each filament. */
@Composable
private fun FileSheet(
    file: PrintFile,
    stoppedAt: Float?,
    twin: ViewState,
    viewModel: LibraryViewModel,
    onEvent: (Event) -> Unit,
    onDone: () -> Unit,
) = SheetColumn {
    val heads = twin.printer?.heads.orEmpty()
    val automatic = remember(file, heads.map { Triple(it.filamentColor, it.filamentType, it.hasFilament) }) {
        matchHeads(file.filaments, heads)
    }
    var headByTool by remember(automatic) { mutableStateOf(automatic) }

    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Picture(viewModel, file.thumbnail, 112.dp)
        Column {
            Text(printName(file.path).orEmpty(), style = MaterialTheme.typography.titleLargeEmphasized, maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(duration(file.minutes), strings.grams(file.grams), strings.layers(file.layers)).joinToString(" · "),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    Text(strings.filaments, style = MaterialTheme.typography.titleMediumEmphasized)
    var emptyHead = false
    for (filament in file.filaments) {
        val head = heads.getOrNull(headByTool[filament.tool] ?: -1) ?: continue
        val warning = when {
            !head.hasFilament -> strings.headEmpty
            !sameMaterial(filament.type, head.filamentType) -> strings.otherMaterial(filament.type, head.filamentType)
            colorDistance(filament.color, head.filamentColor) > FAR_COLOR -> strings.otherColor
            else -> null
        }
        if (!head.hasFilament) emptyHead = true
        Surface(
            // Each tap moves on to the next head.
            onClick = { headByTool = headByTool + (filament.tool to (head.index + 1) % heads.size) },
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Swatch(filament.color)
                Column(Modifier.weight(1f)) {
                    Text("${filament.type} · ${strings.grams(filament.grams)}", style = MaterialTheme.typography.titleSmall)
                    if (warning != null) {
                        Text(warning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, null, Modifier.size(18.dp))
                Text(strings.head(head.index + 1), style = MaterialTheme.typography.titleSmall)
                HeadBadge(head)
            }
        }
    }
    Text(strings.headsHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

    if (twin.busy) {
        Text(strings.printerBusy, color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Warning, null, tint = MaterialTheme.colorScheme.tertiary)
            Text(strings.clearBed, style = MaterialTheme.typography.bodyMedium)
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(
            onClick = {
                onEvent(Event.PreviewPicked(Preview(file, headByTool, stoppedAt)))
                onDone()
            },
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.ViewInAr, null)
            Text(strings.seeIn3d, Modifier.padding(start = 8.dp))
        }
        Button(
            onClick = {
                onEvent(Event.Send(PrinterCommand.Start(file.path, headByTool)))
                onDone()
            },
            enabled = twin.canCommand && !twin.busy && !emptyHead && headByTool.isNotEmpty(),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Print, null)
            Text(strings.print, Modifier.padding(start = 8.dp))
        }
    }
}

private suspend fun Context.localFile(uri: Uri): LocalFile = withContext(Dispatchers.IO) {
    var name = uri.lastPathSegment.orEmpty()
    var size = -1L
    try {
        // Only what other apps offer: a file:// address could point to our own files.
        if (uri.scheme == "content") contentResolver.query(uri, null, null, null, null)?.use { row ->
            if (row.moveToFirst()) {
                row.getColumnIndex(OpenableColumns.DISPLAY_NAME).takeIf { it >= 0 }?.let { name = row.getString(it).orEmpty() }
                row.getColumnIndex(OpenableColumns.SIZE).takeIf { it >= 0 && !row.isNull(it) }?.let { size = row.getLong(it) }
            }
        }
    } catch (e: SecurityException) {
        Log.w("U1Twin", "Shared file", e)
    }
    LocalFile(name, size) {
        if (uri.scheme != "content") throw IOException("Not a shared file")
        try {
            contentResolver.openInputStream(uri) ?: throw IOException("Empty file")
        } catch (e: SecurityException) {
            throw IOException("No access", e)
        }
    }
}

/** Beyond this two colours are clearly different, on the 0-441 scale of colorDistance. */
private const val FAR_COLOR = 90f

@Composable
private fun ago(millis: Long): String = DateUtils.getRelativeDateTimeString(
    LocalContext.current, millis, DateUtils.DAY_IN_MILLIS, DateUtils.WEEK_IN_MILLIS, 0,
).toString()
