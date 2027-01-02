package io.github.prayasj.portkraken.ui


import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.install.InstallPhase
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.prayasj.portkraken.core.catalog.Fork
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.catalog.PortSort
import io.github.prayasj.portkraken.core.device.AbiChoice
import io.github.prayasj.portkraken.core.library.PcSort
import io.github.prayasj.portkraken.install.InstallManager
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.sources.WindowsGames
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll

import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.install.PortStatus
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/*
 * Console: PortKraken's own look. Platforms on a rail at the left, a featured game over a grid of
 * covers, pages with tabs, and on a phone the same with a bar at the bottom.
 */

/** The kraken on its purple tile, beside a tab's name on a phone held upright. */
@Composable
internal fun KrakenTile() {
    val p = LocalPalette.current
    Box(Modifier.size(30.dp).background(p.accent, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) {
        Kraken(24.dp, p.onAccent, p.accent)
    }
}

/** The kraken beside the name. */
@Composable
internal fun KrakenBrand(modifier: Modifier = Modifier, logo: Dp = 48.dp, behind: Color = LocalPalette.current.night) {
    val p = LocalPalette.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Kraken(logo, p.text, behind)
        Spacer(Modifier.width(logo / 5))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge.copy(fontSize = (logo.value * 0.5f).sp), color = p.text, maxLines = 1)
    }
}

/** Where the cover that was opened sat on the screen, so it can fly into its place on the game's page. */
internal object CoverFlight {
    var from: Rect? = null
    var portId: String? = null
}

/** Whether the covers already made their entrance; only the first library after opening the app does. */
private object Entrance {
    var done = false
}

@Composable
internal fun KrakenLibrary(ui: LibraryUi) {
    val p = LocalPalette.current
    val portrait = isPortrait()
    val under = hasBottomBar()
    val wide = isWide()
    // What a press does is read when it happens, so a new selection redraws two covers and not all.
    val latest = rememberUpdatedState(ui)
    val gridState = rememberLazyGridState()
    val context = LocalContext.current
    // Covers in a grid, or one game to a row; the choice is kept.
    val look = remember(context) { context.getSharedPreferences("library_look", android.content.Context.MODE_PRIVATE) }
    var rows by remember { mutableStateOf(look.getBoolean("rows", false)) }
    val openPcScreen = LocalOpenPc.current
    // A PC game's page opens in a window over the library, which so keeps its place and the gamepad's.
    var openPc by rememberSaveable { mutableStateOf<String?>(null) }
    ui.pc.firstOrNull { it.key == openPc }?.let { game ->
        Dialog(onDismissRequest = { openPc = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            PcGamePage(game, ui.pcInfos[game.key], onTag = { openPc = null; openPcScreen() }) { openPc = null }
        }
    }
    // Ports and PC games in one list: by name when the ports are, after them otherwise.
    val entries: List<Any> = remember(ui.items, ui.pc, ui.sort, ui.pcSort, ui.pcInfos) {
        if (ui.pcSort == PcSort.SMALLEST || ui.pcSort == PcSort.BIGGEST) {
            // Sizes are known of both, so they take one order; what has none goes last.
            fun size(entry: Any) = if (entry is PortItem) entry.port.bytes else ui.pcInfos[(entry as PcGame).key]?.bytes ?: 0
            val (known, unknown) = (ui.items + ui.pc).partition { size(it) > 0 }
            (if (ui.pcSort == PcSort.SMALLEST) known.sortedBy(::size) else known.sortedByDescending(::size)) + unknown
        } else if (ui.pcSort != PcSort.NAME) {
            // Only PC games have reviews and a year.
            ui.pc + ui.items
        } else if (ui.sort != PortSort.DEFAULT && ui.sort != PortSort.GAME) ui.items + ui.pc else buildList {
            var next = 0
            ui.items.forEach { item ->
                val name = if (ui.sort == PortSort.GAME) item.port.title else item.port.name
                while (next < ui.pc.size && ui.pc[next].title.compareTo(name, ignoreCase = true) < 0) add(ui.pc[next++])
                add(item)
            }
            addAll(ui.pc.subList(next, ui.pc.size))
        }
    }
    val connected = connectedSources()
    BoxWithConstraints(Modifier.fillMaxSize().background(p.night)) {
        val short = maxHeight < 600.dp
        val width = maxWidth
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(if (under) WindowInsetsSides.Horizontal + WindowInsetsSides.Top else WindowInsetsSides.Vertical + WindowInsetsSides.End))) {
                val side = tabSide()
                val edge = barSide()
                // The title in its own bar, with what is downloading at its end.
                Row(
                    Modifier.padding(start = edge, end = edge, top = 8.dp).fillMaxWidth().background(p.rail, CircleShape).border(1.dp, p.line, CircleShape)
                        .heightIn(min = 56.dp).padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (under) KrakenTile()
                    Text(stringResource(R.string.library_tab), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 22.sp), color = p.text, maxLines = 1)
                    LibraryKeys(ui)
                }
                FiltersBar(ui, Modifier.fillMaxWidth().padding(horizontal = side, vertical = 10.dp))
                if (entries.isEmpty()) {
                    ui.emptyState(Modifier.weight(1f).fillMaxWidth())
                } else {
                    val state = gridState
                    val shelves = listOf(CONTINUE to ui.goOn).filter { it.second.isNotEmpty() }
                    // Until a store is connected, a line in the place of "Games you own" says what that gives.
                    val invite = ui.inviteAccounts && connectedSources().isEmpty() && !accountExpired()
                    // Over the grid, what is in it and its order; while searching, the keys above already say so.
                    val headed = !ui.searching
                    val updating = ui.updates > 0 || ui.updatingAll
                    val over = (if (updating) 1 else 0) + shelves.size + (if (invite) 1 else 0) + 1 + if (headed) 1 else 0
                    // The gamepad comes back to the row it left: a shelf, or the grid under them.
                    var onShelf by rememberSaveable { mutableStateOf<String?>(CONTINUE) }
                    val shelf = shelves.firstOrNull { it.first == onShelf } ?: shelves.firstOrNull().takeIf { onShelf != null }
                    val least = if (wide && !short) 136.dp else 112.dp
                    val gap = if (wide) 12.dp else 10.dp
                    val columns = ((width - side * 2 + gap) / (least + gap)).toInt().coerceIn(3, 9)
                    // On the first row the featured game stays in sight over it.
                    FocusSelectedOnChange(ui, portrait) { state.scrollToItem(if (shelf != null || it < columns && shelves.isEmpty()) 0 else (ui.items.getOrNull(it)?.let { item -> entries.indexOf(item as Any) } ?: 0).coerceAtLeast(0) + over) }
                    val entering = remember { !Entrance.done }
                    LaunchedEffect(Unit) { Entrance.done = true }
                    LazyVerticalGrid(
                        GridCells.Fixed(columns),
                        state = state,
                        contentPadding = PaddingValues(start = side, end = side, top = 6.dp, bottom = 26.dp),
                        horizontalArrangement = Arrangement.spacedBy(gap),
                        // Cards sit close under one another; covers add their own room below. Rows touch, so
                        // what stands over them brings its own room.
                        verticalArrangement = Arrangement.spacedBy(if (rows) 0.dp else 8.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        // Lists, adding a game, free games and suggesting a port.
                        val apart = Modifier.padding(bottom = if (rows) 8.dp else 0.dp)
                        item(key = "pc", span = { GridItemSpan(maxLineSpan) }) { Column(apart) { ShortcutCards(ui.onSuggest) } }
                        if (updating) item(key = "updates", span = { GridItemSpan(maxLineSpan) }) { Box(apart) { UpdateCard(ui) } }
                        shelves.forEach { (id, ports) ->
                            item(key = "shelf-$id", span = { GridItemSpan(maxLineSpan) }) { Box(apart) { ContinueCard(ui, ports.first(), focused = shelf?.first == id) { onShelf = id } } }
                        }
                        if (invite) item(key = "accounts", span = { GridItemSpan(maxLineSpan) }) { Box(apart) { AccountsInvite(ui.onHideAccounts) } }
                        if (headed) item(key = "ports", span = { GridItemSpan(maxLineSpan) }) {
                            Row(apart.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(ui.platform?.let { platformName(it) } ?: stringResource(if (ui.filter == Filter.ALL) R.string.shelf_games else ui.filter.label),
                                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp, lineHeight = 20.sp), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${entries.size}", Modifier.padding(end = 10.dp), style = MaterialTheme.typography.bodySmall, color = p.muted)
                                ViewSwitch(rows) { rows = it; look.edit().putBoolean("rows", it).apply() }
                            }
                        }
                        itemsIndexed(
                            entries,
                            key = { _, it -> if (it is PortItem) it.port.id else (it as PcGame).key },
                            span = { _, _ -> GridItemSpan(if (rows) maxLineSpan else 1) },
                        ) { index, entry ->
                            val here = Modifier.onFocusChanged { if (it.hasFocus) onShelf = null }.padding(bottom = if (rows) 0.dp else 6.dp)
                            val stores = if (entry is PortItem) ownedIn(entry.port.id, ui.owners, connected) else emptyList()
                            when {
                                entry is PortItem && rows -> GameRow(
                                    entry.port.title, true, stores, ui.statuses[entry.port.id].let { it != null && it != PortStatus.NotInstalled },
                                    { portProgress(entry.port.id) },
                                    { PortCover(entry.port, Modifier.fillMaxSize()) }, if (shelf == null && entry == ui.selected) here.focusRequester(ui.focusTarget) else here,
                                ) { ui.onOpen(entry) }
                                entry is PortItem -> KrakenCover(latest, entry, coverMark(ui, entry), ui.isFavorite(entry), stores, shelf == null && entry == ui.selected, here.riseIn(index, entering && index < 16))
                                entry is PcGame && rows -> GameRow(
                                    entry.title, false, listOf(entry.source), entry.key in ui.pcWhole, { pcProgress(entry.key) },
                                    { PcCover(entry, ui.pcInfos[entry.key], Modifier.fillMaxSize()) }, here,
                                ) { openPc = entry.key }
                                entry is PcGame -> GameTile(entry, ui.pcInfos[entry.key], ui.pcSort, entry.key in ui.pcWhole, here) { openPc = entry.key }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Covers or rows: both keys show, the one in use filled. */
@Composable
private fun ViewSwitch(rows: Boolean, pick: (Boolean) -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.background(p.surface, CircleShape).padding(3.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        listOf(false to (MingIcons.Grid to R.string.library_grid), true to (MingIcons.Rows to R.string.library_rows)).forEach { (value, mark) ->
            val on = rows == value
            Box(
                Modifier.focusRing(CircleShape).size(38.dp, 32.dp).clip(CircleShape).background(if (on) p.accent else Color.Transparent)
                    .semantics { selected = on }.clickable(role = Role.Tab) { pick(value) },
                contentAlignment = Alignment.Center,
            ) { Icon(mark.first, contentDescription = stringResource(mark.second), tint = if (on) p.onAccent else p.muted, modifier = Modifier.size(18.dp)) }
        }
    }
}

/** The stores, of those connected, where the player owns the game of a port. */
private fun ownedIn(port: String, owners: Map<String, Set<String>>, connected: Set<FileSource>): List<FileSource> =
    listOf(FileSource.STEAM, FileSource.GOG, FileSource.EPIC).filter { it in connected && port in owners[it.id].orEmpty() }

/** The marks of the stores a game is owned in. */
@Composable
private fun StoreMarks(stores: List<FileSource>, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        stores.forEach { store -> sourceIcon(paneOf(store))?.let { Icon(it, contentDescription = storeName(store), tint = p.muted, modifier = Modifier.size(13.dp)) } }
    }
}

/** How far a port's download is; null when none runs, negative while its size is unknown. */
@Composable
private fun portProgress(port: String): Float? {
    val phases by rememberInstallManager().phases.collectAsStateWithLifecycle()
    val phase = phases[port] as? InstallPhase.Downloading ?: return null
    return phase.progress ?: -1f
}

/** The same for a PC game. */
@Composable
private fun pcProgress(key: String): Float? {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val files by app.gameDownloads.items.collectAsStateWithLifecycle()
    val status = files[WindowsGames.PREFIX + key]?.status as? GameDownloads.Status.Running ?: return null
    val total = status.total
    return if (total != null && total > 0) (status.bytes.toFloat() / total).coerceIn(0f, 1f) else -1f
}

/**
 * One game as a short row: its cover small, its name, what it is and where it is owned, and at
 * the end whether it is on the device, on its way or to be fetched.
 */
@Composable
private fun GameRow(
    name: String, native: Boolean, stores: List<FileSource>, installed: Boolean, progress: @Composable () -> Float?,
    cover: @Composable () -> Unit, modifier: Modifier, onClick: () -> Unit,
) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier.fillMaxWidth().consoleRing(focused, p.corner).clickable(interaction, null, role = Role.Button, onClick = onClick)
            .drawBehind {
                val line = 1.dp.toPx()
                drawRect(p.line, Offset(0f, size.height - line), Size(size.width, line))
                // The bar at the start of what is on the device.
                if (installed) {
                    val wide = 3.dp.toPx()
                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - wide else 0f
                    drawRoundRect(p.installed, Offset(x, 10.dp.toPx()), Size(wide, size.height - 20.dp.toPx()), CornerRadius(wide))
                }
            }
            .heightIn(min = 50.dp).padding(start = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        val small = RoundedCornerShape(5.dp)
        Box(Modifier.size(28.dp, 40.dp).clip(small)) { CompositionLocalProvider(LocalCoverShape provides small) { cover() } }
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp, lineHeight = 18.sp), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (native) Icon(MingIcons.Bolt, contentDescription = stringResource(R.string.badge_native), tint = p.accentText, modifier = Modifier.size(16.dp))
        StoreMarks(stores)
        val coming = progress()
        Box(Modifier.size(32.dp).background(if (installed && coming == null) p.installed else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
            if (coming != null) Canvas(Modifier.size(20.dp)) {
                val w = 3.dp.toPx()
                val at = Offset(w / 2, w / 2)
                val box = Size(size.width - w, size.height - w)
                drawArc(p.line, 0f, 360f, false, at, box, style = Stroke(w))
                drawArc(p.accentText, -90f, 360f * coming.coerceAtLeast(0.08f), false, at, box, style = Stroke(w))
            } else Icon(
                if (installed) MingIcons.Play else MingIcons.Download,
                contentDescription = if (installed) stringResource(R.string.status_installed) else null,
                tint = if (installed) p.onInstalled else p.muted, modifier = Modifier.size(16.dp),
            )
        }
    }
}

/** Search and settings, as square keys. */
@Composable
private fun LibraryKeys(ui: LibraryUi) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (ui.offline) Tag(stringResource(R.string.offline_badge), color = p.alert, textColor = p.onAlert)
        DownloadKey()
    }
}

/** A chip that is picked or not; the picked one in the colour of the text. */
@Composable
internal fun PickChip(label: String, picked: Boolean, reveal: Boolean = true, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        label,
        style = MaterialTheme.typography.titleSmall,
        color = if (picked) p.night else p.text,
        maxLines = 1,
        modifier = Modifier.keepInView(picked && reveal).focusRing().background(if (picked) p.ink else p.raised, ChipShape)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

/** The side rail: the name, a key per platform and, at the bottom, the accounts, PC games and downloads. */
@Composable
private fun PlatformRail(platforms: List<Pair<String, Int>>, platform: String?, total: Int, news: Int, latest: State<LibraryUi>, short: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val openDownloads = LocalOpenDownloads.current
    Column(
        modifier.fillMaxHeight().background(p.rail).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical))
            .padding(horizontal = 14.dp),
    ) {
        KrakenBrand(Modifier.padding(start = 4.dp, top = if (short) 10.dp else 16.dp, bottom = if (short) 6.dp else 14.dp), if (short) 36.dp else 44.dp, p.rail)
        val list = rememberScrollState()
        Column(Modifier.weight(1f).fadeEnds(list, vertical = true).verticalScroll(list).padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            RailKey(stringResource(R.string.list_all_platforms), total, platform == null) { latest.value.onPlatform(null) }
            platforms.forEach { (code, count) -> RailKey(platformName(code), count, platform == code) { latest.value.onPlatform(code) } }
        }
        // On a phone on its side there is no room for three lines: the platforms need it.
        if (short) Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            RailIcon(MingIcons.Account, stringResource(R.string.accounts_title), if (accountExpired()) 1 else 0, LocalOpenAccounts.current)
            RailIcon(MingIcons.Desktop, stringResource(R.string.pc_title), 0, LocalOpenPc.current)
            RailIcon(MingIcons.Download, stringResource(R.string.downloads_title), news, openDownloads)
        } else Column(Modifier.padding(vertical = 8.dp)) {
            RailLink(MingIcons.Account, stringResource(R.string.accounts_title), Modifier, if (accountExpired()) 1 else 0, LocalOpenAccounts.current)
            RailLink(MingIcons.Desktop, stringResource(R.string.pc_title), Modifier, 0, LocalOpenPc.current)
            RailLink(MingIcons.Download, stringResource(R.string.downloads_title), Modifier, news, openDownloads)
        }
    }
}

@Composable
internal fun RailKey(label: String, count: Int?, picked: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Key(
        onClick,
        modifier.fillMaxWidth().keepInView(picked).focusRing(),
        kind = if (picked) KeyKind.PRIMARY else KeyKind.SECONDARY,
        face = if (picked) null else Color.Transparent,
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        Text(label, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
        if (count != null) Text("$count", style = MaterialTheme.typography.bodyMedium, color = if (picked) p.onAccent else p.muted)
    }
}

@Composable
private fun RailIcon(icon: ImageVector, label: String, count: Int, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box {
        IconButton(onClick = onClick, modifier = Modifier.focusRing(KeyShape)) { Icon(icon, contentDescription = label) }
        if (count > 0) Text("$count", style = MaterialTheme.typography.labelSmall, color = p.onAlert, modifier = Modifier.align(Alignment.TopEnd).background(p.alert, TagShape).padding(horizontal = 5.dp))
    }
}

@Composable
private fun RailLink(icon: ImageVector, label: String, modifier: Modifier, count: Int, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier.fillMaxWidth().focusRing().clip(KeyShape).clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = p.text, modifier = Modifier.size(22.dp))
        Text(label, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count > 0) Tag("$count", color = p.alert, textColor = p.onAlert)
    }
}

/** Opens the downloads and updates screen, from the rail. */
internal val LocalOpenDownloads = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

/** The selected game, big: its name, what it is, a key to install or open it, and its art. */
@Composable
private fun FeaturedGame(ui: LibraryUi, item: PortItem, portrait: Boolean) {
    val p = LocalPalette.current
    val manager = rememberInstallManager()
    val context = LocalContext.current
    val port = item.port
    val status = ui.statuses[port.id]
    val fork = manager.installedFork(port) ?: port.recommendedFork
    val keys: @Composable () -> Unit = {
        when {
            fork != null && status != null && status.installed && status !is PortStatus.UpdateAvailable ->
                Button(onClick = { manager.play(port, fork) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_open)) }
            fork?.release != null && item.compatible && status is PortStatus.UpdateAvailable ->
                Button(onClick = { manager.install(port, fork); ui.onOpen(item) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.section_update)) }
            fork?.release != null && item.compatible && status == PortStatus.NotInstalled ->
                Button(onClick = { manager.install(port, fork); ui.onOpen(item) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_install)) }
        }
        if (!portrait) OutlinedButton(onClick = { ui.onOpen(item) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_details)) }
    }
    val shape = RoundedCornerShape(p.corner)
    val art: @Composable (Modifier) -> Unit = { m ->
        androidx.compose.animation.Crossfade(port, m, tween(250), label = "featured") { PortHero(it, Modifier.fillMaxSize(), Alignment.Center) }
    }
    if (portrait) {
        Column(Modifier.fillMaxWidth().clip(shape).background(p.surface).clickable { ui.onOpen(item) }) {
            art(Modifier.fillMaxWidth().height(170.dp))
            Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(port.title, style = MaterialTheme.typography.titleLarge, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(portFacts(item), style = MaterialTheme.typography.bodyMedium, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                keys()
            }
        }
        return
    }
    Row(Modifier.fillMaxWidth().height(300.dp).clip(shape).background(p.surface)) {
        Column(Modifier.weight(1f).fillMaxHeight().padding(28.dp)) {
            Text(port.title, style = MaterialTheme.typography.displaySmall.copy(fontSize = 42.sp, lineHeight = 46.sp), color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(10.dp))
            Text(portFacts(item), style = MaterialTheme.typography.bodyLarge, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            owned(item).firstOrNull()?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = p.muted) }
                ?: port.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = p.muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) { keys() }
        }
        art(Modifier.fillMaxHeight().fillMaxWidth(0.46f))
    }
}

/** "You have it on Epic" and the like, for every store or folder that has the game. */
@Composable
private fun owned(item: PortItem): List<String> = listOfNotNull(
    if (inEpic(item.port)) stringResource(R.string.epic_have_chip) else null,
    if (inSteam(item.port)) stringResource(R.string.steam_have_chip) else null,
    if (inGog(item.port)) stringResource(R.string.gog_have_chip) else null,
    if (inRomm(item.port)) stringResource(R.string.romm_have_chip) else null,
    if (inGameNative(item.port)) stringResource(R.string.gn_have_chip) else null,
)

/** A row of covers over the grid: what was played last (a press goes on with it), or the games the player owns. */
@Composable
private fun Shelf(ui: LibraryUi, id: String, games: List<ShelfGame>, focused: Boolean, onFocused: () -> Unit) {
    val p = LocalPalette.current
    val manager = rememberInstallManager()
    val playing = id == CONTINUE
    val collection = ui.collections.firstOrNull { it.first.id == id }?.first
    var editing by remember { mutableStateOf(false) }
    val openBatch = LocalOpenBatch.current
    if (editing && collection != null) EditCollectionDialog(collection) { editing = false }
    val ports = games.mapNotNull { (it as? ShelfGame.OfPort)?.item }
    val target = ports.firstOrNull { it == ui.selected } ?: ports.firstOrNull()
    val latest = rememberUpdatedState(ui)
    Column(Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) onFocused() }, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(collection?.name ?: stringResource(if (playing) R.string.shelf_continue else R.string.shelf_owned), Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (collection != null) TextButton(onClick = { editing = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.shelf_edit)) }
            if (id == OWNED && isPortrait()) IconButton(onClick = { openBatch(null) }, modifier = Modifier.focusRing()) { Icon(MingIcons.Download, contentDescription = stringResource(R.string.shelf_batch)) }
            else if (id == OWNED) TextButton(onClick = { openBatch(null) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.shelf_batch)) }
            if (id == OWNED) TextButton(onClick = { ui.onFilter(Filter.HAVE) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.shelf_all)) }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            games.forEach { shelved ->
                Box(Modifier.width(if (isPortrait()) 108.dp else 132.dp)) {
                    if (shelved is ShelfGame.OfPc) {
                        PcShelfCover(shelved, start = playing, if (focused && target == null && shelved == games.first()) Modifier.focusRequester(latest.value.focusTarget) else Modifier)
                        return@Box
                    }
                    val item = (shelved as ShelfGame.OfPort).item
                    val fork = if (playing) manager.installedFork(item.port) else null
                    KrakenCover(
                        latest, item, coverMark(ui, item), ui.isFavorite(item), emptyList(), focused && item == target, Modifier,
                        onLong = { latest.value.onOpen(item) },
                        onClick = fork?.let { { manager.play(item.port, it) } },
                    )
                }
            }
        }
    }
}

/** The game last played, as one card: its art, its name and the key that goes on with it. */
@Composable
private fun ContinueCard(ui: LibraryUi, shelved: ShelfGame, focused: Boolean, onFocused: () -> Unit) {
    val p = LocalPalette.current
    val manager = rememberInstallManager()
    val item = (shelved as? ShelfGame.OfPort)?.item
    val pc = shelved as? ShelfGame.OfPc
    val fork = item?.let { manager.installedFork(it.port) }
    val name = item?.port?.title ?: pc!!.game.title
    val open = { if (item != null) ui.onOpen(item) else DeepLinks.openPc(pc!!.game.key) }
    val plays = fork != null || pc?.installed == true
    val interaction = remember { MutableInteractionSource() }
    val ringed by interaction.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) onFocused() }.consoleRing(ringed, p.corner).background(Brush.horizontalGradient(listOf(p.secondary, p.surface)), CoverShape)
            .clickable(interaction, null, role = Role.Button, onClick = open).padding(start = 8.dp, top = 8.dp, end = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val art = if (item != null) item.port.art?.backdrops.orEmpty() + item.port.art?.covers.orEmpty() else heroArt(pc!!.game, pc.info)
        // A game with no art is known by its first letter.
        Box(Modifier.size(84.dp, 48.dp).clip(RoundedCornerShape(8.dp)).background(p.surface), contentAlignment = Alignment.Center) {
            if (art.isEmpty()) Text(name.take(1), style = MaterialTheme.typography.titleLarge, color = p.muted)
            else FallbackImage(art, Modifier.matchParentSize())
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.continue_short), style = MaterialTheme.typography.labelMedium, color = p.accentText)
            Text(name, style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Box(
            (if (focused) Modifier.focusRequester(ui.focusTarget) else Modifier).focusRing(CircleShape).size(46.dp)
                .shadow(14.dp, CircleShape, ambientColor = p.accent, spotColor = p.accent).clip(CircleShape).background(p.accent)
                .clickable(role = Role.Button) { if (fork != null) manager.play(item!!.port, fork) else if (pc?.installed == true) DeepLinks.startPc(pc.game.key) else open() },
            contentAlignment = Alignment.Center,
        ) { Icon(if (plays) MingIcons.Play else MingIcons.Forward, contentDescription = stringResource(if (plays) R.string.continue_play else R.string.continue_open), tint = p.onAccent) }
    }
}

/** The ports with an update, and the one key that brings them all up to date. */
@Composable
private fun UpdateCard(ui: LibraryUi) {
    val p = LocalPalette.current
    val manager = rememberInstallManager()
    val waiting = ui.items.filter { ui.statuses[it.port.id] is PortStatus.UpdateAvailable }.take(3)
    Row(
        Modifier.fillMaxWidth().background(p.surface, CoverShape).border(1.dp, p.accent, CoverShape).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
            waiting.forEach { Box(Modifier.size(26.dp, 38.dp).clip(RoundedCornerShape(5.dp)).border(1.dp, p.night, RoundedCornerShape(5.dp))) { PortCover(it.port, Modifier.matchParentSize()) } }
        }
        Column(Modifier.weight(1f)) {
            Text(
                if (ui.updatingAll) stringResource(R.string.updating_all) else pluralStringResource(R.plurals.update_card, ui.updates, ui.updates),
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = p.text,
            )
            Text(waiting.joinToString { it.port.title }, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(onClick = ui.onUpdateAll, enabled = !ui.updatingAll, modifier = Modifier.focusRing()) { Text(stringResource(R.string.update_card_all)) }
    }
}

/** "Which of these do you own?": the way to the accounts, until one is connected or it is put away. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountsInvite(onHide: () -> Unit) {
    val p = LocalPalette.current
    val open = LocalOpenAccounts.current
    KrakenPanel(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(horizontalArrangement = Arrangement.spacedBy((-14).dp)) { listOf(SourcePane.STEAM, SourcePane.GOG, SourcePane.EPIC).forEach { SourceMark(it, 44.dp) } }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.accounts_invite), style = MaterialTheme.typography.titleLarge, color = p.text)
                Text(stringResource(R.string.accounts_invite_text), style = MaterialTheme.typography.bodyMedium, color = p.muted)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = open, modifier = Modifier.focusRing()) { Text(stringResource(R.string.accounts_connect)) }
            TextButton(onClick = onHide, modifier = Modifier.focusRing()) { Text(stringResource(R.string.accounts_not_now)) }
        }
    }
}

private const val CONTINUE = "#continue"
private const val OWNED = "#owned"

private enum class CoverMark { SIGNATURE, UPDATE, INSTALLED, NEW }

private fun coverMark(ui: LibraryUi, item: PortItem): CoverMark? {
    val status = ui.statuses[item.port.id]
    return when {
        item.port.id in ui.signatureChanges -> CoverMark.SIGNATURE
        status is PortStatus.UpdateAvailable -> CoverMark.UPDATE
        status != null && status != PortStatus.NotInstalled -> CoverMark.INSTALLED
        item.port.id in ui.newIds -> CoverMark.NEW
        else -> null
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun KrakenCover(latest: State<LibraryUi>, item: PortItem, mark: CoverMark?, favorite: Boolean, stores: List<FileSource>, target: Boolean, modifier: Modifier, onLong: (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) 1.03f else 1f, tween(160), label = "cover")
    val unavailable = !item.compatible || item.port.recommendedFork == null
    // Asked for when it is pressed: following it would be work for every frame of a scroll.
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val shape = RoundedCornerShape(p.corner)
    Column(
        modifier
            .fillMaxWidth()
            .then(if (target) Modifier.focusRequester(latest.value.focusTarget) else Modifier)
            .onFocusChanged { if (it.isFocused) latest.value.onSelect(item) }
            .combinedClickable(interaction, indication = null, role = Role.Button, onLongClick = onLong) {
                if (onClick != null) return@combinedClickable onClick()
                CoverFlight.from = place[0]?.takeIf { it.isAttached }?.boundsInRoot()
                CoverFlight.portId = item.port.id
                latest.value.onOpen(item)
            },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .consoleRing(focused, p.corner)
                .onPlaced { place[0] = it }
                .clip(shape),
        ) {
            PortCover(item.port, Modifier.fillMaxSize().graphicsLayer { alpha = if (unavailable) 0.45f else 1f })
            NativeBadge(Modifier.align(Alignment.TopStart).padding(6.dp))
            val tag = Modifier.align(Alignment.TopEnd).padding(6.dp)
            when (mark) {
                CoverMark.SIGNATURE -> Tag(stringResource(R.string.status_signature_badge), tag, SignatureWarn, Color(0xFF2B1400))
                CoverMark.UPDATE -> Tag(stringResource(R.string.status_update), tag, p.alert, p.onAlert)
                CoverMark.INSTALLED -> InstalledBand()
                CoverMark.NEW -> Tag(stringResource(R.string.status_new), tag, p.accent, p.onAccent)
                null -> Unit
            }
            if (favorite) {
                // At the bottom: on a small cover the tag takes the top.
                Icon(MingIcons.HeartFilled, contentDescription = stringResource(R.string.favorite), tint = p.alert,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).padding(bottom = if (mark == CoverMark.INSTALLED) 28.dp else 0.dp).background(p.surface, TagShape).padding(5.dp).size(16.dp))
            }
        }
        CoverName(item.port.title, if (unavailable) p.muted else p.text)
        if (stores.isNotEmpty()) StoreMarks(stores, Modifier.padding(horizontal = 2.dp))
    }
}

/** The band across the foot of a cover that is on the device, and the line round it. */
@Composable
internal fun BoxScope.InstalledBand() {
    val p = LocalPalette.current
    Box(Modifier.matchParentSize().border(2.dp, p.installed, CoverShape))
    Row(
        Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(p.installed).heightIn(min = 28.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
    ) {
        Icon(MingIcons.Play, contentDescription = null, tint = p.onInstalled, modifier = Modifier.size(12.dp))
        Text(stringResource(R.string.status_installed).uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.8.sp),
            color = p.onInstalled, maxLines = 1)
    }
}

/** The mark of a native port, in a corner of its cover. */
@Composable
private fun NativeBadge(modifier: Modifier) {
    val p = LocalPalette.current
    Row(modifier.background(p.accent, CircleShape).padding(horizontal = 7.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Icon(MingIcons.Bolt, contentDescription = null, tint = p.onAccent, modifier = Modifier.size(10.dp))
        Text(stringResource(R.string.badge_native).uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 0.6.sp),
            color = p.onAccent, maxLines = 1)
    }
}

/** A game's name under its cover, which stays free of it. */
@Composable
internal fun CoverName(name: String, color: Color = LocalPalette.current.text) =
    Text(name, Modifier.padding(horizontal = 2.dp), style = MaterialTheme.typography.titleLarge.copy(fontSize = 13.sp, lineHeight = 17.sp), color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** The library before the catalog arrives: its shapes, with a light running over them. */
@Composable
internal fun KrakenSkeleton() {
    val p = LocalPalette.current
    val portrait = isPortrait()
    val label = stringResource(R.string.loading)
    Row(Modifier.fillMaxSize().background(p.night).semantics { contentDescription = label }) {
        if (!portrait) {
            Column(Modifier.width(260.dp).fillMaxHeight().background(p.rail).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Top)).padding(horizontal = 14.dp)) {
                KrakenBrand(Modifier.padding(start = 4.dp, top = 16.dp, bottom = 14.dp), 46.dp, p.rail)
                repeat(8) { Box(Modifier.padding(vertical = 5.dp).fillMaxWidth().height(50.dp).shimmer(KeyShape)) }
            }
        }
        Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = if (portrait) 16.dp else 26.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            if (portrait) KrakenBrand(logo = 42.dp) else Box(Modifier.width(420.dp).height(44.dp).shimmer())
            Box(Modifier.fillMaxWidth().height(if (portrait) 250.dp else 300.dp).shimmer(RoundedCornerShape(14.dp)))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(if (portrait) 3 else 5) { Box(Modifier.weight(1f).aspectRatio(2f / 3f).shimmer(RoundedCornerShape(14.dp))) }
            }
        }
    }
}

/** The three tabs of a game's page. */
internal enum class PageTab(val label: Int) { PLAY(R.string.tab_play), GAME(R.string.tab_game), MORE(R.string.tab_more) }

private fun groupName(group: PortGroup) = when (group) {
    PortGroup.GAMES -> R.string.section_games
    PortGroup.FILES -> R.string.section_files
    PortGroup.SAVES -> R.string.section_saves
    PortGroup.MODS -> R.string.section_mods
    PortGroup.CONTROLS -> R.string.section_controls
    PortGroup.VERSIONS -> R.string.section_versions
    PortGroup.REQUIREMENTS -> R.string.section_requirements
    PortGroup.REPORTS -> R.string.section_reports
    PortGroup.RATING -> R.string.section_rating
    PortGroup.PROBLEM -> R.string.own_problem
    PortGroup.IMAGES -> R.string.gp_pictures
}

/** A part of an option screen, on its own panel. */
@Composable
private fun SectionPanel(title: String?, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) Text(title, style = MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp, lineHeight = 20.sp), color = p.text)
        Column(Modifier.fillMaxWidth().background(p.panel, shape).border(1.dp, p.raised, shape).padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            CompositionLocalProvider(LocalSourceChipsInHeader provides true, LocalRider provides true) { content() }
        }
    }
}

/** A port's art, cropped to its place, over its platform's colour while there is none. */
@Composable
private fun GameArt(port: Port, modifier: Modifier) {
    Box(modifier.background(platformBrush(port.originalPlatform))) {
        FallbackImage(port.art?.backdrops.orEmpty() + port.art?.covers.orEmpty(), modifier = Modifier.matchParentSize())
    }
}

/**
 * The switch between a port and the PC copy of its game, when the player has one. The copy's page
 * opens over the port's; switching back or Back closes it.
 */
@Composable
private fun Versions(port: Port) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val known by app.pcLibrary.known.collectAsStateWithLifecycle()
    val steam by app.steam.library.collectAsStateWithLifecycle()
    val gog by app.gog.library.collectAsStateWithLifecycle()
    val epic by app.epic.library.collectAsStateWithLifecycle()
    val here by app.windowsGames.games.collectAsStateWithLifecycle()
    LaunchedEffect(steam, gog) { app.pcLibrary.refresh() }
    val copies = remember(port, known, steam, gog, epic, here.keys) { app.pcLibrary.forPort(port, known) }
    if (copies.isEmpty()) return
    var open by rememberSaveable(port.id) { mutableStateOf<String?>(null) }
    val options = listOf(VersionOption(MingIcons.Bolt, stringResource(R.string.version_native))) +
        copies.map { VersionOption(sourceIcon(paneOf(it.source)), storeName(it.source)) }
    VersionSwitch(options, 0) { if (it > 0) open = copies[it - 1].key }
    val game = copies.firstOrNull { it.key == open } ?: return
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val openPcScreen = LocalOpenPc.current
    Dialog(onDismissRequest = { open = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        PcGamePage(
            game, infos[game.key],
            onTag = { open = null; openPcScreen() },
            versions = { VersionSwitch(options, copies.indexOf(game) + 1) { open = copies.getOrNull(it - 1)?.key } },
        ) { open = null }
    }
}

/** One part of a game's options on its own screen, under the game's art. */
@Composable
private fun OptionScreen(port: Port, fork: Fork, group: PortGroup, sections: List<PortTab>, onBack: () -> Unit) {
    val name = stringResource(groupName(group))
    ArtScreen(port.title, name, { GameArt(port, it) }, onBack) {
        if (group == PortGroup.VERSIONS && port.versions.size > 1) SectionPanel(null) { VersionPicker(port, fork) { PickedForks.pick(port, it) } }
        // The saves and the mods are rows on panels of their own.
        if (group == PortGroup.SAVES || group == PortGroup.MODS) sections.forEach { it.content() }
        else sections.forEach { section -> SectionPanel(section.title.takeIf { sections.size > 1 && it != name }) { section.content() } }
    }
}

/** A screen of one game's options: its art on top, what it is about over the art. */
@Composable
internal fun ArtScreen(game: String, name: String, art: @Composable (Modifier) -> Unit, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val leave = LocalLeaveGame.current
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val p = LocalPalette.current
        val scroll = rememberScrollState()
        GameFrame(name, onBack, onLeave = { onBack(); leave() }, top = scroll) {
            val low = isShort()
            val side = gameSide()
            val height = if (low) 96.dp else if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 700) 220.dp else 150.dp
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll)) {
                Box(Modifier.fillMaxWidth().height(height).clipToBounds()) {
                    art(Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(p.night.copy(alpha = 0.2f), p.night))))
                    Column(Modifier.align(Alignment.BottomStart).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = side, vertical = 6.dp)) {
                        Text(game, style = MaterialTheme.typography.bodyMedium, color = p.text.copy(alpha = 0.87f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(name, style = MaterialTheme.typography.headlineSmall.copy(fontSize = if (low) 19.sp else 26.sp, lineHeight = if (low) 23.sp else 31.sp), color = p.text)
                    }
                }
                Column(
                    Modifier.widthIn(max = 900.dp).fillMaxWidth().align(Alignment.CenterHorizontally).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                        .padding(start = side, end = side, top = 6.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp), content = content,
                )
            }
        }
    }
}

/**
 * A game's page: its art across the top with the name on it, the switch between its versions, the
 * main key beside favourite and share, its facts, and the Play, Game and More tabs.
 */
@Composable
internal fun KrakenPortPage(item: PortItem, favorite: Boolean, onBack: () -> Unit, onFavorite: () -> Unit, onShare: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val port = item.port
    val portrait = isPortrait()
    val scroll = rememberScrollState()
    val sections = portTabs(item, galleryHeight = if (portrait) 150.dp else 220.dp)
    var picked by rememberSaveable(port.id) { mutableIntStateOf(0) }
    val tab = PageTab.entries[picked]
    // The option screen that is open over the page.
    var opened by rememberSaveable(port.id) { mutableStateOf<PortGroup?>(null) }

    val arrive = remember(port.id) { Animatable(0f) }
    LaunchedEffect(port.id) {
        CoverFlight.from = null
        arrive.animateTo(1f, tween(360, easing = CubicBezierEasing(0.3f, 0.9f, 0.3f, 1f)))
    }
    val settle = Modifier.graphicsLayer { alpha = arrive.value; translationY = (1 - arrive.value) * 26.dp.toPx() }

    val manager = rememberInstallManager()
    val revision by manager.revision.collectAsStateWithLifecycle()
    val fork = pickedFork(port)
    val status = remember(port, fork, revision) { manager.status(port, fork) }
    val released = port.recommendedFork != null
    val extra = if (released) installRows(item, fork, manager) else null

    // What is on each tab.
    fun line(group: PortGroup, icon: ImageVector, title: String, sub: String? = null) =
        if (sections.none { it.group == group }) null else ListLine(icon, title, sub) { opened = group }
    val play = listOfNotNull(
        line(PortGroup.GAMES, MingIcons.Grid, stringResource(R.string.section_games)),
        line(PortGroup.FILES, MingIcons.FolderOpen, stringResource(R.string.section_files), stringResource(R.string.gp_files_sub)),
        line(
            PortGroup.VERSIONS, MingIcons.Branch, stringResource(R.string.section_versions),
            listOfNotNull(forkLabel(fork).takeIf { port.versions.size > 1 }, fork.release?.tag).joinToString(" · ").ifEmpty { null },
        ),
        line(PortGroup.MODS, MingIcons.Puzzle, stringResource(R.string.section_mods)),
        line(PortGroup.SAVES, MingIcons.SaveDisk, stringResource(R.string.section_saves), stringResource(R.string.gp_saves_sub)),
        line(PortGroup.CONTROLS, MingIcons.Pad, stringResource(R.string.section_controls)),
        line(PortGroup.REQUIREMENTS, MingIcons.Checklist, stringResource(R.string.section_requirements)),
    )
    val reports = port.reportSummary()
    val about = listOfNotNull(
        line(
            PortGroup.REPORTS, MingIcons.Chart, stringResource(R.string.section_reports),
            if (reports.total > 0) "${reports.workingPercent}% ${stringResource(R.string.stat_working)} · ${reports.total} ${stringResource(R.string.stat_reports)}"
            else stringResource(R.string.gp_reports_sub),
        ),
        line(PortGroup.RATING, MingIcons.Star, stringResource(R.string.section_rating), stringResource(R.string.gp_rating_sub)),
        line(PortGroup.PROBLEM, MingIcons.Bug, stringResource(R.string.own_problem)),
        line(PortGroup.IMAGES, MingIcons.Picture, stringResource(R.string.gp_pictures)),
        if (fork.repo.isEmpty()) null else ListLine(MingIcons.Github, stringResource(R.string.gp_repo), stringResource(R.string.gp_repo_sub)) {
            context.startSafely(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(fork.webUrl)))
        },
    ) + extra?.game.orEmpty()
    var choosing by rememberSaveable { mutableStateOf(false) }
    if (choosing) CollectionsDialog(port.id) { choosing = false }
    val more = extra?.own.orEmpty() +
        ListLine(MingIcons.FolderStar, stringResource(R.string.action_collections)) { choosing = true } +
        listOfNotNull(extra?.uninstall)

    CompositionLocalProvider(LocalLeaveGame provides onBack) {
        Box(
            Modifier.fillMaxSize().background(p.night).onPreviewKeyEvent { event ->
                val step = when (event.key.nativeKeyCode) {
                    AndroidKeyEvent.KEYCODE_BUTTON_L1 -> -1
                    AndroidKeyEvent.KEYCODE_BUTTON_R1 -> 1
                    else -> return@onPreviewKeyEvent false
                }
                if (event.type == KeyEventType.KeyDown) picked = (picked + step).mod(PageTab.entries.size)
                true
            },
        ) {
            // Opened by touch, nothing holds the focus and L1/R1 would reach nobody: this unseen spot takes it.
            val keysHere = remember { FocusRequester() }
            var focused by remember { mutableStateOf(false) }
            LaunchedEffect(port.id) {
                kotlinx.coroutines.delay(450)
                if (!focused) runCatching { keysHere.requestFocus() }
                // Focusing the main button can nudge the page: it opens from its top.
                if (scroll.value in 1..200) scroll.animateScrollTo(0)
            }
            Box(Modifier.size(1.dp).focusRequester(keysHere).focusTarget())
            Box(Modifier.fillMaxSize().onFocusChanged { focused = it.hasFocus }) {
                GameFrame("", onBack, top = scroll) {
                    val side = gameSide()
                    Column(Modifier.weight(1f).fillMaxWidth().then(settle).verticalScroll(scroll).dpadScroll(scroll)) {
                        GameHero(port.title, if (port.title != port.name) stringResource(R.string.port_named, port.name) else null) { GameArt(port, it) }
                        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(start = side, end = side, bottom = 20.dp)) {
                            Versions(port)
                            item.issues.forEach { issue ->
                                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Icon(MingIcons.Warning, contentDescription = null, tint = p.alert)
                                    Text(issueText(issue), color = p.alert, style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            val sides: @Composable () -> Unit = {
                                SideKey(onFavorite) { Heart(favorite) }
                                SideKey(onShare) { Icon(MingIcons.Share, contentDescription = stringResource(R.string.share_port), tint = p.text, modifier = Modifier.size(22.dp)) }
                            }
                            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (released) InstallActions(item, fork, manager, bar = sides)
                                else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (port.collections.isEmpty()) stringResource(R.string.no_release) else "", Modifier.weight(1f), color = p.muted)
                                    sides()
                                }
                                // A game's page offers the collections that play it as one more way to play it.
                                if (port.collections.isNotEmpty()) CollectionEntries(port)
                            }
                            FactChips(portFacts(item, fork, status, manager, revision) { opened = PortGroup.FILES.takeIf { g -> sections.any { it.group == g } } })
                            PageTabs(tab) { picked = it.ordinal }
                            androidx.compose.animation.AnimatedContent(tab, label = "page", transitionSpec = {
                                androidx.compose.animation.fadeIn(tween(200)) togetherWith androidx.compose.animation.fadeOut(tween(90))
                            }) { shown ->
                                GameRows(
                                    when (shown) {
                                        PageTab.PLAY -> play
                                        PageTab.GAME -> about
                                        PageTab.MORE -> more
                                    },
                                )
                            }
                            PortAbout(item, fork, tab == PageTab.GAME)
                        }
                    }
                }
            }
            opened?.let { g -> OptionScreen(port, fork, g, sections.filter { it.group == g }) { opened = null } }
        }
    }
}

/** The chips under the main key: what kind of port, its size, its stars, its downloads and where the player owns it. */
@Composable
private fun portFacts(item: PortItem, fork: Fork, status: PortStatus, manager: InstallManager, revision: Int, onOwned: () -> Unit): List<Fact> {
    val port = item.port
    val installed by produceState<Long?>(null, port, fork, revision) {
        value = if (status.installed) withContext(Dispatchers.IO) { manager.installedSize(port, fork) } else null
    }
    val size = installed?.takeIf { status.installed } ?: fork.release?.let { AbiChoice.assetFor(it, deviceAbis())?.size }
    val rating = fork.rating ?: port.rating
    return buildList {
        add(Fact(MingIcons.Bolt, if (port.isPortBuilder || port.isUtility) typeName(port) else typeName(fork.type ?: port.type)))
        size?.let { add(Fact(MingIcons.Box, sizeText(it))) }
        if (rating != null && rating.shown) add(Fact(MingIcons.Star, starText(rating.avg)))
        port.downloads?.takeIf { it > 0 }?.let { add(Fact(MingIcons.Download, countText(it))) }
        owned(item).forEach { add(Fact(null, it, onOwned)) }
    }
}

/** Under the lines: what the game is, and for a port that needs the player's files, that none come with it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortAbout(item: PortItem, fork: Fork, whole: Boolean) {
    val p = LocalPalette.current
    val port = item.port
    val small = MaterialTheme.typography.bodySmall
    if (whole) {
        val platform = if (port.isUtility && port.systems.isEmpty()) null else if (port.isEmulator) platformLabel(port) else platformName(port.platformOf(fork))
        val genres = port.genres.map { genreName(it) }
        val size = gameSize(port)?.let { s -> s.bytes?.let { sizeText(it) + " " + stringResource(R.string.stat_game_size, storeName(s.source)) } }
        val line = (listOfNotNull(platform) + genres + listOfNotNull(size)).joinToString(" · ")
        if (line.isNotEmpty()) Text(line, Modifier.padding(top = 12.dp), style = small, color = p.muted)
    }
    port.description?.let { Text(it, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp), color = p.muted) }
    if (!port.isEmulator && remember(port, fork) { port.assetsFor(fork).any { !it.optional } }) WarnBox(stringResource(R.string.gp_warn))
}

/** The heart fills and bounces once when a game becomes a favourite. */
@Composable
internal fun Heart(favorite: Boolean) {
    val p = LocalPalette.current
    val size = remember { Animatable(1f) }
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(favorite) {
        if (first) { first = false; return@LaunchedEffect }
        if (!favorite) return@LaunchedEffect
        size.snapTo(0.3f)
        size.animateTo(1f, tween(350, easing = CubicBezierEasing(0.2f, 2.2f, 0.4f, 1f)))
    }
    Icon(
        if (favorite) MingIcons.HeartFilled else MingIcons.Heart,
        contentDescription = stringResource(if (favorite) R.string.favorite_remove else R.string.favorite_add),
        tint = if (favorite) p.alert else p.text,
        modifier = Modifier.graphicsLayer { scaleX = size.value; scaleY = size.value },
    )
}

/** A check that draws itself inside a disc: something finished well. */
@Composable
internal fun DoneMark(size: Dp = 40.dp) {
    val p = LocalPalette.current
    val drawn = remember { Animatable(0f) }
    LaunchedEffect(Unit) { drawn.animateTo(1f, tween(500)) }
    Canvas(Modifier.size(size)) {
        val u = this.size.width / 24f
        drawCircle(p.accent, radius = this.size.width / 2 * keys(drawn.value, 0f to 0f, 0.35f to 1.1f, 0.55f to 1f).coerceAtMost(1.1f))
        val t = ((drawn.value - 0.45f) / 0.55f).coerceIn(0f, 1f)
        if (t > 0f) {
            val path = androidx.compose.ui.graphics.Path().apply {
                moveTo(7f * u, 12.5f * u)
                val a = (t / 0.35f).coerceAtMost(1f)
                lineTo((7f + 3.5f * a) * u, (12.5f + 3.5f * a) * u)
                val b = ((t - 0.35f) / 0.65f).coerceIn(0f, 1f)
                if (b > 0f) lineTo((10.5f + 7f * b) * u, (16f - 7.5f * b) * u)
            }
            drawPath(path, p.onAccent, style = Stroke(2.8f * u, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

internal enum class PhoneTab { GAMES, DOWNLOADS, SETTINGS }

/** The bar at the bottom of a phone: a floating pill whose switch slides to the tab in use. */
@Composable
internal fun PhoneBar(current: PhoneTab, badge: Int, upright: Boolean = false, onPick: (PhoneTab) -> Unit) {
    val p = LocalPalette.current
    val at by animateFloatAsState(current.ordinal.toFloat(), tween(380, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)), label = "bar")
    val pill = Modifier.background(p.rail, CircleShape).border(1.dp, p.line, CircleShape).padding(5.dp).drawBehind {
        val n = PhoneTab.entries.size
        val round = CornerRadius(minOf(size.width, size.height) / 2)
        val tab = if (upright) Size(size.width, size.height / n) else Size(size.width / n, size.height)
        val from = if (upright) Offset(0f, tab.height * at)
        else Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - tab.width * (at + 1) else tab.width * at, 0f)
        // The glow around the tab in use: faint rings, each a little further out.
        for (ring in 1..5) {
            val out = (ring * 2).dp.toPx()
            drawRoundRect(p.accent.copy(alpha = 0.085f), from - Offset(out, out), Size(tab.width + out * 2, tab.height + out * 2), CornerRadius(round.x + out))
        }
        drawRoundRect(p.accent, from, tab, round)
    }

    @Composable
    fun Tab(tab: PhoneTab, modifier: Modifier) {
        val picked = tab == current
        val (icon, label) = when (tab) {
            PhoneTab.GAMES -> (if (picked) MingIcons.GridFilled else MingIcons.Grid) to R.string.library_tab
            PhoneTab.DOWNLOADS -> HugeIcons.Pulse to R.string.activity_tab
            PhoneTab.SETTINGS -> (if (picked) MingIcons.GearFilled else MingIcons.Gear) to R.string.settings_title
        }
        val tint = if (picked) p.onAccent else p.muted
        Box(modifier) {
            Box(Modifier.matchParentSize().focusRing().clip(CircleShape).clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { onPick(tab) })
            val mark: @Composable () -> Unit = { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp)) }
            val word: @Composable () -> Unit = { Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = tint, maxLines = 1) }
            if (upright) Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) { mark(); word() }
            else Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) { mark(); word() }
            if (badge > 0 && tab == PhoneTab.DOWNLOADS) {
                Text("$badge", style = MaterialTheme.typography.labelSmall, color = p.onAccent,
                    modifier = Modifier.align(Alignment.TopEnd).background(p.accentText, CircleShape).padding(horizontal = 5.dp))
            }
        }
    }

    if (upright) Box(Modifier.fillMaxHeight().background(p.night).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)).padding(start = 8.dp, end = if (isWide()) 8.dp else 0.dp), contentAlignment = Alignment.Center) {
        Column(Modifier.width(68.dp).then(pill)) { PhoneTab.entries.forEach { Tab(it, Modifier.fillMaxWidth().height(66.dp)) } }
    } else Box(Modifier.fillMaxWidth().background(p.night).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)) {
        Row(Modifier.fillMaxWidth().then(pill)) { PhoneTab.entries.forEach { Tab(it, Modifier.weight(1f).height(48.dp)) } }
    }
}

/** The opening: the kraken rises out of the deep and says its name. Any touch or button skips it ([onDone]). */
@Composable
internal fun Splash(onDone: () -> Unit) {
    val p = LocalPalette.current
    val clock = rememberClock()
    val moving = remember { animationsOn() }
    val leaving = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        // Animations off: no opening at all.
        if (moving) {
            kotlinx.coroutines.delay((SPLASH_SECONDS * 1000).toLong())
            leaving.animateTo(0f, tween(220))
        }
        onDone()
    }
    val name = stringResource(R.string.app_name)
    Box(
        Modifier.fillMaxSize().graphicsLayer { alpha = leaving.value }
            .background(Brush.verticalGradient(0.3f to p.night, 1f to p.surface))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onDone),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) { deep(clock.value, p.secondary, p.accentText) }
        val size = if (isPortrait()) 210.dp else 280.dp
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Kraken(
                size, p.accent, p.night,
                Modifier.graphicsLayer {
                    // Up from under the screen, a little past its place and back.
                    val up = CubicBezierEasing(0.2f, 1.25f, 0.35f, 1f).transform(((clock.value - 0.2f) / 1.5f).coerceIn(0f, 1f))
                    translationY = (1 - up) * 600.dp.toPx()
                    scaleX = 0.6f + 0.4f * up
                    scaleY = scaleX
                },
            ) { KrakenPose(outerTurn = keys(clock.value % 0.9f, 0f to 0f, 0.45f to 3.5f, 0.9f to 0f)) }
            Spacer(Modifier.height(22.dp))
            Row(Modifier.semantics(mergeDescendants = true) { contentDescription = name }) {
                name.forEachIndexed { i, letter ->
                    Text(
                        letter.toString(),
                        style = MaterialTheme.typography.displaySmall.copy(fontSize = if (isPortrait()) 44.sp else 62.sp, lineHeight = 70.sp),
                        color = p.text,
                        modifier = Modifier.graphicsLayer {
                            val v = keys(clock.value - 1.5f - i * 0.045f, 0f to 0f, 0.35f to 1f, easing = CubicBezierEasing(0.2f, 1.3f, 0.4f, 1f))
                            alpha = v.coerceIn(0f, 1f)
                            translationY = (1 - v) * 16.dp.toPx()
                        },
                    )
                }
            }
        }
    }
}

/** The water under the opening: three slow swells at the foot of the screen and bubbles going up. */
private fun DrawScope.deep(t: Float, water: Color, bubble: Color) {
    val top = size.height * 0.66f
    val band = size.height - top
    // Each swell is a huge rounded square turning; only its upper edge is on screen.
    listOf(0f to 7f, 0.14f to 10f, 0.32f to 13f).forEach { (drop, seconds) ->
        val side = maxOf(size.width * 2.2f, band * 2.2f)
        val centre = Offset(size.width / 2, top + band * drop + side / 2)
        rotate(t / seconds * 360f, centre) {
            drawRoundRect(water.copy(alpha = 0.3f), centre - Offset(side / 2, side / 2), Size(side, side), CornerRadius(side * 0.43f))
        }
    }
    repeat(18) { i ->
        val age = t - (i * 13 % 20) / 10f
        if (age >= 0f) {
            val v = (age % 2.4f) / 2.4f
            val rise = v * v
            val radius = (6 + i * 7 % 14).dp.toPx() / 2 * (1 + 0.4f * rise)
            val at = Offset(size.width * (i * 53 % 100) / 100f, size.height - rise * size.height * 0.9f)
            drawCircle(bubble.copy(alpha = 0.8f * (1 - rise)), radius, at, style = Stroke(1.5.dp.toPx()))
        }
    }
}

/** A download's bar in a list: thin, without the kraken on it. */
@Composable
internal fun ListBar(progress: () -> Float, modifier: Modifier) =
    androidx.compose.runtime.CompositionLocalProvider(LocalRider provides false) { LinearProgressIndicator(progress, modifier) }
