package com.gorebar.u1twin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gorebar.u1twin.domain.model.PrintObject
import com.gorebar.u1twin.domain.model.PrintStatus
import com.gorebar.u1twin.domain.model.Printer
import com.gorebar.u1twin.domain.model.PrinterCommand
import com.gorebar.u1twin.presentation.TwinViewModel.Event
import com.gorebar.u1twin.presentation.TwinViewModel.Link
import com.gorebar.u1twin.presentation.TwinViewModel.ViewState
import kotlin.math.roundToInt

internal val ViewState.canCommand: Boolean get() = link == Link.ONLINE && !sending

@Composable
internal fun ControlsSheet(state: ViewState, onEvent: (Event) -> Unit, onPiece: (String) -> Unit) = SheetColumn {
    val printer = state.printer ?: return@SheetColumn
    Text(strings.controls, style = MaterialTheme.typography.headlineSmallEmphasized)
    if (state.busy) {
        PrintButtons(state, printer, onEvent)
        // The slicer's own speed is 100 %.
        Percent(strings.speed, (printer.speedFactor * 100).roundToInt(), 50..150, state.canCommand) {
            onEvent(Event.Send(PrinterCommand.SetSpeed(it)))
        }
        Percent(strings.fan, (printer.fanSpeed * 100).roundToInt(), 0..100, state.canCommand) {
            onEvent(Event.Send(PrinterCommand.SetFan(it)))
        }
        Text(strings.fanHint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Temperatures(state, printer, onEvent)
    if (state.busy && printer.objects.size > 1) Pieces(printer, onPiece)
}

@Composable
private fun PrintButtons(state: ViewState, printer: Printer, onEvent: (Event) -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    val paused = printer.status == PrintStatus.PAUSED
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(
            onClick = { onEvent(Event.Send(if (paused) PrinterCommand.Resume else PrinterCommand.Pause)) },
            enabled = state.canCommand,
            modifier = Modifier.weight(1f),
        ) {
            Icon(if (paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null)
            Text(if (paused) strings.resume else strings.pause, Modifier.padding(start = 8.dp))
        }
        OutlinedButton(
            onClick = { confirm = true },
            enabled = state.canCommand,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier.weight(1f),
        ) {
            Icon(Icons.Rounded.Stop, null)
            Text(strings.cancelPrint, Modifier.padding(start = 8.dp))
        }
    }
    if (confirm) {
        ConfirmDialog(strings.cancelTitle, strings.cancelText, strings.cancelConfirm, strings.keepPrinting, { confirm = false }) {
            onEvent(Event.Send(PrinterCommand.Cancel))
        }
    }
}

/** For what cannot be undone. */
@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, dismiss: String, onDismiss: () -> Unit, onConfirm: () -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onConfirm()
                },
                colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.error, MaterialTheme.colorScheme.onError),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss) } },
    )

/** Asks the printer only when the finger lifts. */
@Composable
private fun Percent(label: String, current: Int, range: IntRange, enabled: Boolean, onPicked: (Int) -> Unit) {
    // Holds the picked value until the printer reports something new.
    var picked by remember(current) { mutableStateOf<Int?>(null) }
    // Also when the printer refuses.
    LaunchedEffect(enabled) { if (enabled) picked = null }
    val value = picked ?: current
    Column {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text("$value %", style = MaterialTheme.typography.titleMediumEmphasized)
        }
        val slider = remember { SliderState(trackRange = range.first.toFloat()..range.last.toFloat()) }
        slider.value = value.coerceIn(range).toFloat()
        Slider(
            state = slider,
            onValueChange = { it: Float -> picked = (it / 5).roundToInt() * 5 },
            onValueChangeFinished = { picked?.takeIf { it != current }?.let(onPicked) },
            enabled = enabled,
            modifier = Modifier.semantics { contentDescription = label },
        )
    }
}

private const val BED = -1

@Composable
private fun Temperatures(state: ViewState, printer: Printer, onEvent: (Event) -> Unit) {
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    Text(strings.temperatures, style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.padding(top = 8.dp))
    for (index in printer.heads.map { it.index } + BED) {
        val head = printer.heads.firstOrNull { it.index == index }
        val heater = head?.heater ?: printer.bed
        Surface(
            onClick = { editing = index },
            enabled = state.canCommand,
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (head != null) Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { HeadBadge(head) }
                Text(
                    if (head != null) strings.head(index + 1) else strings.bed,
                    Modifier.weight(1f).padding(vertical = 8.dp),
                    style = MaterialTheme.typography.titleMedium,
                )
                Temperature(heater.temperature, heater.target)
            }
        }
    }
    editing?.let { index ->
        val head = printer.heads.firstOrNull { it.index == index }
        TemperatureDialog(
            title = if (head != null) strings.head(index + 1) else strings.bed,
            target = (head?.heater ?: printer.bed).target.roundToInt(),
            usual = if (head != null) 220 else 60,
            max = if (head != null) 300 else 100,
            onDismiss = { editing = null },
        ) {
            onEvent(Event.Send(if (head != null) PrinterCommand.SetHeadTemperature(index, it) else PrinterCommand.SetBedTemperature(it)))
        }
    }
}

@Composable
private fun TemperatureDialog(title: String, target: Int, usual: Int, max: Int, onDismiss: () -> Unit, onPicked: (Int) -> Unit) {
    var degrees by rememberSaveable { mutableIntStateOf(if (target > 0) target else usual) }
    fun pick(value: Int) {
        onDismiss()
        onPicked(value)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("$degrees°", style = MaterialTheme.typography.displayMediumEmphasized)
                val slider = remember { SliderState(trackRange = 30f..max.toFloat()) }
                slider.value = degrees.toFloat()
                Slider(
                    state = slider,
                    onValueChange = { it: Float -> degrees = (it / 5).roundToInt() * 5 },
                    modifier = Modifier.semantics { contentDescription = title },
                )
            }
        },
        confirmButton = { Button(onClick = { pick(degrees) }) { Text(strings.heat) } },
        dismissButton = { TextButton(onClick = { pick(0) }, enabled = target > 0) { Text(strings.turnOff) } },
    )
}

@Composable
private fun Pieces(printer: Printer, onPiece: (String) -> Unit) {
    Text(strings.pieces, style = MaterialTheme.typography.titleMediumEmphasized, modifier = Modifier.padding(top = 8.dp))
    Text(strings.piecesHint, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        printer.objects.forEachIndexed { i, piece ->
            val excluded = piece.name in printer.excludedObjects
            val label = strings.piece(i + 1) + if (excluded) ", ${strings.excluded}" else ""
            FilterChip(
                selected = piece.name == printer.currentObject,
                onClick = { onPiece(piece.name) },
                label = { Text("${i + 1}") },
                leadingIcon = if (excluded) ({ Icon(Icons.Rounded.Block, null, Modifier.size(18.dp)) }) else null,
                modifier = Modifier.semantics { contentDescription = label },
            )
        }
    }
}

/** What to do with the piece picked in the 3D view. */
@Composable
internal fun PieceCard(state: ViewState, piece: PrintObject, onEvent: (Event) -> Unit) {
    val printer = state.printer ?: return
    var confirm by rememberSaveable(piece.name) { mutableStateOf(false) }
    val name = strings.piece(printer.objects.indexOf(piece) + 1)
    val excluded = piece.name in printer.excludedObjects
    val last = !excluded && printer.objects.count { it.name !in printer.excludedObjects } == 1
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            Modifier.padding(start = 20.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f, fill = false)) {
                Text(name, style = MaterialTheme.typography.titleMediumEmphasized)
                Text(
                    when {
                        excluded -> strings.excluded
                        last -> strings.lastPiece
                        piece.name == printer.currentObject -> strings.printingNow
                        else -> piece.name.substringBefore(".STL").lowercase().replace('_', ' ')
                    },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!excluded && !last) {
                FilledTonalButton(onClick = { confirm = true }, enabled = state.canCommand) { Text(strings.exclude) }
            }
            IconButton(onClick = { onEvent(Event.PiecePicked(null)) }) { Icon(Icons.Rounded.Close, strings.close) }
        }
    }
    if (confirm) {
        ConfirmDialog(strings.excludeTitle(name), strings.excludeText, strings.exclude, strings.keepPrinting, { confirm = false }) {
            onEvent(Event.Send(PrinterCommand.ExcludeObject(piece.name)))
        }
    }
}
