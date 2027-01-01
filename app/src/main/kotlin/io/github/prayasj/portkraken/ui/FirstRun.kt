package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import kotlin.math.sin

private val SHOPS = listOf(SourcePane.STEAM to FileSource.STEAM, SourcePane.GOG to FileSource.GOG, SourcePane.EPIC to FileSource.EPIC)

/** Where the three stores sit round the kraken, as parts of the picture. */
private val AROUND = listOf(Offset(0.16f, 0.14f), Offset(0.84f, 0.14f), Offset(0.5f, 0.9f))

/**
 * The first start, in three steps: what this is, the stores to connect, and the library being put
 * together. [canInstall] false asks for the one permission at the end, through [askPermission].
 */
@Composable
internal fun FirstRun(canInstall: Boolean, askPermission: () -> Unit, onClose: () -> Unit) {
    val p = LocalPalette.current
    var step by rememberSaveable { mutableStateOf(0) }
    var signingIn by remember { mutableStateOf<SourcePane?>(null) }
    val connected = connectedSources()
    val any = SHOPS.any { it.second in connected }
    Dialog(onDismissRequest = { if (step > 0) step-- else onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(p.night), contentAlignment = Alignment.Center) {
            if (step == 0) CoverWall()
            signingIn?.let { GameSourcesDialog(start = it, sheet = true) { signingIn = null } }
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxSize().safeDrawingPadding().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val side = minOf(maxWidth, maxHeight)
                    when (step) {
                        0 -> Flow(side)
                        1 -> Hub(side, connected) { signingIn = it }
                        else -> Swallow(side)
                    }
                }
                Text(
                    stringResource(if (step == 0) R.string.welcome_title else if (step == 1) R.string.first_connect else R.string.first_building),
                    style = MaterialTheme.typography.headlineMedium, color = p.text, textAlign = TextAlign.Center,
                )
                val say = when (step) {
                    0 -> stringResource(R.string.welcome_what) + "\n\n" + stringResource(R.string.welcome_files)
                    1 -> stringResource(R.string.first_connect_help)
                    else -> stringResource(R.string.first_building_help)
                }
                Text(say, style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center)
                val last = step == 2 || step == 1 && !any
                if (last && !canInstall) Text(stringResource(R.string.welcome_permission), style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = TextAlign.Center)
                Button(
                    onClick = {
                        if (!last) step++ else {
                            if (!canInstall) askPermission()
                            onClose()
                        }
                    },
                    modifier = Modifier.fillMaxWidth().focusRing(),
                ) {
                    Text(stringResource(if (step == 0) R.string.first_connect else if (!last) R.string.first_continue else if (canInstall) R.string.welcome_start else R.string.open_settings))
                }
                if (step == 0 || last && !canInstall) TextButton(onClick = onClose, modifier = Modifier.focusRing()) { Text(stringResource(R.string.welcome_later)) }
            }
        }
    }
}

/** Rows of covers from the catalog, dim behind the first step. */
@Composable
private fun CoverWall() {
    val p = LocalPalette.current
    val covers = LocalBannerPorts.current.filter { it.art?.covers.orEmpty().isNotEmpty() }.take(30)
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Column(Modifier.graphicsLayer { rotationZ = -8f; scaleX = 1.3f; scaleY = 1.3f }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            covers.chunked(5).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { row.forEach { PortCover(it, Modifier.size(92.dp, 138.dp)) } } }
        }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(p.night.copy(alpha = 0.6f), p.night))))
    }
}

@Composable
private fun At(side: Dp, at: Offset, size: Dp, modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    Box(Modifier.offset(side * at.x - size / 2, side * at.y - size / 2).size(size).then(modifier), contentAlignment = Alignment.Center) { content() }

/** The stores' marks drift into the kraken, one after another. */
@Composable
private fun Flow(side: Dp) {
    val p = LocalPalette.current
    val clock = rememberClock(waiting = false)
    Box(Modifier.size(side)) {
        At(side, Offset(0.5f, 0.52f), side * 0.46f) { Kraken(side * 0.46f, p.accent, p.night) }
        SHOPS.forEachIndexed { i, (pane, _) ->
            // 0 at its own place, 1 inside the kraken.
            val t = (clock.value / 2.4f + i / 3f) % 1f
            val from = AROUND[i]
            val at = Offset(from.x + (0.5f - from.x) * t * t, from.y + (0.52f - from.y) * t * t)
            At(side, at, 48.dp, Modifier.graphicsLayer { alpha = (1f - t * t * t).coerceIn(0f, 1f); scaleX = 1f - 0.6f * t * t; scaleY = scaleX }) { SourceMark(pane, 48.dp) }
        }
    }
}

/** The kraken in the middle with a stream from each store; a store pressed signs in. */
@Composable
private fun Hub(side: Dp, connected: Set<FileSource>, onPick: (SourcePane) -> Unit) {
    val p = LocalPalette.current
    val clock = rememberClock(waiting = false)
    Box(Modifier.size(side)) {
        Canvas(Modifier.fillMaxSize()) {
            val middle = Offset(size.width * 0.5f, size.height * 0.52f)
            val dash = 10.dp.toPx()
            SHOPS.forEachIndexed { i, (_, source) ->
                val on = source in connected
                val from = Offset(size.width * AROUND[i].x, size.height * AROUND[i].y)
                drawLine(
                    if (on) p.accent else p.raised, from, middle, strokeWidth = 3.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash), if (on) -(clock.value * 3f % 2f) * dash else 0f),
                )
            }
        }
        At(side, Offset(0.5f, 0.52f), side * 0.34f) { Kraken(side * 0.34f, p.accent, p.night) }
        SHOPS.forEachIndexed { i, (pane, source) ->
            val on = source in connected
            At(side, AROUND[i], 72.dp, Modifier.focusRing(CardShape).background(p.surface, CardShape).clickable(role = Role.Button) { onPick(pane) }) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SourceMark(pane, 36.dp)
                    Text(if (on) "\u2713" else "+", style = MaterialTheme.typography.titleSmall, color = if (on) p.accentText else p.muted)
                }
            }
        }
    }
}

/** Covers fall into the kraken while the library is put together. */
@Composable
private fun Swallow(side: Dp) {
    val p = LocalPalette.current
    val clock = rememberClock(waiting = false)
    val covers = LocalBannerPorts.current.filter { it.art?.covers.orEmpty().isNotEmpty() }.take(8)
    Box(Modifier.size(side)) {
        At(side, Offset(0.5f, 0.55f), side * 0.44f) {
            Kraken(side * 0.44f, p.accent, p.night, Modifier.graphicsLayer { scaleX = 1f + 0.04f * sin(clock.value * 8f); scaleY = scaleX })
        }
        covers.forEachIndexed { i, port ->
            val t = (clock.value / 2f + i / covers.size.toFloat()) % 1f
            val from = Offset(0.5f + 0.44f * kotlin.math.cos(i * 2.4f), 0.5f + 0.44f * sin(i * 2.4f))
            val at = Offset(from.x + (0.5f - from.x) * t, from.y + (0.55f - from.y) * t)
            At(side, at, 60.dp, Modifier.graphicsLayer { alpha = (1f - t * t).coerceIn(0f, 1f); scaleX = 1f - 0.8f * t; scaleY = scaleX; rotationZ = 120f * t }) {
                PortCover(port, Modifier.size(40.dp, 60.dp))
            }
        }
    }
}
