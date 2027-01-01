package io.github.prayasj.portkraken.ui


import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.material.icons.automirrored.filled.List
import io.github.prayasj.portkraken.core.library.PcSort
import io.github.prayasj.portkraken.core.catalog.PortSort
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import io.github.prayasj.portkraken.core.catalog.Port
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.LayoutDirection
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.sources.WindowsGames
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.State
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.focus.focusTarget
import androidx.compose.foundation.layout.wrapContentHeight
import android.text.format.Formatter
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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

import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search

import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.HorizontalDivider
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
import io.github.prayasj.portkraken.core.device.AbiChoice
import io.github.prayasj.portkraken.core.install.PortStatus
import io.github.prayasj.portkraken.install.InstallPhase
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/*
 * Console: PortKraken's own look. Platforms on a rail at the left, a featured game over a grid of
 * covers, pages with tabs, and on a phone the same with a bar at the bottom.
 */

/** Icons drawn with one thick line, like the marks printed on a console. */
internal fun lineIcon(name: String, vararg paths: String): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
        paths.forEach {
            addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 2.4f)
        }
    }.build()

internal val DownloadIcon by lazy { lineIcon("Download", "M12 4V14.5M7 10l5 5 5-5M5 20H19") }
internal val ToolsIcon by lazy { lineIcon("Tools", "M4 8H20V19H4zM9 8V5h6v3M4 13H20") }
internal val GridIcon by lazy { lineIcon("Grid", "M4 4H10V10H4zM14 4H20V10H14zM4 14H10V20H4zM14 14H20V20H14z") }
internal val TuneIcon by lazy { lineIcon("Tune", "M4 7H13M18.4 7A2.7 2.7 0 1 1 13 7 2.7 2.7 0 0 1 18.4 7M20 17H11M11 17A2.7 2.7 0 1 1 5.6 17 2.7 2.7 0 0 1 11 17") }
internal val ShelfIcon by lazy { lineIcon("Shelf", "M4 6.500H12M4 12H12M4 17.500H12M17.500 8.500V15.500M14 12H21") }
internal val PcIcon by lazy { lineIcon("Pc", "M3.500 5H20.500V16H3.500ZM9 20H15M12 16V20") }
internal val ChipIcon by lazy { lineIcon("Chip", "M6.5 6.5H17.500V17.500H6.5zM9.5 6.5V3M14.500 6.5V3M9.5 21V17.500M14.500 21V17.500M3 9.5H6.5M3 14.500H6.5M17.500 9.5H21M17.500 14.500H21") }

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
    val entries: List<Any> = remember(ui.items, ui.pc, ui.sort) {
        if (ui.sort != PortSort.DEFAULT && ui.sort != PortSort.GAME) ui.items + ui.pc else buildList {
            var next = 0
            ui.items.forEach { item ->
                val name = if (ui.sort == PortSort.GAME) item.port.title else item.port.name
                while (next < ui.pc.size && ui.pc[next].title.compareTo(name, ignoreCase = true) < 0) add(ui.pc[next++])
                add(item)
            }
            addAll(ui.pc.subList(next, ui.pc.size))
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(p.night)) {
        val short = maxHeight < 600.dp
        val rail = if (maxWidth < 1000.dp) 208.dp else 260.dp
        val width = if (portrait) maxWidth else maxWidth - rail
        Row(Modifier.fillMaxSize()) {
            if (!portrait) PlatformRail(ui.platforms, ui.platform, ui.listCount, ui.updates + ui.signatureBreakCount, latest, short, Modifier.width(rail))
            Column(Modifier.weight(1f).windowInsetsPadding(WindowInsets.safeDrawing.only(if (portrait) WindowInsetsSides.Horizontal + WindowInsetsSides.Top else WindowInsetsSides.Vertical + WindowInsetsSides.End))) {
                val side = if (portrait) 16.dp else 26.dp
                if (portrait) {
                    Row(Modifier.fillMaxWidth().padding(start = side, end = side, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        KrakenBrand(Modifier.weight(1f), 42.dp)
                        LibraryKeys(ui)
                    }
                    val codes = listOf<String?>(null) + ui.platforms.map { it.first }
                    val chips = rememberScrollState()
                    Row(
                        Modifier.fillMaxWidth().fadeEnds(chips).horizontalScroll(chips).padding(horizontal = side, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        codes.forEach { code ->
                            PickChip(code?.let { platformName(it) } ?: stringResource(R.string.list_all_platforms), code == ui.platform) { ui.onPlatform(code) }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(start = side, end = side, top = if (portrait) 0.dp else 16.dp, bottom = if (portrait) 8.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    val tabs = rememberScrollState()
                    Box(Modifier.weight(1f).fadeEnds(tabs).horizontalScroll(tabs)) {
                        KrakenTabs(ui.filters.map { stringResource(it.label) }, ui.filters.indexOf(ui.filter), { ui.onFilter(ui.filters[it]) })
                    }
                    if (!portrait) {
                        Spacer(Modifier.width(12.dp))
                        LibraryKeys(ui)
                    }
                }
                ui.searchBar(Modifier.padding(horizontal = side).padding(bottom = 10.dp).fillMaxWidth(if (portrait) 1f else 0.7f))
                // What narrows the list goes under the search; a genre left on stays in sight.
                if (ui.searching || ui.genre != null) Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = side).padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (ui.genres.isNotEmpty() || ui.genre != null) GenreButton(ui, p.text)
                    if (ui.searching) SortButton(ui.sort, ui.onSort, p.text)
                    OutlinedButton(onClick = ui.onSuggest, modifier = Modifier.focusRing()) { Text(stringResource(R.string.suggest_title)) }
                }
                if (entries.isEmpty()) {
                    ui.emptyState(Modifier.weight(1f).fillMaxWidth())
                } else {
                    val state = gridState
                    val featured = !ui.searching && !short && !ui.secondShowing
                    val shelves = (listOf(CONTINUE to ui.goOn, OWNED to ui.owned.map { ShelfGame.OfPort(it) }) + ui.collections.map { it.first.id to it.second }).filter { it.second.isNotEmpty() }
                    // Until a store is connected, a line in the place of "Games you own" says what that gives.
                    val invite = ui.inviteAccounts && connectedSources().isEmpty() && !accountExpired()
                    // Over the grid, what is in it and its order; while searching, the keys above already say so.
                    val headed = !ui.searching
                    val updating = ui.updates > 0 || ui.updatingAll
                    val over = (if (updating) 1 else 0) + (if (featured) 1 else 0) + shelves.size + (if (invite) 1 else 0) + (if (portrait) 1 else 0) + if (headed) 1 else 0
                    // The gamepad comes back to the row it left: a shelf, or the grid under them.
                    var onShelf by rememberSaveable { mutableStateOf<String?>(CONTINUE) }
                    val shelf = shelves.firstOrNull { it.first == onShelf } ?: shelves.firstOrNull().takeIf { onShelf != null }
                    val columns = ((width - side * 2) / if (portrait) 124.dp else if (short) 120.dp else 172.dp).toInt().coerceIn(3, 9)
                    // On the first row the featured game stays in sight over it.
                    FocusSelectedOnChange(ui, portrait) { state.scrollToItem(if (shelf != null || it < columns && shelves.isEmpty()) 0 else (ui.items.getOrNull(it)?.let { item -> entries.indexOf(item as Any) } ?: 0).coerceAtLeast(0) + over) }
                    val entering = remember { !Entrance.done }
                    LaunchedEffect(Unit) { Entrance.done = true }
                    LazyVerticalGrid(
                        GridCells.Fixed(columns),
                        state = state,
                        contentPadding = PaddingValues(start = side, end = side, top = 6.dp, bottom = 26.dp),
                        horizontalArrangement = Arrangement.spacedBy(if (portrait || short) 12.dp else 18.dp),
                        verticalArrangement = Arrangement.spacedBy(if (portrait || short) 16.dp else 20.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                    ) {
                        if (updating) item(key = "updates", span = { GridItemSpan(maxLineSpan) }) { UpdateCard(ui) }
                        if (featured) {
                            item(key = "featured", span = { GridItemSpan(maxLineSpan) }) {
                                ui.featured?.let { FeaturedGame(ui, it, portrait) }
                            }
                        }
                        shelves.forEach { (id, ports) ->
                            item(key = "shelf-$id", span = { GridItemSpan(maxLineSpan) }) {
                                if (id == CONTINUE) ContinueCard(ui, ports.first(), focused = shelf?.first == id) { onShelf = id }
                                else Shelf(ui, id, ports, focused = shelf?.first == id) { onShelf = id }
                            }
                        }
                        if (invite) item(key = "accounts", span = { GridItemSpan(maxLineSpan) }) { AccountsInvite(ui.onHideAccounts) }
                        // Everything about PC games alone: filters, free games, adding your own.
                        if (portrait) item(key = "pc", span = { GridItemSpan(maxLineSpan) }) {
                            LineGroup { GroupLine(stringResource(R.string.pc_title), stringResource(R.string.library_pc_hint), { LineIcon(PcIcon) }, onClick = openPcScreen) }
                        }
                        if (headed) item(key = "ports", span = { GridItemSpan(maxLineSpan) }) {
                            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(ui.platform?.let { platformName(it) } ?: stringResource(if (ui.filter == Filter.ALL) R.string.shelf_games else ui.filter.label),
                                        style = MaterialTheme.typography.titleLarge, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${entries.size}", style = MaterialTheme.typography.titleMedium, color = p.muted)
                                }
                                SortButton(ui.sort, ui.onSort, p.text)
                                IconButton(onClick = { rows = !rows; look.edit().putBoolean("rows", rows).apply() }, modifier = Modifier.padding(start = 8.dp).focusRing(KeyShape)) {
                                    Icon(if (rows) GridIcon else Icons.AutoMirrored.Filled.List, contentDescription = stringResource(if (rows) R.string.library_grid else R.string.library_rows))
                                }
                            }
                        }
                        itemsIndexed(
                            entries,
                            key = { _, it -> if (it is PortItem) it.port.id else (it as PcGame).key },
                            span = { _, _ -> GridItemSpan(if (rows) maxLineSpan else 1) },
                        ) { index, entry ->
                            val here = Modifier.onFocusChanged { if (it.hasFocus) onShelf = null }
                            when {
                                entry is PortItem && rows -> GameRow(
                                    entry.port.title, platformName(entry.port.originalPlatform), ui.statuses[entry.port.id].let { it != null && it != PortStatus.NotInstalled },
                                    { PortCover(entry.port, Modifier.width(44.dp)) }, if (shelf == null && entry == ui.selected) here.focusRequester(ui.focusTarget) else here,
                                ) { ui.onOpen(entry) }
                                entry is PortItem -> KrakenCover(latest, entry, coverMark(ui, entry), ui.isFavorite(entry), shelf == null && entry == ui.selected, here.riseIn(index, entering && index < 16))
                                entry is PcGame && rows -> GameRow(
                                    entry.title, storeName(entry.source), entry.key in ui.pcWhole, { PcCover(entry, ui.pcInfos[entry.key], Modifier.width(44.dp)) }, here,
                                ) { openPc = entry.key }
                                entry is PcGame -> GameTile(entry, ui.pcInfos[entry.key], PcSort.NAME, entry.key in ui.pcWhole, here) { openPc = entry.key }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One game as a row: its cover small, its name, where it is from and whether it is on the device. */
@Composable
private fun GameRow(name: String, from: String, installed: Boolean, cover: @Composable () -> Unit, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier.fillMaxWidth().consoleRing(focused, p.corner).background(p.surface, CardShape).clickable(interaction, null, role = Role.Button, onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        cover()
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(from, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1)
        }
        if (installed) Tag(stringResource(R.string.pcf_installed), color = p.installed, textColor = p.onInstalled)
    }
}

/** Search and settings, as square keys. */
@Composable
private fun LibraryKeys(ui: LibraryUi) {
    val p = LocalPalette.current
    val portrait = isPortrait()
    val context = LocalContext.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (ui.offline) Tag(stringResource(R.string.offline_badge), color = p.alert, textColor = p.onAlert)
        IconButton(onClick = ui.onSearch, modifier = Modifier.focusRing()) { Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.search)) }
        if (portrait) IconButton(onClick = LocalOpenAccounts.current, modifier = Modifier.focusRing()) {
            Icon(Icons.Filled.AccountCircle, contentDescription = stringResource(R.string.accounts_title), tint = if (accountExpired()) p.alert else p.text)
        }
        if (!portrait) IconButton(onClick = ui.onSettings, modifier = Modifier.focusRing()) {
            Icon(TuneIcon, contentDescription = stringResource(R.string.settings_title))
        }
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
            RailIcon(Icons.Filled.AccountCircle, stringResource(R.string.accounts_title), if (accountExpired()) 1 else 0, LocalOpenAccounts.current)
            RailIcon(PcIcon, stringResource(R.string.pc_title), 0, LocalOpenPc.current)
            RailIcon(DownloadIcon, stringResource(R.string.downloads_title), news, openDownloads)
        } else Column(Modifier.padding(vertical = 8.dp)) {
            RailLink(Icons.Filled.AccountCircle, stringResource(R.string.accounts_title), Modifier, if (accountExpired()) 1 else 0, LocalOpenAccounts.current)
            RailLink(PcIcon, stringResource(R.string.pc_title), Modifier, 0, LocalOpenPc.current)
            RailLink(DownloadIcon, stringResource(R.string.downloads_title), Modifier, news, openDownloads)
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
            if (id == OWNED && isPortrait()) IconButton(onClick = { openBatch(null) }, modifier = Modifier.focusRing()) { Icon(DownloadIcon, contentDescription = stringResource(R.string.shelf_batch)) }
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
                        latest, item, coverMark(ui, item), ui.isFavorite(item), focused && item == target, Modifier,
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
        Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) onFocused() }.consoleRing(ringed, p.corner).background(p.surface, CardShape)
            .clickable(interaction, null, role = Role.Button, onClick = open).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (item != null) PortCover(item.port, Modifier.width(56.dp)) else PcCover(pc!!.game, pc.info, Modifier.width(56.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.shelf_continue), style = MaterialTheme.typography.labelMedium, color = p.accentText)
            Text(name, style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Button(
            onClick = { if (fork != null) manager.play(item!!.port, fork) else if (pc?.installed == true) DeepLinks.startPc(pc.game.key) else open() },
            modifier = (if (focused) Modifier.focusRequester(ui.focusTarget) else Modifier).focusRing(),
        ) { Text(stringResource(if (plays) R.string.continue_play else R.string.continue_open)) }
    }
}

/** The ports with an update, and the one key that brings them all up to date. */
@Composable
private fun UpdateCard(ui: LibraryUi) {
    val p = LocalPalette.current
    val manager = rememberInstallManager()
    val waiting = ui.items.filter { ui.statuses[it.port.id] is PortStatus.UpdateAvailable }.take(3)
    Row(
        Modifier.fillMaxWidth().background(p.surface, CardShape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy((-18).dp)) { waiting.forEach { PortCover(it.port, Modifier.width(36.dp)) } }
        Text(
            if (ui.updatingAll) stringResource(R.string.updating_all) else pluralStringResource(R.plurals.update_card, ui.updates, ui.updates),
            Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = p.text,
        )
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
private fun KrakenCover(latest: State<LibraryUi>, item: PortItem, mark: CoverMark?, favorite: Boolean, target: Boolean, modifier: Modifier, onLong: (() -> Unit)? = null, onClick: (() -> Unit)? = null) {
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
            val tag = Modifier.align(Alignment.TopStart).padding(8.dp)
            when (mark) {
                CoverMark.SIGNATURE -> Tag(stringResource(R.string.status_signature_badge), tag, SignatureWarn, Color(0xFF2B1400))
                CoverMark.UPDATE -> Tag(stringResource(R.string.status_update), tag, p.alert, p.onAlert)
                CoverMark.INSTALLED -> Tag(stringResource(R.string.status_installed), tag, p.secondary, p.onSecondary)
                CoverMark.NEW -> Tag(stringResource(R.string.status_new), tag, p.accent, p.onAccent)
                null -> Unit
            }
            if (favorite) {
                // At the bottom: on a small cover the tag takes the top.
                Icon(Icons.Filled.Favorite, contentDescription = stringResource(R.string.favorite), tint = p.alert,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(p.surface, TagShape).padding(5.dp).size(16.dp))
            }
        }
        CoverName(item.port.title, if (unavailable) p.muted else p.text)
    }
}

/** A game's name under its cover, which stays free of it. */
@Composable
internal fun CoverName(name: String, color: Color = LocalPalette.current.text) =
    Text(name, Modifier.padding(horizontal = 2.dp), style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp, lineHeight = 18.sp), color = color, maxLines = 2, overflow = TextOverflow.Ellipsis)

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
    PortGroup.OVERVIEW -> R.string.section_overview
    PortGroup.FILES -> R.string.section_files
    PortGroup.SAVES -> R.string.section_saves
    PortGroup.MODS -> R.string.section_mods
    PortGroup.CONTROLS -> R.string.section_controls
    PortGroup.VERSIONS -> R.string.section_versions
    PortGroup.REPORTS -> R.string.section_reports
    PortGroup.IMAGES -> R.string.section_gallery
}

private fun groupIcon(group: PortGroup) = when (group) {
    PortGroup.FILES -> BoxIcon
    PortGroup.VERSIONS -> CodeIcon
    PortGroup.MODS -> ShelfIcon
    PortGroup.SAVES -> DownloadIcon
    PortGroup.CONTROLS -> TuneIcon
    else -> StarIcon
}

@Composable
private fun SectionPanel(section: PortTab, named: Boolean) {
    val p = LocalPalette.current
    KrakenPanel(Modifier.fillMaxWidth(), spacing = 4.dp) {
        if (named) {
            Text(section.title, style = MaterialTheme.typography.titleLarge, color = p.text)
            Spacer(Modifier.height(8.dp))
        }
        CompositionLocalProvider(LocalSourceChipsInHeader provides true, LocalRider provides true) { section.content() }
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
    val native = stringResource(R.string.version_native)
    val labels = listOf(native) + copies.map { stringResource(R.string.version_pc, storeName(it.source)) }
    KrakenTabs(labels, 0, { if (it > 0) open = copies[it - 1].key })
    val game = copies.firstOrNull { it.key == open } ?: return
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val openPcScreen = LocalOpenPc.current
    Dialog(onDismissRequest = { open = null }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        PcGamePage(
            game, infos[game.key],
            onTag = { open = null; openPcScreen() },
            versions = { KrakenTabs(labels, copies.indexOf(game) + 1, { open = copies.getOrNull(it - 1)?.key }) },
        ) { open = null }
    }
}

/** What the game is, and its numbers. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PortAbout(item: PortItem, portrait: Boolean) {
    val p = LocalPalette.current
    val port = item.port
    port.description?.let { KrakenPanel(Modifier.fillMaxWidth()) { Text(it, style = MaterialTheme.typography.bodyLarge, color = p.text) } }
    val stats = portStats(item)
    if (stats.isNotEmpty()) KrakenPanel(Modifier.fillMaxWidth()) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(if (portrait) 32.dp else 44.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            // The game's own files, beside the port's size.
            gameSize(port)?.let { size ->
                Column {
                    if (size.bytes == null) Box(Modifier.padding(vertical = 5.dp).width(92.dp).height(26.dp).shimmer())
                    else Text(sizeText(size.bytes), style = MaterialTheme.typography.headlineSmall, color = p.text, maxLines = 1)
                    Text(stringResource(R.string.stat_game_size, storeName(size.source)), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
            }
            stats.forEach { stat ->
                Column {
                    Text(stat.value, style = MaterialTheme.typography.headlineSmall, color = p.text, maxLines = 1)
                    Text(stat.label, style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
            }
        }
    }
}

/** One part of a game's options on its own screen, under the game's art. */
@Composable
private fun OptionScreen(port: Port, name: String, sections: List<PortTab>, onBack: () -> Unit) =
    ArtScreen(port.title, name, { PortBackdrop(port, it) }, onBack) {
        sections.forEach { SectionPanel(it, named = sections.size > 1 && it.title != name) }
    }

/** A screen of one game's options: its art on top, what it is about over the art. */
@Composable
internal fun ArtScreen(game: String, name: String, art: @Composable (Modifier) -> Unit, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(p.night).verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().height(170.dp)) {
                art(Modifier.matchParentSize())
                IconButton(onClick = onBack, modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)).padding(12.dp).focusRing(KeyShape)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                }
                Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 18.dp, vertical = 10.dp)) {
                    Text(game, style = MaterialTheme.typography.bodyMedium, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(name, style = MaterialTheme.typography.headlineSmall, color = p.text)
                }
            }
            Column(Modifier.widthIn(max = 720.dp).align(Alignment.CenterHorizontally).padding(18.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(18.dp), content = content)
        }
    }
}

/** A game's page: its art across the top, the cover over it, the actions beside, and tabs below. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun KrakenPortPage(item: PortItem, favorite: Boolean, onBack: () -> Unit, onFavorite: () -> Unit, onShare: () -> Unit) {
    val p = LocalPalette.current
    val port = item.port
    val portrait = isPortrait()
    val scroll = rememberScrollState()
    val sections = portTabs(item, galleryHeight = if (portrait) 150.dp else 220.dp)
    var picked by rememberSaveable(port.id) { mutableIntStateOf(0) }
    val tab = PageTab.entries[picked]
    // The option screen that is open over the page.
    var opened by rememberSaveable(port.id) { mutableStateOf<PortGroup?>(null) }

    // The page fades in while the cover flies from the library to its place here.
    val from = remember(port.id) { CoverFlight.from.takeIf { CoverFlight.portId == port.id && animationsOn() }.also { CoverFlight.from = null } }
    val arrive = remember(port.id) { Animatable(0f) }
    LaunchedEffect(port.id) { arrive.animateTo(1f, tween(360, easing = CubicBezierEasing(0.3f, 0.9f, 0.3f, 1f))) }
    val settle = Modifier.graphicsLayer { alpha = arrive.value; translationY = (1 - arrive.value) * 26.dp.toPx() }
    var place by remember(port.id) { mutableStateOf<Rect?>(null) }
    val flying = Modifier.graphicsLayer {
        val to = place
        if (from == null || to == null || to.width <= 0f) {
            alpha = arrive.value
        } else {
            val back = 1 - arrive.value
            transformOrigin = TransformOrigin(0f, 0f)
            scaleX = 1 + (from.width / to.width - 1) * back
            scaleY = scaleX
            translationX = (from.left - to.left) * back
            translationY = (from.top - to.top) * back
        }
    }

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
        Column(Modifier.fillMaxSize().onFocusChanged { focused = it.hasFocus }.verticalScroll(scroll).dpadScroll(scroll)) {
            val side = if (portrait) 18.dp else 36.dp
            // A phone on its side is hardly higher than the banner of a tablet.
            val low = !portrait && androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
            val banner = if (portrait) 230.dp else if (low) 110.dp else 200.dp
            val coverWidth = if (low) 150.dp else 224.dp
            Box {
                PortHero(port, Modifier.fillMaxWidth().height(banner).graphicsLayer { alpha = arrive.value }, Alignment.Center)
                Row(
                    Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)).padding(horizontal = side, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing(KeyShape)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                    Spacer(Modifier.weight(1f))
                    var choosing by rememberSaveable { mutableStateOf(false) }
                    if (portrait) IconButton(onClick = { choosing = true }, modifier = Modifier.focusRing(KeyShape)) { Icon(ShelfIcon, contentDescription = stringResource(R.string.action_collections)) }
                    else OutlinedButton(onClick = { choosing = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_collections)) }
                    if (choosing) CollectionsDialog(port.id) { choosing = false }
                    IconButton(onClick = onFavorite, modifier = Modifier.focusRing(KeyShape)) { Heart(favorite) }
                    IconButton(onClick = onShare, modifier = Modifier.focusRing(KeyShape)) { Icon(Icons.Filled.Share, contentDescription = stringResource(R.string.share_port)) }
                }
            }
            val facts: @Composable () -> Unit = {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!(port.isUtility && port.systems.isEmpty())) {
                        Tag(if (port.isEmulator) platformLabel(port) else platformName(port.platformOf(pickedFork(port))))
                    }
                    Tag(if (port.isPortBuilder || port.isUtility) typeName(port) else typeName(pickedFork(port).type ?: port.type))
                    port.genres.forEach { Tag(genreName(it)) }
                    owned(item).forEach { text ->
                        Tag(text, Modifier.focusRing().clickable { if (sections.any { it.group == PortGroup.FILES }) opened = PortGroup.FILES }, p.secondary, p.onSecondary)
                    }
                }
            }
            val title: @Composable () -> Unit = {
                Text(port.title, style = MaterialTheme.typography.displaySmall.copy(fontSize = if (portrait || low) 30.sp else 42.sp, lineHeight = if (portrait || low) 34.sp else 46.sp),
                    color = p.text, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (port.title != port.name) Text(stringResource(R.string.port_named, port.name), style = MaterialTheme.typography.bodyLarge, color = p.muted)
            }
            if (portrait) {
                Column(settle.padding(horizontal = side, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    title()
                    facts()
                    Versions(item.port)
                        CompositionLocalProvider(LocalRider provides true) { PortActions(item) }
                }
            } else {
                Row(Modifier.padding(horizontal = side), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    // Lifted over the banner without taking its space below.
                    Box(Modifier.width(coverWidth).height(if (low) 190.dp else 260.dp)) {
                        PortCover(
                            port,
                            // Taller than its place: it hangs from the top instead of being centred over it.
                            Modifier.offset(y = if (low) (-36).dp else (-76).dp).wrapContentHeight(Alignment.Top, unbounded = true).width(coverWidth)
                                .onGloballyPositioned { if (place == null) place = it.boundsInRoot() }
                                .then(flying)
                                .drawBehind {
                                    val o = 6.dp.toPx()
                                    drawRoundRect(p.night, androidx.compose.ui.geometry.Offset(-o, -o), androidx.compose.ui.geometry.Size(size.width + 2 * o, size.height + 2 * o),
                                        androidx.compose.ui.geometry.CornerRadius(p.corner.toPx() + o))
                                },
                        )
                    }
                    Column(settle.weight(1f).padding(top = 18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        facts()
                        title()
                        Versions(item.port)
                        CompositionLocalProvider(LocalRider provides true) { PortActions(item) }
                    }
                }
            }
            Column(settle.padding(horizontal = side).padding(top = if (portrait) 4.dp else 24.dp, bottom = 32.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                KrakenTabs(PageTab.entries.map { stringResource(it.label) }, picked, { picked = it })
                @Composable
                fun rows(list: List<PortGroup>) {
                    val there = list.filter { g -> sections.any { it.group == g } }
                    if (there.isNotEmpty()) LineGroup {
                        there.forEach { g ->
                            val inside = sections.filter { it.group == g }.map { it.title }
                            val name = stringResource(groupName(g))
                            GroupLine(name, inside.filter { it != name }.joinToString(" · ").ifEmpty { null }, { LineIcon(groupIcon(g)) }, onClick = { opened = g })
                        }
                    }
                }
                androidx.compose.animation.AnimatedContent(tab, label = "page", transitionSpec = {
                    androidx.compose.animation.fadeIn(tween(200)) togetherWith androidx.compose.animation.fadeOut(tween(90))
                }) { shown ->
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        when (shown) {
                            PageTab.PLAY -> rows(listOf(PortGroup.FILES, PortGroup.VERSIONS, PortGroup.MODS, PortGroup.SAVES, PortGroup.CONTROLS))
                            PageTab.GAME -> {
                                rows(listOf(PortGroup.REPORTS, PortGroup.IMAGES))
                                PortAbout(item, portrait)
                            }
                            PageTab.MORE -> {
                                var choosing by rememberSaveable { mutableStateOf(false) }
                                if (choosing) CollectionsDialog(port.id) { choosing = false }
                                LineGroup {
                                    GroupLine(stringResource(R.string.action_collections), null, { LineIcon(ShelfIcon) }, onClick = { choosing = true })
                                    GroupLine(stringResource(R.string.share_port), null, { LineIcon(Icons.Filled.Share) }, onClick = onShare)
                                }
                            }
                        }
                        // What belongs to no group stays on the page it was on.
                        if (shown == PageTab.GAME) sections.filter { it.group == PortGroup.OVERVIEW }.forEach { SectionPanel(it, named = true) }
                    }
                }
            }
        }
        opened?.let { g -> OptionScreen(port, stringResource(groupName(g)), sections.filter { it.group == g }) { opened = null } }
    }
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
        if (favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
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

/** Where else Activity leads. */
@Composable
private fun ActivityLinks(modifier: Modifier = Modifier) {
    val openStorage = LocalOpenStorage.current
    val openPc = LocalOpenPc.current
    LineGroup(modifier) {
        GroupLine(stringResource(R.string.storage_title), stringResource(R.string.activity_storage_hint), { LineIcon(BoxIcon) }, onClick = openStorage)
        GroupLine(stringResource(R.string.pc_title), stringResource(R.string.library_pc_hint), { LineIcon(PcIcon) }, onClick = openPc)
    }
}

/** What is downloading now and what has a new version, all in one place. */
@Composable
internal fun DownloadsScreen(state: CatalogState, onBack: () -> Unit, onOpen: (PortItem) -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val manager = rememberInstallManager()
    val items = (state as? CatalogState.Ready)?.let { it.items }.orEmpty()
    val byId = remember(items) { items.associateBy { it.port.id } }
    val revision by manager.revision.collectAsStateWithLifecycle()
    val phases by manager.phases.collectAsStateWithLifecycle()
    val files by app.gameDownloads.items.collectAsStateWithLifecycle()
    val updatingAll by manager.updatingAll.collectAsStateWithLifecycle()
    val pcGames = rememberPcGames()
    fun pcGame(key: String): PcGame? = if (key.startsWith(WindowsGames.PREFIX)) pcGames[key.removePrefix(WindowsGames.PREFIX)] else null
    val ports = remember(items) { items.map { it.port } }
    val updates = remember(ports, revision) { manager.pendingUpdates(ports) }
    val breaks = remember(ports, revision) { manager.signatureBreaks(ports) }
    val installing = phases.filterValues { it != InstallPhase.Idle }
    val copying = files.values.filter { it.status != GameDownloads.Status.Done }
    // What finished while this screen was open stays, with its tick.
    val seen = remember { mutableSetOf<String>() }
    copying.forEach { seen += it.key }
    val finished = files.values.filter { it.status == GameDownloads.Status.Done && it.key in seen }
    val waiting = updates.filter { it.port.id !in installing }
    val portrait = isPortrait()
    val side = if (portrait) 16.dp else 36.dp
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(Modifier.fillMaxSize().background(p.night).windowInsetsPadding(WindowInsets.safeDrawing)) {
        ScreenHeader(stringResource(R.string.activity_tab), Modifier.padding(horizontal = side, vertical = 8.dp), onBack = onBack.takeIf { !portrait }, focus = first) {
            if (waiting.size > 1 || updatingAll) Button(onClick = { manager.updateAll(ports) }, enabled = !updatingAll, modifier = Modifier.focusRing()) {
                if (updatingAll) {
                    CircularProgressIndicator(Modifier.size(22.dp), color = p.onAccent)
                    Spacer(Modifier.width(10.dp))
                }
                Text(if (updatingAll) stringResource(R.string.updating_all) else stringResource(R.string.update_all, waiting.size))
            }
        }
        if (installing.isEmpty() && copying.isEmpty() && finished.isEmpty() && waiting.isEmpty() && breaks.isEmpty()) {
            NothingHere(stringResource(R.string.downloads_none), Modifier.weight(1f))
            ActivityLinks(Modifier.padding(horizontal = side).padding(bottom = 16.dp))
            return@Column
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = side).padding(bottom = 26.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            if (installing.isNotEmpty() || copying.isNotEmpty() || finished.isNotEmpty()) KrakenPanel(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.downloads_now), style = MaterialTheme.typography.titleLarge, color = p.text)
                var n = 0
                installing.forEach { (id, phase) ->
                    if (n++ > 0) HorizontalDivider(color = p.raised, thickness = 2.dp)
                    val progress = when (phase) {
                        is InstallPhase.Downloading -> phase.progress
                        is InstallPhase.Paused -> phase.progress ?: 0f
                        else -> null
                    }
                    val text = when (phase) {
                        is InstallPhase.Downloading -> stringResource(R.string.phase_downloading)
                        is InstallPhase.Paused -> stringResource(R.string.phase_paused)
                        InstallPhase.Verifying -> stringResource(R.string.phase_verifying)
                        InstallPhase.Installing -> stringResource(R.string.phase_installing)
                        InstallPhase.AwaitingUser -> stringResource(R.string.phase_awaiting_user)
                        InstallPhase.NeedsPermission -> stringResource(R.string.needs_permission)
                        is InstallPhase.Failed -> errorText(phase.error)
                        else -> ""
                    }
                    val moving = phase is InstallPhase.Downloading || phase is InstallPhase.Paused || phase == InstallPhase.Verifying || phase == InstallPhase.Installing
                    DownloadLine(byId[id], manager.label(id), text, moving, progress, onOpen) {
                        when (phase) {
                            is InstallPhase.Downloading -> OutlinedButton(onClick = { manager.pause(id) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_pause)) }
                            is InstallPhase.Paused -> Button(onClick = { manager.resume(id) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_resume)) }
                            is InstallPhase.Failed -> OutlinedButton(onClick = { manager.dismiss(id) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.dismiss)) }
                            else -> Unit
                        }
                    }
                }
                copying.forEach { item ->
                    if (n++ > 0) HorizontalDivider(color = p.raised, thickness = 2.dp)
                    val key = item.key
                    val status = item.status
                    val (bytes, total) = when (status) {
                        is GameDownloads.Status.Running -> status.bytes to status.total
                        is GameDownloads.Status.Paused -> status.bytes to status.total
                        is GameDownloads.Status.Waiting -> status.bytes to status.total
                        is GameDownloads.Status.Zipping -> status.bytes to status.total
                        is GameDownloads.Status.Checking -> status.bytes to status.total
                        else -> 0L to null
                    }
                    val sizes = if (total != null && total > 0) Formatter.formatShortFileSize(context, bytes) + " / " + Formatter.formatShortFileSize(context, total) else ""
                    val text = listOf(when (status) {
                        is GameDownloads.Status.Paused -> stringResource(R.string.phase_paused)
                        is GameDownloads.Status.Waiting -> waitText(status.reason)
                        is GameDownloads.Status.Zipping -> stringResource(R.string.store_zipping)
                        is GameDownloads.Status.Checking -> stringResource(R.string.files_checking)
                        is GameDownloads.Status.Failed, is GameDownloads.Status.NoSpace -> stringResource(R.string.error_download)
                        else -> stringResource(if (pcGame(key) != null) R.string.phase_downloading else R.string.section_files)
                    }, if (status is GameDownloads.Status.Running) "" else sizes).filter { it.isNotEmpty() }.joinToString(", ")
                    val stopped = status is GameDownloads.Status.Failed || status is GameDownloads.Status.NoSpace
                    DownloadLine(byId[key.substringBefore('/')], item.label, text, !stopped, if (total != null && total > 0) bytes.toFloat() / total else null, onOpen, pcGame(key), status as? GameDownloads.Status.Running) {
                        when (status) {
                            is GameDownloads.Status.Paused, is GameDownloads.Status.Failed, is GameDownloads.Status.NoSpace ->
                                Button(onClick = { app.gameDownloads.resume(key) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_resume)) }
                            is GameDownloads.Status.Waiting ->
                                OutlinedButton(onClick = { app.gameDownloads.resume(key) }, modifier = Modifier.focusRing()) { Text(stringResource(waitNow(status.reason))) }
                            is GameDownloads.Status.Running, is GameDownloads.Status.Checking ->
                                OutlinedButton(onClick = { app.gameDownloads.pause(key) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_pause)) }
                            else -> Unit
                        }
                    }
                }
                finished.forEach { item ->
                    if (n++ > 0) HorizontalDivider(color = p.raised, thickness = 2.dp)
                    DownloadLine(byId[item.key.substringBefore('/')], item.label, if (pcGame(item.key) != null) stringResource(R.string.storage_pc) else stringResource(R.string.section_files), false, null, onOpen, pcGame(item.key)) { DoneMark() }
                }
            }
            if (waiting.isNotEmpty() || breaks.isNotEmpty()) KrakenPanel(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.downloads_updates), style = MaterialTheme.typography.titleLarge, color = p.text)
                var n = 0
                waiting.forEach { update ->
                    if (n++ > 0) HorizontalDivider(color = p.raised, thickness = 2.dp)
                    val old = manager.installedTag(update.port, update.fork)
                    val size = update.fork.release?.let { AbiChoice.assetFor(it, deviceAbis()).size }
                    val versions = listOfNotNull(old, update.fork.release?.tag).joinToString(" → ")
                    DownloadLine(byId[update.port.id], update.port.name, listOfNotNull(versions, size?.let { sizeText(it) }).joinToString(", "), false, null, onOpen) {
                        OutlinedButton(onClick = { manager.install(update.port, update.fork) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.section_update)) }
                    }
                }
                breaks.forEach { update ->
                    if (n++ > 0) HorizontalDivider(color = p.raised, thickness = 2.dp)
                    DownloadLine(byId[update.port.id], update.port.name, stringResource(R.string.status_signature_changed), false, null, onOpen) {
                        OutlinedButton(onClick = { byId[update.port.id]?.let(onOpen) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_details)) }
                    }
                }
            }
            ActivityLinks()
        }
    }
}

@Composable
private fun DownloadLine(item: PortItem?, name: String, text: String, bar: Boolean, progress: Float?, onOpen: (PortItem) -> Unit, pc: PcGame? = null, running: GameDownloads.Status.Running? = null, action: @Composable () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Row(
            Modifier.weight(1f).focusRing().clip(ChipShape).clickable(enabled = item != null) { item?.let(onOpen) },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (item != null) PortCover(item.port, Modifier.width(48.dp)) else if (pc != null) PcCover(pc, null, Modifier.width(48.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item?.port?.name ?: name, style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (text.isNotEmpty()) Text(text, style = MaterialTheme.typography.bodyMedium, color = p.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (bar) {
                    if (progress != null) ListBar({ progress }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
        }
        action()
    }
    if (running != null) PaceNumbers(running.bytes, running.total, running.pace, Modifier.fillMaxWidth().padding(bottom = 6.dp))
}

internal enum class PhoneTab { GAMES, DOWNLOADS, SETTINGS }

/** The bar at the bottom of a phone: a floating pill whose switch slides to the tab in use. */
@Composable
internal fun PhoneBar(current: PhoneTab, badge: Int, onPick: (PhoneTab) -> Unit) {
    val p = LocalPalette.current
    val at by animateFloatAsState(current.ordinal.toFloat(), tween(380, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)), label = "bar")
    Box(Modifier.fillMaxWidth().background(p.night).navigationBarsPadding().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 10.dp)) {
        Row(
            Modifier.fillMaxWidth().background(p.rail, CircleShape).border(1.dp, p.raisedEdge, CircleShape).padding(5.dp)
                .drawBehind {
                    val w = size.width / PhoneTab.entries.size
                    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w * (at + 1) else w * at
                    drawRoundRect(p.accent, Offset(x, 0f), Size(w, size.height), CornerRadius(size.height / 2))
                },
        ) {
            PhoneTab.entries.forEach { tab ->
                val picked = tab == current
                val (icon, label) = when (tab) {
                    PhoneTab.GAMES -> GridIcon to R.string.library_tab
                    PhoneTab.DOWNLOADS -> DownloadIcon to R.string.activity_tab
                    PhoneTab.SETTINGS -> TuneIcon to R.string.settings_title
                }
                val tint = if (picked) p.onAccent else p.muted
                Box(Modifier.weight(1f).heightIn(min = 46.dp).focusRing().clip(CircleShape)
                    .clickable(remember { MutableInteractionSource() }, null, role = Role.Tab) { onPick(tab) }) {
                    // Four tabs leave no room for an icon beside its word, so it sits on top.
                    Column(Modifier.align(Alignment.Center).padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
                        Text(stringResource(label), style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1)
                    }
                    if (badge > 0 && tab == PhoneTab.DOWNLOADS) {
                        Text("$badge", style = MaterialTheme.typography.labelSmall, color = p.onAlert,
                            modifier = Modifier.align(Alignment.TopEnd).background(p.alert, CircleShape).padding(horizontal = 5.dp))
                    }
                }
            }
        }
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
