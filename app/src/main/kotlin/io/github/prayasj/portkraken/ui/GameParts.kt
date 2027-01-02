package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import io.github.prayasj.portkraken.ui.theme.StylePalette
import kotlinx.coroutines.launch

/* The parts of a game's page, shared by a port's and a PC game's, and of its option screens. */

/** Goes to one of the app's three tabs, for a screen that draws the bar itself. */
internal val LocalPickTab = staticCompositionLocalOf<(PhoneTab) -> Unit> { {} }

/** Closes the game's page, for an option screen whose bar leads elsewhere. */
internal val LocalLeaveGame = staticCompositionLocalOf<() -> Unit> { {} }

/** The sweep of the accent on the main key. */
internal fun StylePalette.sweep(): Brush = Brush.linearGradient(listOf(lerp(accent, Color.Black, 0.12f), lerp(accent, accentText, 0.7f)))

/** What lists, chips and pop-ups of a game sit on. */
internal val StylePalette.panel: Color get() = if (light) surface else rail

internal val GameShape = RoundedCornerShape(12.dp)

/** The margin at both sides of a game's page. */
@Composable
internal fun gameSide(): Dp = if (LocalConfiguration.current.screenWidthDp >= 700) 22.dp else 14.dp

/**
 * One screen of a game: its bar at the top and the page under it. In a window over the app, which
 * hides the app's own bar, that bar is drawn here too. [top] goes back to the start when the
 * gamepad reaches the bar.
 */
@Composable
internal fun GameFrame(title: String, onBack: () -> Unit, onLeave: () -> Unit = onBack, top: ScrollState? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    val pick = LocalPickTab.current
    // Screens opened from here (the accounts) keep the tabs' bar, and leaving by it closes the game.
    val installs = rememberInstallManager()
    val revision by installs.revision.collectAsStateWithLifecycle()
    val ports = LocalBannerPorts.current
    val updates = remember(ports, revision) { installs.pendingUpdates(ports).size }
    val nav = if (isConsole) PageNav(PhoneTab.GAMES, updates) { onLeave(); pick(it) } else null
    // A window over the app starts with black text: say what colour it is here.
    val body: @Composable () -> Unit = {
        CompositionLocalProvider(LocalContentColor provides p.text, LocalPageNav provides nav) {
            Column(Modifier.fillMaxSize().background(p.night)) {
                GameHeader(title, onBack, top) {
                    onLeave()
                    pick(PhoneTab.DOWNLOADS)
                }
                content()
            }
        }
    }
    if (LocalView.current.parent !is DialogWindowProvider) body()
    else PhoneFrame(isConsole, PhoneTab.GAMES, LocalBannerPorts.current, { onLeave(); pick(it) }, screen = Unit) { body() }
}

/** The way back, the screen's name and how far the download is, in a floating bar. */
@Composable
private fun GameHeader(title: String, onBack: () -> Unit, top: ScrollState?, onDownloads: () -> Unit) {
    val p = LocalPalette.current
    val side = if (isPortrait()) 12.dp else 26.dp
    val scope = rememberCoroutineScope()
    Row(
        Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(start = side, end = side, top = 8.dp, bottom = 6.dp)
            .onFocusChanged { if (it.hasFocus && top != null) scope.launch { top.animateScrollTo(0) } }
            .background(p.rail, CircleShape).border(1.dp, p.raisedEdge, CircleShape).heightIn(min = 56.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.focusRing(CircleShape).size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center,
        ) { Icon(MingIcons.ArrowBack, contentDescription = stringResource(R.string.back), tint = p.text, modifier = Modifier.size(22.dp)) }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val progress = rememberDownloading()?.progress
        if (progress != null) {
            val label = stringResource(R.string.phase_downloading)
            Row(
                Modifier.padding(end = 4.dp).focusRing(CircleShape).clip(CircleShape).background(p.night).clickable(role = Role.Button, onClickLabel = label, onClick = onDownloads)
                    .padding(start = 8.dp, end = 12.dp).heightIn(min = 36.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                androidx.compose.foundation.Canvas(Modifier.size(22.dp)) {
                    val w = 4.dp.toPx()
                    val box = Size(size.width - w, size.height - w)
                    drawArc(p.raised, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                    drawArc(p.accentText, -90f, 360f * progress, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                }
                Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = p.text)
            }
        }
    }
}

/** The art across the top of a game's page, fading into it, with the name at its foot. */
@Composable
internal fun GameHero(title: String, sub: String?, art: @Composable (Modifier) -> Unit) {
    val p = LocalPalette.current
    val low = isShort()
    val height = if (low) 140.dp else if (LocalConfiguration.current.screenWidthDp >= 700) 300.dp else 210.dp
    Box(Modifier.fillMaxWidth().height(height).clipToBounds()) {
        art(Modifier.matchParentSize())
        Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.35f to p.night.copy(alpha = 0f), 1f to p.night)))
        Column(
            Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                .padding(horizontal = gameSide(), vertical = 8.dp),
        ) {
            Text(
                title, style = MaterialTheme.typography.headlineSmall.copy(fontSize = if (low) 20.sp else 26.sp, lineHeight = if (low) 24.sp else 30.sp),
                color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** One of the versions a game can be played as. */
internal class VersionOption(val icon: ImageVector?, val name: String)

/** The switch under the art between the versions of a game. */
@Composable
internal fun VersionSwitch(options: List<VersionOption>, selected: Int, onSelect: (Int) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.padding(top = 8.dp).fillMaxWidth().background(p.panel, CircleShape).border(1.dp, p.raised, CircleShape).padding(4.dp).selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEachIndexed { i, option ->
            val on = i == selected
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val tint = if (on) p.onAccent else p.muted
            Row(
                Modifier.weight(1f).consoleRing(focused, 21.dp).clip(CircleShape).background(if (on) p.accent else Color.Transparent)
                    .selectable(on, interaction, null, role = Role.Tab) { onSelect(i) }.heightIn(min = 42.dp).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally),
            ) {
                option.icon?.let { Icon(it, contentDescription = null, tint = tint, modifier = Modifier.size(16.dp)) }
                Text(option.name, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** A square key beside the main one: favourite, share. */
@Composable
internal fun SideKey(onClick: () -> Unit, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        Modifier.focusRing(ChipShape).size(50.dp).background(if (pressed) p.raised else p.surface, ChipShape)
            .clickable(interaction, null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** An icon and a word on the main key. */
@Composable
internal fun KeyLabel(icon: ImageVector, text: String) {
    Icon(icon, contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(20.dp))
    Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** A short fact about a game on its own chip. */
internal class Fact(val icon: ImageVector?, val text: String, val onClick: (() -> Unit)? = null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FactChips(facts: List<Fact>) {
    if (facts.isEmpty()) return
    val p = LocalPalette.current
    FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        facts.forEach { fact ->
            val pressable = fact.onClick?.let { Modifier.focusRing(ChipShape).clip(ChipShape).clickable(role = Role.Button, onClick = it) } ?: Modifier
            Row(
                pressable.background(p.panel, ChipShape).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                fact.icon?.let { Icon(it, contentDescription = null, tint = p.muted, modifier = Modifier.size(14.dp)) }
                Text(fact.text, style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold), color = p.text, maxLines = 1)
            }
        }
    }
}

/** The Play, Game and More tabs: a line under all three, a thicker one under the picked one. */
@Composable
internal fun PageTabs(selected: PageTab, onSelect: (PageTab) -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.padding(top = 10.dp, bottom = 8.dp).fillMaxWidth()) {
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(p.raised))
        Row(Modifier.fillMaxWidth().selectableGroup()) {
            PageTab.entries.forEach { tab ->
                val on = tab == selected
                val interaction = remember { MutableInteractionSource() }
                val focused by interaction.collectIsFocusedAsState()
                Box(
                    Modifier.weight(1f).consoleRing(focused, 10.dp).selectable(on, interaction, null, role = Role.Tab) { onSelect(tab) }.height(42.dp)
                        .drawBehind { if (on) drawRect(p.accentText, Offset(0f, size.height - 3.dp.toPx()), Size(size.width, 3.dp.toPx())) },
                    contentAlignment = Alignment.Center,
                ) { Text(stringResource(tab.label), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = if (on) p.text else p.muted) }
            }
        }
    }
}

/** One line of a tab's list: what it is, how it stands, and what pressing it does. */
internal class ListLine(val icon: ImageVector, val title: String, val sub: String? = null, val onClick: () -> Unit)

/** A tab's lines on one panel, a hairline between them; [tail] adds lines of its own. */
@Composable
internal fun GameRows(rows: List<ListLine>, tail: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(LocalPalette.current.panel, GameShape)) {
        rows.forEachIndexed { i, row ->
            if (i > 0) RowDivider()
            PageRow(row.icon, row.title, row.sub, onClick = row.onClick)
        }
        tail()
    }
}

@Composable
internal fun RowDivider() = Box(Modifier.fillMaxWidth().height(1.dp).background(LocalPalette.current.raised))

/** What the player must know before installing, on a tinted box. */
@Composable
internal fun WarnBox(text: String) {
    val p = LocalPalette.current
    Row(
        Modifier.padding(top = 10.dp).fillMaxWidth().background(lerp(p.night, lerp(p.accent, p.accentText, 0.5f), 0.21f), GameShape).padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(MingIcons.Warning, contentDescription = null, tint = p.alert, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = p.text)
    }
}
