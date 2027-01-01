package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import io.github.prayasj.portkraken.R
import androidx.compose.ui.res.stringResource
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.geometry.Rect
import androidx.compose.runtime.DisposableEffect
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButtonColors
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProgressIndicatorDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.prayasj.portkraken.data.AppStyle
import io.github.prayasj.portkraken.ui.theme.LocalAppStyle
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/*
 * The app's controls. They have the names of Material's so every screen of this package uses them
 * without knowing: in the Console look they are PortKraken's own (keys that sink, a bar the kraken
 * rides), in the other styles they are Material's, unchanged.
 */

internal val isConsole: Boolean
    @Composable get() = LocalAppStyle.current == AppStyle.CONSOLE

internal val KeyShape = RoundedCornerShape(12.dp)
internal val ChipShape = RoundedCornerShape(10.dp)
internal val TagShape = RoundedCornerShape(8.dp)

/** Quick at first and slightly past its mark, like a spring. */
internal val Springy = CubicBezierEasing(0.2f, 1.2f, 0.3f, 1f)

internal enum class KeyKind { PRIMARY, SECONDARY, QUIET }

/** What a TextButton is in its place: in a pop-up the answers are keys, elsewhere it is only text. */
private val LocalTextKey = staticCompositionLocalOf { KeyKind.QUIET }

private val KeyEdge = 4.dp

/** Every key and square button is this high, so those in a line sit level. */
internal val KeyHeight = 48.dp

/** A key. The main one has a darker lower edge, which it sinks into while pressed; the others are flat, so that one stands out. */
@Composable
internal fun Key(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    kind: KeyKind = KeyKind.PRIMARY,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp),
    face: Color? = null,
    edge: Color? = null,
    arrangement: Arrangement.Horizontal = Arrangement.Center,
    interaction: MutableInteractionSource = remember { MutableInteractionSource() },
    content: @Composable RowScope.() -> Unit,
) {
    val p = LocalPalette.current
    val pressed by interaction.collectIsPressedAsState()
    val sink by animateDpAsState(if (pressed) KeyEdge - 1.dp else 0.dp, tween(100), label = "key")
    val top = face ?: when (kind) {
        KeyKind.PRIMARY -> p.accent
        KeyKind.SECONDARY -> if (pressed) p.raisedEdge else p.raised
        KeyKind.QUIET -> if (pressed) p.raised else Color.Transparent
    }
    val raised = kind == KeyKind.PRIMARY
    val under = edge ?: when (kind) {
        KeyKind.PRIMARY -> p.accentEdge
        KeyKind.SECONDARY -> p.raisedEdge
        KeyKind.QUIET -> Color.Transparent
    }
    CompositionLocalProvider(LocalContentColor provides if (kind == KeyKind.PRIMARY) p.onAccent else p.text) {
        ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold)) {
            Row(
                modifier
                    .defaultMinSize(minWidth = 64.dp, minHeight = KeyHeight)
                    .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
                    .drawBehind {
                        val radius = CornerRadius(12.dp.toPx())
                        val lip = if (raised) KeyEdge.toPx() else 0f
                        val down = sink.toPx().coerceAtMost(lip)
                        if (lip > 0f) drawRoundRect(under, Offset(0f, down), Size(size.width, size.height - down), radius)
                        drawRoundRect(top, Offset(0f, down), Size(size.width, size.height - lip), radius)
                    }
                    .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
                    .padding(contentPadding)
                    .padding(top = 8.dp, bottom = 8.dp + if (raised) KeyEdge else 0.dp)
                    .offset(y = if (raised) sink else 0.dp),
                horizontalArrangement = arrangement,
                verticalAlignment = Alignment.CenterVertically,
                content = content,
            )
        }
    }
}

/** The picture of a key, for a line that is pressed as a whole. */
@Composable
internal fun KeyFace(label: String, pressed: Boolean, main: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val sink by animateDpAsState(if (pressed) KeyEdge - 1.dp else 0.dp, tween(100), label = "key")
    Text(
        label, maxLines = 1, color = if (main) p.onAccent else p.text,
        style = MaterialTheme.typography.labelLarge.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold),
        modifier = modifier.drawBehind {
            val radius = CornerRadius(12.dp.toPx())
            val lip = KeyEdge.toPx()
            val down = sink.toPx()
            drawRoundRect(if (main) p.accentEdge else p.raisedEdge, Offset(0f, down), Size(size.width, size.height - down), radius)
            drawRoundRect(if (main) p.accent else p.raised, Offset(0f, down), Size(size.width, size.height - lip), radius)
        }.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 12.dp + KeyEdge).offset(y = sink),
    )
}

@Composable
internal fun Button(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: ButtonColors? = null,
    contentPadding: PaddingValues? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (isConsole) {
        Key(onClick, modifier, enabled, KeyKind.PRIMARY, contentPadding ?: PaddingValues(horizontal = 24.dp), content = content)
    } else {
        androidx.compose.material3.Button(
            onClick, modifier, enabled, shape ?: ButtonDefaults.shape, colors ?: ButtonDefaults.buttonColors(),
            contentPadding = contentPadding ?: ButtonDefaults.ContentPadding, content = content,
        )
    }
}

@Composable
internal fun OutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: ButtonColors? = null,
    border: BorderStroke? = ButtonDefaults.outlinedButtonBorder(enabled),
    contentPadding: PaddingValues? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (isConsole) {
        Key(onClick, modifier, enabled, KeyKind.SECONDARY, contentPadding ?: PaddingValues(horizontal = 24.dp), content = content)
    } else {
        androidx.compose.material3.OutlinedButton(
            onClick, modifier, enabled, shape ?: ButtonDefaults.outlinedShape, colors ?: ButtonDefaults.outlinedButtonColors(),
            border = border, contentPadding = contentPadding ?: ButtonDefaults.ContentPadding, content = content,
        )
    }
}

@Composable
internal fun TextButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shape: Shape? = null,
    colors: ButtonColors? = null,
    contentPadding: PaddingValues? = null,
    content: @Composable RowScope.() -> Unit,
) {
    if (isConsole) {
        val kind = LocalTextKey.current
        val side = if (kind == KeyKind.QUIET) 14.dp else 24.dp
        Key(onClick, modifier, enabled, kind, contentPadding ?: PaddingValues(horizontal = side), content = content)
    } else {
        androidx.compose.material3.TextButton(
            onClick, modifier, enabled, shape ?: ButtonDefaults.textShape, colors ?: ButtonDefaults.textButtonColors(),
            contentPadding = contentPadding ?: ButtonDefaults.TextButtonContentPadding, content = content,
        )
    }
}

@Composable
internal fun IconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: IconButtonColors? = null,
    content: @Composable () -> Unit,
) {
    if (!isConsole) {
        androidx.compose.material3.IconButton(onClick, modifier, enabled, colors ?: IconButtonDefaults.iconButtonColors(), content = content)
        return
    }
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.92f else 1f, tween(100), label = "icon")
    Box(
        modifier
            .defaultMinSize(minWidth = KeyHeight, minHeight = KeyHeight)
            .graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else 0.45f }
            .background(if (pressed) p.raised else p.surface, KeyShape)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) { CompositionLocalProvider(LocalContentColor provides p.text, content = content) }
}

/** A pop-up: a panel that springs up, its title, its text and its answers as keys. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    properties: DialogProperties = DialogProperties(),
) {
    if (!isConsole) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = onDismissRequest, confirmButton = confirmButton, modifier = modifier,
            dismissButton = dismissButton, icon = icon, title = title, text = text, properties = properties,
        )
        return
    }
    val p = LocalPalette.current
    Dialog(
        onDismissRequest,
        DialogProperties(
            dismissOnBackPress = properties.dismissOnBackPress,
            dismissOnClickOutside = properties.dismissOnClickOutside,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Column(
            Modifier.padding(16.dp).popIn().then(modifier).widthIn(min = 280.dp, max = 640.dp)
                .background(p.surface, RoundedCornerShape(p.corner)).padding(24.dp),
        ) {
            CompositionLocalProvider(LocalContentColor provides p.text) {
                icon?.invoke()
                title?.let { ProvideTextStyle(MaterialTheme.typography.headlineSmall, it) }
                text?.let {
                    Spacer(Modifier.height(12.dp))
                    // Long texts scroll; the answers stay in sight.
                    Box(Modifier.weight(1f, fill = false)) { ProvideTextStyle(MaterialTheme.typography.bodyLarge, it) }
                }
                Spacer(Modifier.height(24.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    CompositionLocalProvider(LocalTextKey provides KeyKind.PRIMARY, content = confirmButton)
                    dismissButton?.let { CompositionLocalProvider(LocalTextKey provides KeyKind.SECONDARY, content = it) }
                }
            }
        }
    }
}

/** The game a confirmation is about, when its screen has one: the dialog shows its art. */
internal val LocalConfirmArt = staticCompositionLocalOf<io.github.prayasj.portkraken.core.catalog.Port?> { null }

/** A confirmation: the game's art, the question, and two keys side by side. [keep] comes first, so a stray press stays safe. */
@Composable
internal fun ArtDialog(onDismissRequest: () -> Unit, title: String, text: String, keep: @Composable () -> Unit, go: @Composable () -> Unit) {
    val p = LocalPalette.current
    val art = LocalConfirmArt.current
    Dialog(onDismissRequest, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(18.dp).popIn().widthIn(max = 340.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(p.surface).border(1.dp, p.raisedEdge, RoundedCornerShape(24.dp)).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (art != null) PortBackdrop(art, Modifier.fillMaxWidth().height(140.dp))
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = p.text, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f), propagateMinConstraints = true) { CompositionLocalProvider(LocalTextKey provides KeyKind.SECONDARY, content = keep) }
                    Box(Modifier.weight(1f), propagateMinConstraints = true) { CompositionLocalProvider(LocalTextKey provides KeyKind.PRIMARY, content = go) }
                }
            }
        }
    }
}

/** Springs up into place when it appears. */
@Composable
internal fun Modifier.popIn(): Modifier {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(260, easing = Springy)) }
    return graphicsLayer {
        val v = shown.value
        alpha = (v * 1.6f).coerceIn(0f, 1f)
        translationY = (1 - v) * 60.dp.toPx()
        scaleX = 0.94f + 0.06f * v
        scaleY = scaleX
    }
}

/** Rises into place; [index] delays it, so a row of covers arrives one after the other. */
@Composable
internal fun Modifier.riseIn(index: Int, enabled: Boolean = true): Modifier {
    if (!enabled) return this
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { shown.animateTo(1f, tween(380, delayMillis = index.coerceAtMost(14) * 45, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f))) }
    return graphicsLayer {
        alpha = (shown.value * 1.4f).coerceIn(0f, 1f)
        translationY = (1 - shown.value) * 46.dp.toPx()
    }
}

/** Whether the kraken rides the progress bars here: not in lists of downloads, which have no room. */
internal val LocalRider = staticCompositionLocalOf { true }

/** A bar with a known end. */
@Composable
internal fun LinearProgressIndicator(progress: () -> Float, modifier: Modifier = Modifier) {
    if (!isConsole) {
        androidx.compose.material3.LinearProgressIndicator(progress = progress, modifier = modifier)
        return
    }
    val p = LocalPalette.current
    val shown by animateFloatAsState(progress().coerceIn(0f, 1f), spring(stiffness = Spring.StiffnessLow), label = "progress")
    val rides = LocalRider.current
    BoxWithConstraints(modifier.semantics(mergeDescendants = true) { progressBarRangeInfo = ProgressBarRangeInfo(progress().coerceIn(0f, 1f), 0f..1f) }) {
        val rider = 52.dp
        val full = maxWidth
        Column {
            if (rides && progress() < 1f) {
                val clock = rememberClock()
                Box(Modifier.offset { IntOffset((full * shown - rider / 2).coerceIn(0.dp, (full - rider).coerceAtLeast(0.dp)).roundToPx(), 0) }) {
                    // Its arms hang over the bar.
                    Kraken(rider, p.text, p.surface, Modifier.height(rider - 6.dp)) { swimming(clock.value) }
                }
            }
            Canvas(Modifier.fillMaxWidth().height(12.dp)) {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(p.raised, cornerRadius = r)
                if (shown > 0f) drawRoundRect(p.accent, size = Size((size.width * shown).coerceAtLeast(size.height), size.height), cornerRadius = r)
            }
        }
    }
}

/** A bar with no known end: a piece of it runs across. */
@Composable
internal fun LinearProgressIndicator(modifier: Modifier = Modifier) {
    if (!isConsole) {
        androidx.compose.material3.LinearProgressIndicator(modifier = modifier)
        return
    }
    val p = LocalPalette.current
    val clock = rememberClock()
    val ease = remember { CubicBezierEasing(0.5f, 0f, 0.3f, 1f) }
    Canvas(modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }.height(10.dp).clip(RoundedCornerShape(50))) {
        drawRect(p.raised)
        val at = -0.35f + 1.35f * ease.transform(clock.value % 1.6f / 1.6f)
        drawRoundRect(p.accent, Offset(size.width * at, 0f), Size(size.width * 0.35f, size.height), CornerRadius(size.height / 2))
    }
}

private val Curl: Path by lazy { PathParser().parsePathString("M21 12 A9 9 0 1 0 12 21 A5.5 5.5 0 0 0 12 10 A2.2 2.2 0 0 0 10.5 13.6").toPath() }

/** A curled arm turning, for short waits. */
@Composable
internal fun CircularProgressIndicator(modifier: Modifier = Modifier, color: Color = Color.Unspecified, strokeWidth: Dp = Dp.Unspecified) {
    if (!isConsole) {
        androidx.compose.material3.CircularProgressIndicator(
            modifier,
            color = if (color == Color.Unspecified) ProgressIndicatorDefaults.circularColor else color,
            strokeWidth = if (strokeWidth == Dp.Unspecified) ProgressIndicatorDefaults.CircularStrokeWidth else strokeWidth,
        )
        return
    }
    val paint = if (color == Color.Unspecified) LocalPalette.current.accent else color
    val clock = rememberClock()
    Canvas(modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }.defaultMinSize(28.dp, 28.dp)) {
        val unit = minOf(size.width, size.height) / 24f
        withTransform({
            rotate(clock.value / 0.9f * 360f % 360f)
            scale(unit, unit, Offset.Zero)
        }) { drawPath(Curl, paint, style = Stroke(3.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }
}

/** The four directions of a D-pad lighting up in turn, while searching. */
@Composable
internal fun PadLoader(modifier: Modifier = Modifier, size: Dp = 56.dp) {
    val accent = LocalPalette.current.accent
    val clock = rememberClock()
    Canvas(modifier.size(size).semantics { progressBarRangeInfo = ProgressBarRangeInfo.Indeterminate }) {
        val cell = this.size.width / 3.4f
        val gap = cell * 0.2f
        val spots = listOf(1 to 0, 2 to 1, 1 to 2, 0 to 1)
        spots.forEachIndexed { i, (x, y) ->
            val c = ((clock.value - i * 0.18f) / 0.72f).mod(1f)
            drawRoundRect(accent, Offset(x * (cell + gap), y * (cell + gap)), Size(cell, cell), CornerRadius(cell * 0.23f),
                alpha = keys(c, 0f to 0.25f, 0.2f to 1f, 0.6f to 0.25f, 1f to 0.25f))
        }
    }
}

/** Looking for something on the network or in a folder: the pad's keys light up in turn beside [text]. */
@Composable
internal fun SearchWait(text: String) {
    if (isConsole) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        PadLoader(size = 34.dp)
        Text(text, style = MaterialTheme.typography.bodyLarge)
    } else {
        Text(text, style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

/** The kraken over a line of text: waiting, reading or without a signal. */
@Composable
internal fun KrakenWait(text: String?, modifier: Modifier = Modifier, size: Dp = 160.dp, bar: Boolean = true, pose: (Float) -> KrakenPose = ::swimming) {
    val p = LocalPalette.current
    val clock = rememberClock()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Kraken(size, p.accent, p.night, scan = p.alert) { pose(clock.value) }
        if (text != null) {
            Spacer(Modifier.height(18.dp))
            Text(text, style = MaterialTheme.typography.titleMedium, color = p.muted)
        }
        if (bar) {
            Spacer(Modifier.height(18.dp))
            LinearProgressIndicator(Modifier.width(size * 1.6f))
        }
    }
}

/** An empty place with a light running over it, until what goes there arrives. */
@Composable
internal fun Modifier.shimmer(shape: Shape = ChipShape): Modifier {
    val p = LocalPalette.current
    val clock = rememberClock()
    return clip(shape).drawBehind {
        drawRect(p.surface)
        val x = (clock.value % 1.4f / 1.4f * 2.4f - 1.2f) * size.width
        drawRect(Brush.linearGradient(0.25f to Color.Transparent, 0.5f to p.raised, 0.75f to Color.Transparent,
            start = Offset(x, 0f), end = Offset(x + size.width, size.height * 0.2f)))
    }
}

/** Tabs with one highlight that slides to the picked one. */
@Composable
internal fun KrakenTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val density = LocalDensity.current
    val spots = remember(labels) { mutableStateMapOf<Int, Pair<Dp, Dp>>() }
    Box(modifier.height(44.dp)) {
        spots[selected]?.let { (x, w) ->
            val left by animateDpAsState(x, tween(200, easing = Springy), label = "tab")
            val width by animateDpAsState(w, tween(200), label = "tab-width")
            Box(Modifier.offset { IntOffset(left.roundToPx(), 0) }.width(width).fillMaxHeight().background(p.raised, ChipShape))
        }
        Row {
            labels.forEachIndexed { index, label ->
                val interaction = remember { MutableInteractionSource() }
                Box(
                    Modifier
                        .onGloballyPositioned { with(density) { spots[index] = it.positionInParent().x.toDp() to it.size.width.toDp() } }
                        .keepInView(index == selected)
                        .focusRing(ChipShape)
                        .fillMaxHeight()
                        .clickable(interaction, indication = null, role = Role.Tab) { onSelect(index) }
                        .padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, style = MaterialTheme.typography.titleMedium, color = if (index == selected) p.text else p.muted, maxLines = 1)
                }
            }
        }
    }
}

/** The top of a screen: the way back, its name with a line under it, and what can be done, all level. */
@Composable
internal fun ScreenHeader(
    title: String, modifier: Modifier = Modifier, subtitle: String? = null, onBack: (() -> Unit)? = null, focus: androidx.compose.ui.focus.FocusRequester? = null,
    /** Whether the line under the name is a warning. */
    alert: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val p = LocalPalette.current
    Row(modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onBack != null) IconButton(onClick = onBack, modifier = Modifier.padding(end = 6.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier).focusRing(KeyShape)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 26.sp, lineHeight = 30.sp), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = if (alert) p.alert else p.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

/** Lines that belong together, on one panel. */
@Composable
internal fun LineGroup(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(LocalPalette.current.surface, CardShape).padding(vertical = 6.dp), content = content)

/** One line of a [LineGroup]: what it is about, its name, what it does or how it stands, and what sits at its end. */
@Composable
internal fun GroupLine(
    title: String, help: String?, mark: @Composable () -> Unit, modifier: Modifier = Modifier, role: Role = Role.Button, onClick: () -> Unit,
    end: @Composable () -> Unit = { Chevron() },
) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    Row(
        modifier.fillMaxWidth().padding(horizontal = 6.dp).consoleRing(focused, 14.dp).background(if (pressed) p.raised else Color.Transparent, RoundedCornerShape(14.dp))
            .clickable(interaction, indication = null, role = role, onClick = onClick).defaultMinSize(minHeight = 64.dp).padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { mark() }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = p.text)
            if (help != null) Text(help, style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp, lineHeight = 17.sp), color = p.muted)
        }
        end()
    }
}

/** The icon of a [GroupLine], on a tile as big as a store's mark. */
@Composable
internal fun LineIcon(icon: androidx.compose.ui.graphics.vector.ImageVector) {
    val p = LocalPalette.current
    Box(Modifier.size(40.dp).background(p.raised, ChipShape), contentAlignment = Alignment.Center) { Icon(icon, contentDescription = null, tint = p.text, modifier = Modifier.size(22.dp)) }
}

@Composable
internal fun Chevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = LocalPalette.current.muted, modifier = Modifier.size(24.dp))

/** A screen with nothing on it yet: the kraken and why. */
@Composable
internal fun NothingHere(text: String, modifier: Modifier = Modifier, action: @Composable () -> Unit = {}) {
    val p = LocalPalette.current
    Column(modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
        // The kraken floats, so an empty place does not look stuck.
        val clock = rememberClock(waiting = false)
        Kraken(120.dp, p.accent, p.night, Modifier.graphicsLayer { translationY = 6.dp.toPx() * kotlin.math.sin(clock.value * 2.5f); rotationZ = 3f * kotlin.math.sin(clock.value * 1.7f) })
        Text(text, Modifier.widthIn(max = 360.dp), style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        action()
    }
}

/** A short label on a coloured tag. */
@Composable
internal fun Tag(text: String, modifier: Modifier = Modifier, color: Color = LocalPalette.current.raised, textColor: Color = LocalPalette.current.text) {
    Text(text, style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp), color = textColor, maxLines = 1,
        modifier = modifier.background(color, TagShape).padding(horizontal = 10.dp, vertical = 5.dp))
}

/** A panel of the Console look. */
@Composable
internal fun KrakenPanel(modifier: Modifier = Modifier, spacing: Dp = 12.dp, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier.background(p.surface, CardShape).padding(if (isPortrait()) 18.dp else 22.dp),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** An on/off block that slides across, stretching a little on the way. */
@Composable
internal fun KrakenSwitch(checked: Boolean) {
    val p = LocalPalette.current
    val x by animateDpAsState(if (checked) 24.dp else 0.dp, tween(200, easing = Springy), label = "switch")
    val back by androidx.compose.animation.animateColorAsState(if (checked) p.accent else p.raised, tween(200), label = "switch-back")
    Box(Modifier.size(56.dp, 32.dp).background(back, RoundedCornerShape(9.dp)).padding(4.dp)) {
        Box(Modifier.offset(x = x).size(24.dp).background(if (checked) p.onAccent else p.muted, RoundedCornerShape(6.dp)))
    }
}

/** Where the ring was last and when, so it slides from there to the next element. */
private object RingTrail {
    var from: Rect? = null
    var leftAt = 0L
}

/** A ring just outside the focused element. It slides there from the one that had it before. */
@Composable
internal fun Modifier.consoleRing(focused: Boolean, radius: Dp = 12.dp): Modifier {
    if (!focused) return this
    val ink = LocalPalette.current.ink
    val near = with(LocalDensity.current) { 420.dp.toPx() }
    val start = remember { RingTrail.from.takeIf { SystemClock.uptimeMillis() - RingTrail.leftAt < 400 } }
    val away = remember { Animatable(1f) }
    val here = remember { arrayOf(Rect.Zero) }
    LaunchedEffect(Unit) { away.animateTo(0f, tween(160, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f))) }
    DisposableEffect(Unit) {
        onDispose {
            RingTrail.from = here[0]
            RingTrail.leftAt = SystemClock.uptimeMillis()
        }
    }
    return zIndex(1f).onGloballyPositioned { here[0] = Rect(it.positionInWindow(), it.size.toSize()) }.drawBehind {
        val own = here[0]
        // From a neighbour it slides; from far away, or another window, it closes in on its place.
        val old = start?.takeIf { own != Rect.Zero && (it.center - own.center).getDistance() < near }
        val t = away.value
        val out = 5.dp.toPx() + if (old == null) t * 5.dp.toPx() else 0f
        val x = if (old == null) 0f else (old.left - own.left) * t
        val y = if (old == null) 0f else (old.top - own.top) * t
        val w = size.width + if (old == null) 0f else (old.width - own.width) * t
        val h = size.height + if (old == null) 0f else (old.height - own.height) * t
        drawRoundRect(ink, Offset(x - out, y - out), Size(w + 2 * out, h + 2 * out), CornerRadius(radius.toPx() + out),
            alpha = if (old == null) 1f - t * 0.6f else 1f, style = Stroke(3.5.dp.toPx()))
    }
}

/** A short wait with nothing to measure: a curled arm turning beside [text]. */
@Composable
internal fun ShortWait(text: String, modifier: Modifier = Modifier) {
    if (isConsole) Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CircularProgressIndicator(Modifier.size(28.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    } else Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(text, style = MaterialTheme.typography.bodySmall)
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

/** Signing in or reading files: the kraken itself, swimming or running its eyes over them, beside [text]. */
@Composable
internal fun KrakenBusy(text: String, pose: (Float) -> KrakenPose = ::swimming) {
    if (!isConsole) return ShortWait(text)
    val p = LocalPalette.current
    val clock = rememberClock()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Kraken(84.dp, p.accent, p.surface, scan = p.alert) { pose(clock.value) }
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Brings a screen in when [screen] changes: it rises a little while it appears. */
@Composable
internal fun Modifier.screenIn(screen: Any?): Modifier {
    if (!isConsole) return this
    val shown = remember { Animatable(1f) }
    var last by remember { mutableStateOf(screen) }
    LaunchedEffect(screen) {
        if (last == screen) return@LaunchedEffect
        last = screen
        shown.snapTo(0f)
        shown.animateTo(1f, tween(240, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f)))
    }
    return graphicsLayer {
        alpha = shown.value
        translationY = (1 - shown.value) * 24.dp.toPx()
    }
}

/** Softens the edge of a scrolling list where more of it is hidden, so nothing looks cut off. */
internal fun Modifier.fadeEnds(state: androidx.compose.foundation.ScrollState, vertical: Boolean = false, size: Dp = 28.dp): Modifier =
    graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        val length = if (vertical) this.size.height else this.size.width
        val edge = size.toPx().coerceAtMost(length / 3)
        fun fade(from: Float, to: Float) {
            val colors = listOf(Color.Black, Color.Transparent)
            val at = androidx.compose.ui.geometry.Offset(if (vertical) 0f else minOf(from, to), if (vertical) minOf(from, to) else 0f)
            val area = if (vertical) androidx.compose.ui.geometry.Size(this.size.width, edge) else androidx.compose.ui.geometry.Size(edge, this.size.height)
            val brush = if (vertical) androidx.compose.ui.graphics.Brush.verticalGradient(colors, from, to) else androidx.compose.ui.graphics.Brush.horizontalGradient(colors, from, to)
            drawRect(brush, at, area, blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
        }
        if (state.value > 0) fade(edge, 0f)
        if (state.canScrollForward) fade(length - edge, length)
    }
