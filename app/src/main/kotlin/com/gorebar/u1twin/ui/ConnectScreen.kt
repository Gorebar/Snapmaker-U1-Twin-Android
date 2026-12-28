package com.gorebar.u1twin.ui

import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toPath
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.Morph
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gorebar.u1twin.presentation.ConnectViewModel
import com.gorebar.u1twin.presentation.ConnectViewModel.Event
import org.koin.androidx.compose.koinViewModel

@Composable
fun ConnectScreen(viewModel: ConnectViewModel = koinViewModel()) {
    val state by viewModel.viewState.collectAsStateWithLifecycle()
    // Android 17 needs it; older versions grant or ignore it silently. A denial shows up as "unreachable".
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.onEvent(Event.Connect)
    }
    val connect = {
        if (android.os.Build.VERSION.SDK_INT >= 37) {
            permission.launch(LOCAL_NETWORK)
        } else {
            viewModel.onEvent(Event.Connect)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Landscape phones: leave room for the form.
        val height = LocalWindowInfo.current.containerSize.height
        val compact = with(LocalDensity.current) { height < 500.dp.roundToPx() }
        FourHeads(Modifier.size(if (compact) 96.dp else 240.dp))
        Spacer(Modifier.height(if (compact) 12.dp else 32.dp))
        Text("U1 Twin", style = MaterialTheme.typography.displayMediumEmphasized, fontWeight = FontWeight.Black)
        Text(
            strings.tagline,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(40.dp))
        val field = Modifier.widthIn(max = 420.dp).fillMaxWidth()
        Nearby(viewModel, enabled = !state.connecting, modifier = field)
        OutlinedTextField(
            value = state.address,
            onValueChange = { viewModel.onEvent(Event.AddressChanged(it)) },
            modifier = field,
            label = { Text(strings.address) },
            placeholder = { Text(strings.addressHint) },
            leadingIcon = { Icon(Icons.Rounded.Print, null) },
            supportingText = state.error?.let {
                {
                    Text(
                        when (it) {
                            ConnectViewModel.Error.INVALID_ADDRESS -> strings.invalidAddress
                            ConnectViewModel.Error.UNREACHABLE -> strings.unreachable
                        },
                    )
                }
            },
            isError = state.error != null,
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { connect() }),
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = connect,
            shapes = ButtonDefaults.shapes(),
            enabled = state.address.isNotBlank() && !state.connecting,
            modifier = field.heightIn(min = 64.dp),
        ) {
            if (state.connecting) LoadingIndicator(Modifier.size(32.dp))
            else Text(strings.connect, style = MaterialTheme.typography.titleMediumEmphasized)
        }
        Spacer(Modifier.height(12.dp))
        FilledTonalButton(
            onClick = { viewModel.onEvent(Event.StartDemo) },
            shapes = ButtonDefaults.shapes(),
            modifier = field.heightIn(min = 56.dp),
        ) { Text(strings.tryDemo) }
    }
}

/** Printers found in the network, one tap away. */
@Composable
private fun Nearby(viewModel: ConnectViewModel, enabled: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    var allowed by remember {
        mutableStateOf(
            android.os.Build.VERSION.SDK_INT < 37 ||
                context.checkSelfPermission(LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    Column(modifier.padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (!allowed) {
            TextButton(onClick = { permission.launch(LOCAL_NETWORK) }) { Text(strings.search) }
            return@Column
        }
        val printers by viewModel.nearby.collectAsStateWithLifecycle(emptyList())
        if (printers.isEmpty()) {
            Text(strings.searching, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        for (printer in printers) {
            Surface(
                onClick = {
                    viewModel.onEvent(Event.AddressChanged(printer.host))
                    viewModel.onEvent(Event.Connect)
                },
                enabled = enabled,
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text(printer.name, style = MaterialTheme.typography.titleMedium)
                    Text(printer.host, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private const val LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

/** Four morphing shapes orbiting a bed: the four heads of the U1. */
@Composable
private fun FourHeads(modifier: Modifier) {
    val turn by rememberInfiniteTransition(label = "heads").animateFloat(
        0f, 1f, infiniteRepeatable(tween(16_000, easing = LinearEasing)), label = "turn",
    )
    val morphs = remember {
        listOf(
            Morph(MaterialShapes.Cookie9Sided, MaterialShapes.Circle),
            Morph(MaterialShapes.Clover4Leaf, MaterialShapes.Square),
            Morph(MaterialShapes.Sunny, MaterialShapes.Cookie6Sided),
            Morph(MaterialShapes.Pill, MaterialShapes.Flower),
        )
    }
    val path = remember { Path() }
    val scheme = MaterialTheme.colorScheme
    val colors = listOf(scheme.primary, scheme.tertiary, scheme.secondary, scheme.primaryContainer)
    Canvas(modifier) {
        val part = size.minDimension * .42f
        morphs.forEachIndexed { i, morph ->
            val phase = kotlin.math.sin((turn * 4 + i * .25f) * 2 * Math.PI).toFloat() / 2 + .5f
            rotate(turn * 360 + i * 90) {
                translate(center.x - part / 2, center.y - size.minDimension * .27f - part / 2) {
                    rotate(-turn * 720, pivot = androidx.compose.ui.geometry.Offset(part / 2, part / 2)) {
                        morph.toPath(phase, path)
                        path.transform(Matrix().apply { scale(part, part) })
                        drawPath(path, colors[i])
                    }
                }
            }
        }
    }
}
