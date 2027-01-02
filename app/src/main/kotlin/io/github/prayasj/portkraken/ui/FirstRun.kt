package io.github.prayasj.portkraken.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import java.text.NumberFormat
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val SHOPS = listOf(SourcePane.STEAM to FileSource.STEAM, SourcePane.EPIC to FileSource.EPIC, SourcePane.GOG to FileSource.GOG, SourcePane.AMAZON to FileSource.AMAZON)

/** The colour of the logo's own tile, as on the launcher icon. */
private val LogoTile = Color(0xFF7A55E6)

private val ButtonShape = RoundedCornerShape(10.dp)
private val NodeShape = RoundedCornerShape(18.dp)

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
    val counts = storeCounts(connected)
    val last = step == 2 || step == 1 && !any
    val next: () -> Unit = {
        if (!last) step++ else {
            if (!canInstall) askPermission()
            onClose()
        }
    }
    Dialog(onDismissRequest = { if (step > 0) step-- else onClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(p.night)) {
            signingIn?.let { GameSourcesDialog(start = it, sheet = true) { signingIn = null } }
            when (step) {
                0 -> Welcome(next, onClose)
                1 -> Connect(connected, counts, last && !canInstall, last, canInstall, { signingIn = it }, next, onClose)
                else -> Building(counts.values.sum(), canInstall, next, onClose)
            }
        }
    }
}

/** How many games each connected store has listed so far. */
@Composable
private fun storeCounts(connected: Set<FileSource>): Map<FileSource, Int> {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val steam by app.steam.library.collectAsStateWithLifecycle()
    val gog by app.gog.library.collectAsStateWithLifecycle()
    val epic by app.epic.library.collectAsStateWithLifecycle()
    val amazon by app.amazon.library.collectAsStateWithLifecycle()
    return mapOf(FileSource.STEAM to steam.size, FileSource.EPIC to epic.size, FileSource.GOG to gog.size, FileSource.AMAZON to amazon.size)
        .filterKeys { it in connected }
}

private fun number(n: Int): String = NumberFormat.getIntegerInstance().format(n)

/** A soft light of [color] behind an element, reaching [reach] past it. */
private fun Modifier.glow(color: Color, reach: Dp, strength: () -> Float = { 1f }): Modifier = drawBehind {
    val radius = size.maxDimension / 2 + reach.toPx()
    val s = strength()
    if (s > 0f) drawCircle(
        Brush.radialGradient(0f to color.copy(alpha = 0.75f * s), 0.5f to color.copy(alpha = 0.4f * s), 1f to Color.Transparent, center = center, radius = radius),
        radius,
    )
}

/** The logo on its rounded tile. */
@Composable
private fun LogoBadge(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(LogoTile, RoundedCornerShape(size * 0.23f)), contentAlignment = Alignment.Center) {
        Kraken(size / 1.2f, Color.White, LogoTile, Modifier.offset(y = size / 60))
    }
}

@Composable
private fun StartButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = true, arrow: Boolean = false) {
    val p = LocalPalette.current
    val fill = if (primary) p.sweep() else SolidColor(p.surface)
    val ink = if (primary) p.inkOnAccent else p.text
    Row(
        modifier.focusRing(ButtonShape).clip(ButtonShape).background(fill).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold), color = ink, textAlign = TextAlign.Center)
        if (arrow) Icon(MingIcons.Forward, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
    }
}

// Step 1: the welcome.

@Composable
private fun Welcome(onStart: () -> Unit, onSkip: () -> Unit) {
    val p = LocalPalette.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        val short = wide && maxHeight < 520.dp
        // A tablet has room for wider columns.
        val column = if (minOf(maxWidth, maxHeight) >= 700.dp) (maxWidth * 0.22f).coerceIn(150.dp, 260.dp) else (maxWidth * 0.28f).coerceIn(110.dp, 180.dp)
        CoverWall(column, wide, if (wide) Modifier.fillMaxHeight().fillMaxWidth(0.62f) else Modifier.fillMaxWidth().fillMaxHeight(0.7f))
        val clock = rememberClock(waiting = false)
        // Which of the five words shows; its source's mark is lit with it.
        val word by remember { derivedStateOf { ((clock.value + 0.6f) / 2f).toInt() % 5 } }
        val pane = if (wide) {
            Modifier.align(Alignment.CenterEnd).safeDrawingPadding().padding(end = maxWidth * 0.03f).width(minOf(maxWidth * 0.42f, 400.dp))
        } else {
            Modifier.align(Alignment.BottomCenter).safeDrawingPadding().widthIn(max = 440.dp).fillMaxWidth()
        }
        Column(
            pane.verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = if (short) 8.dp else 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 14.dp),
        ) {
            Flow(word, clock, short)
            val title = MaterialTheme.typography.headlineMedium.copy(
                fontSize = if (short) 22.sp else if (wide) 24.sp else 30.sp, lineHeight = if (short) 26.sp else if (wide) 29.sp else 35.sp,
            )
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.first_play_your), style = title, color = p.text, textAlign = TextAlign.Center)
                val accent = lerp(p.accent, p.accentText, 0.4f)
                Text(
                    stringResource(WORDS[word]), style = title.copy(shadow = Shadow(p.accent, blurRadius = 40f)), color = accent, maxLines = 1,
                    modifier = Modifier.graphicsLayer {
                        val u = (clock.value + 0.6f) % 2f
                        val coming = (u / 0.3f).coerceIn(0f, 1f)
                        val going = ((u - 1.8f) / 0.2f).coerceIn(0f, 1f)
                        alpha = coming * (1f - going)
                        translationY = (1f - coming - going) * 16.dp.toPx()
                    },
                )
            }
            val start = stringResource(R.string.welcome_start)
            val skip = stringResource(R.string.first_skip)
            if (short) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StartButton(skip, onSkip, Modifier.weight(1f), primary = false)
                StartButton(start, onStart, Modifier.weight(1f), arrow = true)
            } else Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                StartButton(start, onStart, Modifier.fillMaxWidth(), arrow = true)
                StartButton(skip, onSkip, Modifier.fillMaxWidth(), primary = false)
            }
            Text(stringResource(R.string.welcome_files), style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = TextAlign.Center)
        }
    }
}

private val WORDS = listOf(R.string.first_word_steam, R.string.first_word_epic, R.string.first_word_gog, R.string.first_word_amazon, R.string.first_word_ports)

/** Three tilted columns of covers from the catalog, scrolling, fading towards the words. */
@Composable
private fun CoverWall(column: Dp, wide: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val covers = LocalBannerPorts.current.filter { it.art?.covers.orEmpty().isNotEmpty() }.take(24)
    val clock = rememberClock(waiting = false)
    Box(modifier.clipToBounds()) {
        if (covers.isNotEmpty()) Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = -7f; scaleX = 1.18f; scaleY = 1.18f }) {
            Row(Modifier.fillMaxSize().wrapContentSize(Alignment.TopCenter, unbounded = true), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                repeat(3) { c ->
                    val own = List(8) { covers[(c * 8 + it) % covers.size] }
                    Column(
                        Modifier.width(column).graphicsLayer {
                            // The list is there twice, so half its height brings it back to the start.
                            val t = (clock.value / (34f + c * 9f)) % 1f
                            translationY = -size.height / 2 * if (c == 1) 1f - t else t
                        },
                    ) {
                        (own + own).forEach { PortCover(it, Modifier.padding(bottom = 10.dp).width(column)) }
                    }
                }
            }
        }
        val stops = arrayOf((if (wide) 0.6f else 0.45f) to Color.Transparent, 1f to p.night)
        Box(Modifier.matchParentSize().background(if (wide) Brush.horizontalGradient(*stops) else Brush.verticalGradient(*stops)))
    }
}

/** The five sources' marks, each with a dashed stream into the kraken. */
@Composable
private fun Flow(word: Int, clock: State<Float>, short: Boolean) {
    val p = LocalPalette.current
    val disc = if (short) 36.dp else 46.dp
    val stream = lerp(p.accent, p.accentText, 0.35f)
    Column(Modifier.width(if (short) 240.dp else 300.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(Modifier.fillMaxWidth()) {
            listOf(SourcePane.STEAM, SourcePane.EPIC, SourcePane.GOG, SourcePane.AMAZON, null).forEachIndexed { i, pane ->
                val lit by animateFloatAsState(if (word == i) 1f else 0f, label = "lit")
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Box(
                        Modifier.graphicsLayer {
                            translationY = -6.dp.toPx() * lit
                            scaleX = 1f + 0.14f * lit
                            scaleY = scaleX
                        }.glow(p.accent, 14.dp) { lit }.size(disc).background(p.surface, CircleShape).border(1.dp, p.raised, CircleShape)
                            .graphicsLayer { alpha = 0.55f + 0.45f * lit },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(pane?.let(::sourceIcon) ?: HugeIcons.Box, contentDescription = null, tint = p.text, modifier = Modifier.size(disc * 0.52f))
                    }
                }
            }
        }
        Canvas(Modifier.fillMaxWidth().height(if (short) 28.dp else 48.dp)) {
            val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 7.dp.toPx()), -(clock.value / 0.8f % 1f) * 13.dp.toPx())
            for (i in 0..4) {
                val x = size.width * (i * 2 + 1) / 10
                val path = Path().apply {
                    moveTo(x, 0f)
                    cubicTo(x, size.height * 0.64f, size.width / 2, size.height * 0.36f, size.width / 2, size.height)
                }
                drawPath(path, stream, style = Stroke(2.dp.toPx(), pathEffect = dash))
            }
        }
        val mark = if (short) 54.dp else 76.dp
        LogoBadge(mark, Modifier.glow(p.accent, 28.dp))
    }
}

// Step 2: the stores.

@Composable
private fun Connect(
    connected: Set<FileSource>, counts: Map<FileSource, Int>, askFirst: Boolean, last: Boolean, canInstall: Boolean,
    onPick: (SourcePane) -> Unit, onNext: () -> Unit, onLater: () -> Unit,
) {
    val p = LocalPalette.current
    val total = counts.values.sum()
    BoxWithConstraints(
        Modifier.fillMaxSize().drawBehind {
            drawRect(Brush.radialGradient(listOf(p.surface, p.night), Offset(size.width / 2, size.height * 0.45f), size.maxDimension * 0.45f))
        }.safeDrawingPadding(),
        contentAlignment = Alignment.Center,
    ) {
        val wide = maxWidth > maxHeight
        val short = wide && maxHeight < 520.dp
        val density = LocalDensity.current
        // A tablet gets everything a quarter bigger.
        val zoom = if (maxWidth >= 700.dp && maxHeight >= 700.dp) 1.25f else 1f
        CompositionLocalProvider(LocalDensity provides Density(density.density * zoom, density.fontScale)) {
            val align = if (wide) Alignment.Start else Alignment.CenterHorizontally
            val centred = if (wide) TextAlign.Start else TextAlign.Center
            val header: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val size = if (short) 21.sp else 26.sp
                    Text(stringResource(R.string.first_connect), style = MaterialTheme.typography.headlineMedium.copy(fontSize = size, lineHeight = size * 1.2f), color = p.text, textAlign = centred)
                    Text(stringResource(R.string.first_connect_appear), style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = centred)
                }
            }
            val footer: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = align, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // A store that is connected but not yet read has no number to give.
                    if (total > 0 || counts.isEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        val big = if (short) 24.sp else 34.sp
                        Text(
                            number(total), modifier = Modifier.alignByBaseline(),
                            style = MaterialTheme.typography.headlineMedium.copy(fontSize = big, lineHeight = big * 1.2f, shadow = Shadow(p.accent, blurRadius = 44f)),
                            color = lerp(p.accent, p.accentText, 0.4f),
                        )
                        Text(
                            if (total == 0) stringResource(R.string.first_games_yet)
                            else if (SHOPS.all { it.second in connected }) stringResource(R.string.first_all_connected)
                            else pluralStringResource(R.plurals.first_games_found, total),
                            modifier = Modifier.alignByBaseline(), style = MaterialTheme.typography.bodyMedium, color = p.muted,
                        )
                    }
                    if (askFirst) Text(stringResource(R.string.welcome_permission), style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = centred)
                    StartButton(
                        if (last && !canInstall) stringResource(R.string.open_settings)
                        else if (total > 0) pluralStringResource(R.plurals.first_continue_games, total, number(total))
                        else stringResource(R.string.first_continue),
                        onNext, Modifier.fillMaxWidth(),
                    )
                    if (askFirst) StartButton(stringResource(R.string.welcome_later), onLater, Modifier.fillMaxWidth(), primary = false)
                }
            }
            if (wide) Row(
                Modifier.widthIn(max = 980.dp).fillMaxSize().padding(horizontal = if (short) 16.dp else 18.dp, vertical = if (short) 12.dp else 22.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(
                    Modifier.weight(0.8f).fillMaxHeight().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(if (short) 8.dp else 14.dp, Alignment.CenterVertically),
                ) {
                    header()
                    footer()
                }
                Hub(connected, counts, short, onPick, Modifier.weight(1.2f).fillMaxHeight())
            } else Column(
                Modifier.widthIn(max = 520.dp).fillMaxSize().padding(horizontal = 18.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                header()
                Hub(connected, counts, false, onPick, Modifier.weight(1f).fillMaxWidth())
                footer()
            }
        }
    }
}

/** The kraken in the middle with a stream from each store; a store pressed signs in. */
@Composable
private fun Hub(connected: Set<FileSource>, counts: Map<FileSource, Int>, short: Boolean, onPick: (SourcePane) -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    val clock = rememberClock(waiting = false)
    val disc = if (short) 46.dp else 64.dp
    val core = if (short) 62.dp else 92.dp
    BoxWithConstraints(modifier) {
        val w = maxWidth
        val h = maxHeight
        Canvas(Modifier.fillMaxSize()) {
            fun x(v: Float) = size.width * v / 100
            fun y(v: Float) = size.height * v / 100
            SHOPS.forEach { (pane, source) ->
                val path = Path().apply {
                    when (pane) {
                        SourcePane.STEAM -> { moveTo(x(18f), y(20f)); cubicTo(x(40f), y(20f), x(50f), y(28f), x(50f), y(50f)) }
                        SourcePane.EPIC -> { moveTo(x(82f), y(20f)); cubicTo(x(60f), y(20f), x(50f), y(28f), x(50f), y(50f)) }
                        SourcePane.GOG -> { moveTo(x(18f), y(80f)); cubicTo(x(40f), y(80f), x(50f), y(72f), x(50f), y(50f)) }
                        else -> { moveTo(x(82f), y(80f)); cubicTo(x(60f), y(80f), x(50f), y(72f), x(50f), y(50f)) }
                    }
                }
                drawPath(
                    path, if (source in connected) p.installed else p.raised,
                    style = if (source in connected) Stroke(3.5.dp.toPx(), cap = StrokeCap.Round)
                    else Stroke(2.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 7.dp.toPx()))),
                )
            }
        }
        LogoBadge(
            core,
            Modifier.offset(w / 2 - core / 2, h / 2 - core / 2)
                .graphicsLayer { scaleX = 1.04f - 0.04f * cos(clock.value * (2 * PI.toFloat() / 3f)); scaleY = scaleX }
                .glow(p.accent, if (connected.isEmpty()) 20.dp else 34.dp),
        )
        SHOPS.forEach { (pane, source) ->
            val on = source in connected
            val at = when (pane) {
                SourcePane.STEAM -> Offset(0.18f, 0.2f)
                SourcePane.EPIC -> Offset(0.82f, 0.2f)
                SourcePane.GOG -> Offset(0.18f, 0.8f)
                else -> Offset(0.82f, 0.8f)
            }
            Column(
                Modifier.offset(w * at.x - 65.dp, h * at.y - disc / 2 - 12.dp).width(130.dp)
                    .focusRing(NodeShape).clip(NodeShape).clickable(role = Role.Button) { onPick(pane) }.padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(Modifier.size(disc)) {
                    Box(
                        Modifier.fillMaxSize()
                            .glow(if (on) p.installed.copy(alpha = 0.5f) else p.accent.copy(alpha = 0.4f), 10.dp) {
                                // A store still to connect pulses, to invite a press.
                                if (on) 1f else 0.5f - 0.5f * cos(clock.value * (2 * PI.toFloat() / 2.2f))
                            }
                            .background(p.surface, CircleShape).border(1.5.dp, if (on) p.installed else p.raised, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { sourceIcon(pane)?.let { Icon(it, contentDescription = null, tint = p.text, modifier = Modifier.size(disc / 2)) } }
                    if (on) Box(
                        Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp).size(if (short) 20.dp else 26.dp).background(p.installed, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) { Icon(MingIcons.Check, contentDescription = null, tint = p.onInstalled, modifier = Modifier.size(if (short) 12.dp else 16.dp)) }
                }
                Text(
                    when (pane) { SourcePane.STEAM -> "Steam"; SourcePane.EPIC -> "Epic"; SourcePane.GOG -> "GOG"; else -> "Amazon" },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = p.text, maxLines = 1,
                )
                val count = counts[source] ?: 0
                Text(
                    if (!on) stringResource(R.string.first_tap_connect)
                    else if (count > 0) pluralStringResource(R.plurals.first_games, count, number(count))
                    else stringResource(R.string.first_connected),
                    style = MaterialTheme.typography.bodySmall, color = if (on) p.installed else p.muted, maxLines = 1,
                )
            }
        }
    }
}

// Step 3: the library being put together.

@Composable
private fun Building(total: Int, canInstall: Boolean, onDone: () -> Unit, onLater: () -> Unit) {
    val p = LocalPalette.current
    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.Center) {
        val short = maxWidth > maxHeight && maxHeight < 520.dp
        val side = if (short) maxHeight * 0.44f else minOf(maxWidth * 0.72f, maxHeight * 0.6f, 340.dp)
        val shaded = Shadow(p.night, blurRadius = 20f)
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(if (short) 10.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(if (short) 6.dp else 12.dp),
        ) {
            val title = MaterialTheme.typography.headlineSmall.copy(fontSize = if (short) 18.sp else 24.sp, shadow = shaded)
            Text(stringResource(R.string.first_building), Modifier.zIndex(1f), style = title, color = p.text, textAlign = TextAlign.Center)
            Gulp(side, Modifier.padding(vertical = if (short) 8.dp else 18.dp))
            if (total > 0) Column(Modifier.zIndex(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val big = if (short) 30.sp else 46.sp
                Text(number(total), style = MaterialTheme.typography.headlineLarge.copy(fontSize = big, lineHeight = big, shadow = shaded), color = p.accentText)
                Text(pluralStringResource(R.plurals.first_games_label, total), style = MaterialTheme.typography.bodyMedium.copy(shadow = shaded), color = p.muted)
            }
            Text(
                stringResource(R.string.first_building_help), Modifier.zIndex(1f),
                style = MaterialTheme.typography.bodyMedium.copy(shadow = shaded), color = p.muted, textAlign = TextAlign.Center,
            )
            if (!canInstall) Text(stringResource(R.string.welcome_permission), style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = TextAlign.Center)
            StartButton(
                stringResource(if (canInstall) R.string.welcome_start else R.string.open_settings),
                onDone, Modifier.zIndex(1f).widthIn(min = 220.dp), arrow = canInstall,
            )
            if (!canInstall) StartButton(stringResource(R.string.welcome_later), onLater, Modifier.widthIn(min = 220.dp), primary = false)
        }
    }
}

/** Covers spiral into the kraken, inside a ring that turns while the library is read. */
@Composable
private fun Gulp(side: Dp, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val clock = rememberClock(waiting = false)
    val covers = LocalBannerPorts.current.filter { it.art?.covers.orEmpty().isNotEmpty() }.take(14)
    val pull = remember { CubicBezierEasing(0.5f, 0f, 0.9f, 0.6f) }
    Box(modifier.size(side), contentAlignment = Alignment.Center) {
        covers.forEachIndexed { i, port ->
            PortCover(
                port,
                Modifier.width(side * 0.13f).graphicsLayer {
                    val t = (clock.value / 2f + 1f - (i % 7) * 0.14f) % 1f
                    val e = pull.transform(t)
                    val angle = (i * 360f / 14 + 60f * e) * (PI.toFloat() / 180f)
                    val radius = side.toPx() * 0.556f * (1f - e)
                    translationX = radius * sin(angle)
                    translationY = -radius * cos(angle)
                    scaleX = 1f - 0.85f * e
                    scaleY = scaleX
                    alpha = if (t < 0.2f) t / 0.2f else 1f - pull.transform((t - 0.2f) / 0.8f)
                },
            )
        }
        Canvas(Modifier.fillMaxSize()) {
            val inset = size.width * 0.04f
            val ring = Size(size.width - 2 * inset, size.height - 2 * inset)
            val width = size.width * 0.02f
            drawArc(p.surface, 0f, 360f, false, Offset(inset, inset), ring, style = Stroke(width))
            // No share done is known, so the arc goes round and does not fill.
            drawArc(p.accentText, clock.value * 220f - 90f, 90f, false, Offset(inset, inset), ring, style = Stroke(width, cap = StrokeCap.Round))
        }
        LogoBadge(
            side * 0.36f,
            Modifier.graphicsLayer { scaleX = 1.035f - 0.035f * cos(clock.value * (2 * PI.toFloat() / 1.2f)); scaleY = scaleX }.glow(p.accent, 30.dp),
        )
    }
}
