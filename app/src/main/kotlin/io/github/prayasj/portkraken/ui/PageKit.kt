package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.FlowRowScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.ui.theme.LocalPalette

// The parts of the account and controller screens: a bar with the screen's name, art under it, rows, fields and keys.

private val PanelShape = RoundedCornerShape(12.dp)

/** What rows and fields lie on, where the ground under them is already the usual panel colour (a sheet). */
internal val LocalPanelColor = compositionLocalOf<Color?> { null }

@Composable
private fun panelColor(): Color = LocalPanelColor.current ?: LocalPalette.current.surface

/** A phone held across: little height, so the art and the spacing shrink. */
@Composable
internal fun isShort(): Boolean = !isPortrait() && LocalConfiguration.current.screenHeightDp < 520

/** A screen of its own over the one it was opened from. */
@Composable
internal fun PageDialog(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = LocalPalette.current.night, contentColor = LocalPalette.current.text, content = content)
    }
}

/** The tabs' bar, where a screen opened straight from a tab keeps it beside itself. */
internal data class PageNav(val current: PhoneTab, val badge: Int, val pick: (PhoneTab) -> Unit)

internal val LocalPageNav = compositionLocalOf<PageNav?> { null }

/** The bar with the way back and the screen's name, and under it the page, which scrolls. */
@Composable
internal fun PageScreen(
    title: String, onBack: () -> Unit, focus: FocusRequester? = null,
    /** While something downloads, how far it is; pressing it closes this screen ([onClose]) and goes to it. */
    downloads: Boolean = true, onClose: () -> Unit = onBack,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = LocalPalette.current
    val side = if (isPortrait() || isWide()) 10.dp else 22.dp
    // A screen that keeps Downloads out of reach (a layout being changed) keeps the tabs out too.
    val nav = LocalPageNav.current?.takeIf { downloads }
    val bar: (@Composable () -> Unit)? = nav?.let { n ->
        { PhoneBar(n.current, n.badge, !hasBottomBar()) { onClose(); n.pick(it) } }
    }
    Beside(bar) { taken -> Column(taken.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(
            Modifier.padding(start = side, end = side, top = 8.dp, bottom = 6.dp).fillMaxWidth().background(p.rail, CircleShape).border(1.dp, p.line, CircleShape)
                .heightIn(min = 56.dp).padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier.size(48.dp).then(if (focus != null) Modifier.focusRequester(focus) else Modifier).pressable(24.dp, onClick = onBack),
                contentAlignment = Alignment.Center,
            ) { Icon(HugeIcons.ArrowBack, contentDescription = stringResource(R.string.back), tint = p.text, modifier = Modifier.size(22.dp)) }
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 22.sp), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (downloads) {
                val open = LocalOpenDownloads.current
                CompositionLocalProvider(LocalOpenDownloads provides { onClose(); open() }) { DownloadKey() }
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp + LocalBarRoom.current), content = content)
    } }
}

/** [content] with [bar] at its side, or floating over its foot when held upright; [content] gets what keeps it off the bar's insets. */
@Composable
private fun Beside(bar: (@Composable () -> Unit)?, content: @Composable (Modifier) -> Unit) {
    // No tabs here, so no room to leave for any the screen underneath has.
    if (bar == null) return FloatingBar(null) { content(Modifier) }
    if (!hasBottomBar()) Row(Modifier.fillMaxSize()) {
        bar()
        val taken = Modifier.consumeWindowInsets(WindowInsets.safeDrawing.only(WindowInsetsSides.Start))
        Box(Modifier.weight(1f).fillMaxHeight()) { content(taken) }
    } else FloatingBar(bar) { content(Modifier) }
}

/** What is under the art: in the middle, not wider than reads well. */
@Composable
internal fun ColumnScope.PageBody(content: @Composable ColumnScope.() -> Unit) {
    val side = if (hasBottomBar()) 14.dp else 22.dp
    Column(
        Modifier.align(Alignment.CenterHorizontally).widthIn(max = 760.dp + side * 2).fillMaxWidth().padding(horizontal = side),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content,
    )
}

/** Covers for the art of one screen: those of [owned] ports when there are enough, else a stretch of the catalog. */
@Composable
internal fun bannerCovers(seed: String, owned: Set<String> = emptySet()): List<Port> {
    val ports = LocalBannerPorts.current
    return remember(ports, seed, owned) {
        val all = ports.filter { it.art?.covers.orEmpty().isNotEmpty() }
        val mine = all.filter { it.id in owned }
        when {
            mine.size >= 7 -> mine.take(7)
            all.isEmpty() -> all
            else -> List(minOf(7, all.size)) { all[((seed.hashCode() and 0x7fffffff) + it) % all.size] }
        }
    }
}

/** A tilted row of covers, and on it the screen's mark and name. */
@Composable
internal fun PageBanner(title: String, icon: ImageVector, covers: List<Port> = bannerCovers(title)) {
    val p = LocalPalette.current
    val short = isShort()
    val height = if (short) 84.dp else if (LocalConfiguration.current.screenWidthDp >= 700) 200.dp else 150.dp
    Box(Modifier.padding(bottom = 8.dp).fillMaxWidth().height(height).clipToBounds()) {
        Row(
            Modifier.fillMaxWidth().requiredHeight(height + 40.dp).graphicsLayer { rotationZ = -4f; scaleX = 1.05f },
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            covers.forEach {
                // Each cover fills its strip and is cut at the sides or at top and bottom.
                BoxWithConstraints(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).graphicsLayer { alpha = 0.75f }, contentAlignment = Alignment.Center) {
                    val wide = max(maxWidth, maxHeight * (2f / 3f))
                    PortCover(it, Modifier.requiredSize(wide, wide * 1.5f))
                }
            }
        }
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(p.night.copy(alpha = 0.27f), p.night))))
        Row(
            Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            IconTile(icon, 38.dp)
            Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontSize = if (short) 18.sp else 21.sp, lineHeight = 25.sp), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A white mark on a purple tile. */
@Composable
internal fun IconTile(icon: ImageVector, size: Dp, mark: Dp = size * 0.58f) {
    val p = LocalPalette.current
    Box(Modifier.size(size).background(p.secondary, RoundedCornerShape(size * 0.31f)), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = null, tint = p.onSecondary, modifier = Modifier.size(mark))
    }
}

/** What can be pressed: it shrinks a little under the finger and wears the ring under the gamepad. */
@Composable
internal fun Modifier.pressable(radius: Dp, role: Role = Role.Button, enabled: Boolean = true, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    return graphicsLayer { val s = if (pressed) 0.98f else 1f; scaleX = s; scaleY = s }
        .consoleRing(focused, radius).clickable(interaction, indication = null, enabled = enabled, role = role, onClick = onClick)
}

@Composable
internal fun PageHeading(text: String) {
    Text(text, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 24.sp), color = LocalPalette.current.text)
}

/** Rows on one panel, a line between each two. */
@Composable
internal fun PageList(rows: List<@Composable () -> Unit>) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().background(panelColor(), PanelShape)) {
        rows.forEachIndexed { i, row ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.raised))
            row()
        }
    }
}

/** One row: its mark, its name, a line under it and what sits at its end. Without [onClick] it only tells. */
@Composable
internal fun PageRow(
    icon: ImageVector?, title: String, help: String? = null, modifier: Modifier = Modifier, role: Role = Role.Button, onClick: (() -> Unit)? = null,
    mark: (@Composable () -> Unit)? = null, alert: Boolean = false, enabled: Boolean = true,
    /** For a name that stands out from its neighbours'. */
    titleColor: Color = Color.Unspecified,
    end: @Composable () -> Unit = { if (onClick != null) Icon(HugeIcons.Forward, contentDescription = null, tint = LocalPalette.current.text, modifier = Modifier.size(16.dp)) },
) {
    val p = LocalPalette.current
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.pressable(12.dp, role, enabled, onClick) else Modifier)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }.heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (mark != null) mark() else if (icon != null) Icon(icon, contentDescription = null, tint = p.accentText, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = titleColor.takeOrElse { p.text })
            if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = if (alert) p.alert else p.muted)
        }
        end()
    }
}

/** One row on a panel of its own. */
@Composable
internal fun PageOne(row: @Composable () -> Unit) = PageList(listOf(row))

/** What isn't a row (a wait, a bar, a few lines) on a panel of its own. */
@Composable
internal fun PagePanel(content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    CompositionLocalProvider(LocalContentColor provides p.text) {
        Column(
            Modifier.fillMaxWidth().background(panelColor(), PanelShape).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content,
        )
    }
}

/** A panel to type in: its boxes a shade lighter than it, so they show. */
@Composable
internal fun PageForm(content: @Composable ColumnScope.() -> Unit) {
    val ground = lerp(panelColor(), LocalPalette.current.raised, 0.7f)
    PagePanel { CompositionLocalProvider(LocalPanelColor provides ground) { content() } }
}

/** Waiting for a store to answer: the kraken on a panel over what it waits for. */
@Composable
internal fun SignInWait(text: String) {
    PagePanel {
        Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), contentAlignment = Alignment.Center) { KrakenWait(text, size = 120.dp) }
    }
}

/** An on/off row with a switch at its end. */
@Composable
internal fun PageSwitchRow(icon: ImageVector, title: String, help: String?, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val state = stringResource(if (on) R.string.settings_on else R.string.settings_off)
    PageRow(
        icon, title, help,
        Modifier.semantics(mergeDescendants = true) { toggleableState = ToggleableState(on); stateDescription = state }, Role.Switch, { set(!on) }, enabled = enabled,
        end = {
            Box(Modifier.size(42.dp, 24.dp).background(if (on) p.accent else p.raised, CircleShape).padding(4.dp)) {
                Box(Modifier.offset(x = if (on) 18.dp else 0.dp).size(16.dp).background(Color.White, CircleShape))
            }
        },
    )
}

/** A setting with a few values: the row shows the one in use, and pressing it offers them all. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PagePickRow(
    icon: ImageVector, title: String, options: List<String>, picked: Int, hint: String? = null, about: String? = null,
    /** Shown at the row's end in place of the picked value's name. */
    value: String? = null, pick: (Int) -> Unit,
) {
    val p = LocalPalette.current
    var choosing by rememberSaveable { mutableStateOf(false) }
    PageRow(icon, title, hint, onClick = { choosing = true }, end = {
        Text(value ?: options.getOrElse(picked) { "" }, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = p.accentText)
    })
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (about != null) Text(about, style = MaterialTheme.typography.bodySmall, color = p.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEachIndexed { i, name -> PickChip(name, i == picked, reveal = false) { pick(i); choosing = false } }
                }
            }
        },
        confirmButton = { TextButton(onClick = { choosing = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
internal fun PageNote(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(vertical = 2.dp), style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.muted)
}

@Composable
internal fun PageWarn(text: String) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().background(lerp(p.surface, p.alert, 0.16f), PanelShape).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(HugeIcons.Warning, contentDescription = null, tint = p.alert, modifier = Modifier.size(20.dp))
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = p.text)
    }
}

/** A box to type in, its label inside it. */
@Composable
internal fun PageField(
    value: String, onValueChange: (String) -> Unit, label: String, placeholder: String = "", enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None, keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default, minLines: Int = 1,
) {
    val p = LocalPalette.current
    var focused by remember { mutableStateOf(false) }
    val style = MaterialTheme.typography.bodyMedium.copy(color = p.text)
    val ground = panelColor()
    BasicTextField(
        value, onValueChange,
        Modifier.fillMaxWidth().freesSecondScreen().onFocusChanged { focused = it.isFocused },
        enabled = enabled, singleLine = minLines == 1, minLines = minLines, textStyle = style, cursorBrush = SolidColor(p.accentText),
        visualTransformation = visualTransformation, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions,
        decorationBox = { inner ->
            Column(
                Modifier.background(ground, PanelShape).border(1.5.dp, if (focused) p.accentText else Color.Transparent, PanelShape)
                    .graphicsLayer { alpha = if (enabled) 1f else 0.5f }.padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = p.muted)
                Box(Modifier.fillMaxWidth().heightIn(min = 30.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = style, color = p.muted.copy(alpha = 0.7f))
                    inner()
                }
            }
        },
    )
}

/** Keys side by side, sharing the width; give each `Modifier.weight(1f)`. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PageButtons(content: @Composable FlowRowScope.() -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content,
    )
}

@Composable
internal fun PageButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier, primary: Boolean = false, enabled: Boolean = true, icon: ImageVector? = null,
) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(10.dp)
    val ink = if (primary) p.onAccent else p.text
    Row(
        modifier.widthIn(min = 140.dp).pressable(10.dp, enabled = enabled, onClick = onClick).graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .background(if (primary) p.sweep() else SolidColor(p.raised), shape)
            .heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold), color = ink, textAlign = TextAlign.Center)
    }
}
