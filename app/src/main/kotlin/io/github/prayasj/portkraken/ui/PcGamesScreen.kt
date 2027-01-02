package io.github.prayasj.portkraken.ui

import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.library.Shelves
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.GameInfo
import io.github.prayasj.portkraken.core.library.PcEntry
import io.github.prayasj.portkraken.core.library.PcFilter
import io.github.prayasj.portkraken.core.library.PcSort
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.sources.WindowsGames
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** Opens [PcGamesScreen], from the side rail. */
internal val LocalOpenPc = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * The player's Steam, GOG and Epic games that no port is for: installed whole from their store and
 * run by the Windows engine inside PortKraken.
 */
@Composable
internal fun PcGamesScreen(state: CatalogState, onBack: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val ready = state as? CatalogState.Ready
    val known by app.pcLibrary.known.collectAsStateWithLifecycle()
    val work by app.pcLibrary.work.collectAsStateWithLifecycle()
    val steam by app.steam.library.collectAsStateWithLifecycle()
    val family by app.steam.family.collectAsStateWithLifecycle()
    val gog by app.gog.library.collectAsStateWithLifecycle()
    val epic by app.epic.library.collectAsStateWithLifecycle()
    val amazon by app.amazon.library.collectAsStateWithLifecycle()
    val own by app.ownGames.games.collectAsStateWithLifecycle()
    val stores = connectedSources().filter { it in STORES } + if (own.isEmpty()) emptyList() else listOf(FileSource.OWN)
    LaunchedEffect(steam, gog, stores) { app.pcLibrary.refresh() }
    val onDevice by app.windowsGames.games.collectAsStateWithLifecycle()
    val games = remember(ready?.items, known, steam, gog, epic, amazon, stores, own, onDevice.keys) {
        if (ready == null) emptyList() else app.pcLibrary.withoutPort(ready.items.map { it.port }, known).filter { it.source in stores || it.key in onDevice } // An installed game can be played whatever its store says.
    }
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val looking by app.gameInfos.work.collectAsStateWithLifecycle()
    val sizing by app.gameInfos.sizing.collectAsStateWithLifecycle()
    LaunchedEffect(games.map { it.key }.hashCode()) {
        // Once the names kept of Steam's and GOG's games are read, so that all stores are asked together.
        if (games.isNotEmpty() && (known.isNotEmpty() || steam.isEmpty() && gog.isEmpty())) app.gameInfos.refresh(games)
    }
    LaunchedEffect(epic.size) { if (epic.isNotEmpty()) runCatching { app.epic.completeCovers() }.onFailure { if (it is CancellationException) throw it } }
    var filterText by rememberSaveable { mutableStateOf("") }
    val filter = remember(filterText) { PcFilter.decode(filterText) }
    val grid = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    // Another order or choice starts from its top, not where the first game shown before went.
    fun change(next: PcFilter) { filterText = next.encode(); scope.launch { grid.scrollToItem(0) } }
    var filtering by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    val begun by app.windowsGames.games.collectAsStateWithLifecycle()
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    // Whole ones only, as on a game's own page: not one still downloading, or whose download was cancelled.
    val here = remember(begun, games, downloads.mapValues { it.value.status == GameDownloads.Status.Done }) {
        games.filter { app.windowsGames.whole(it.key, downloads) }.map { it.key }.toSet()
    }
    val favorites by app.prefs.favorites.collectAsStateWithLifecycle()
    val lists by app.collections.all.collectAsStateWithLifecycle()
    val played by app.playLog.last.collectAsStateWithLifecycle()
    val entries = remember(games, infos, here, favorites, lists, family) {
        games.map { g -> PcEntry(g.key, g.title, g.source.id, g.key in here, infos[g.key], g.key in favorites, lists.filter { g.key in it.ports }.map { it.id }.toSet(),
            g.source == FileSource.STEAM && g.id.toIntOrNull() in family) }
    }
    val byKey = remember(games) { games.associateBy { it.key } }
    val shown = remember(entries, filter, query, byKey) {
        val found = filter.apply(if (query.isBlank()) entries else entries.filter { it.title.contains(query.trim(), ignoreCase = true) })
        found.mapNotNull { byKey[it.key] }
    }
    var openKey by rememberSaveable { mutableStateOf<String?>(null) }
    val asked by DeepLinks.pcGame.collectAsStateWithLifecycle()
    val askedPage by DeepLinks.pcPage.collectAsStateWithLifecycle()
    LaunchedEffect(askedPage, byKey) { askedPage?.takeIf { it in byKey }?.let { openKey = it; DeepLinks.consumePcPage() } }
    val added by app.ownGames.added.collectAsStateWithLifecycle()
    LaunchedEffect(added, byKey) { added?.takeIf { it in byKey }?.let { openKey = it; app.ownGames.seen() } }
    var adding by rememberSaveable { mutableStateOf(false) }
    if (adding) AddOwnGameDialog { adding = false }
    // Once the lists are read. The page takes it from here, and starts the game when it is whole.
    LaunchedEffect(asked, byKey) { asked?.takeIf { it in byKey }?.let { openKey = it } }
    openKey?.let(byKey::get)?.let { game ->
        PcGamePage(game, infos[game.key], onTag = { tag -> openKey = null; query = ""; change(PcFilter(with = setOf(tag), sort = PcSort.POPULAR)) }) { openKey = null; DeepLinks.consumePc() }
        return
    }

    val free = rememberFreeGames()
    // Its notification only wants this list.
    LaunchedEffect(asked) { if (asked == "free") DeepLinks.consumePc() }
    val side = if (isPortrait()) 16.dp else 36.dp
    Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(
        GridCells.Adaptive(if (isPortrait()) 104.dp else 150.dp),
        Modifier.fillMaxSize().background(p.night).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
        state = grid,
        contentPadding = PaddingValues(start = side, end = side, top = 8.dp, bottom = 40.dp + LocalBarRoom.current),
        horizontalArrangement = Arrangement.spacedBy(if (isPortrait()) 12.dp else 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "top", span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                ScreenHeader(
                    stringResource(R.string.pc_title), subtitle = if (games.isEmpty()) stringResource(R.string.pc_intro) else pluralStringResource(R.plurals.pc_count, games.size, games.size),
                    onBack = onBack.takeIf { !isPortrait() },
                ) {
                    if (isPortrait()) IconButton(onClick = { adding = true }, modifier = Modifier.focusRing(KeyShape)) { Icon(MingIcons.Add, contentDescription = stringResource(R.string.own_add)) }
                    else OutlinedButton(onClick = { adding = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.own_add)) }
                    if (games.isNotEmpty() && !searching) IconButton(onClick = { searching = true }, modifier = Modifier.focusRing(KeyShape)) {
                        Icon(MingIcons.Search, contentDescription = stringResource(R.string.search))
                    }
                    if (games.isNotEmpty() && isPortrait()) IconButton(onClick = { filtering = true }, modifier = Modifier.focusRing(KeyShape)) {
                        Icon(HugeIcons.Filter, contentDescription = stringResource(R.string.pcf_button), tint = if (filter.count > 0) p.accentText else p.text)
                    } else if (games.isNotEmpty()) OutlinedButton(onClick = { filtering = true }, modifier = Modifier.focusRing()) {
                        Icon(HugeIcons.Filter, contentDescription = null)
                        Text(if (filter.count == 0) stringResource(R.string.pcf_button) else stringResource(R.string.pcf_button_on, filter.count), Modifier.padding(start = 8.dp))
                    }
                }
                if (searching) SearchField(query, { query = it }, { query = ""; searching = false }, {}, Modifier.fillMaxWidth())
                EngineCard()
                AddingOwnGame()
                val chips = rememberScrollState()
                if (games.isNotEmpty()) Row(Modifier.fadeEnds(chips).horizontalScroll(chips), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (stores.size > 1) {
                        PickChip(stringResource(R.string.pc_all), filter.stores.isEmpty()) { change(filter.copy(stores = emptySet())) }
                        stores.forEach { s -> PickChip(storeName(s), filter.stores == setOf(s.id)) { change(filter.copy(stores = setOf(s.id))) } }
                    }
                    if (here.isNotEmpty()) PickChip(stringResource(R.string.pcf_installed), filter.installed) { change(filter.copy(installed = !filter.installed)) }
                    // Only where a family shares something.
                    if (filter.family != null || entries.any { it.family }) {
                        PickChip(stringResource(R.string.pcf_yours), filter.family == false) { change(filter.copy(family = false.takeIf { filter.family != false })) }
                        PickChip(stringResource(R.string.pcf_family), filter.family == true) { change(filter.copy(family = true.takeIf { filter.family != true })) }
                    }
                    if (entries.any { it.favorite }) PickChip(stringResource(R.string.pcl_favorites), filter.favorites) { change(filter.copy(favorites = !filter.favorites)) }
                    lists.filter { l -> entries.any { l.id in it.lists } }.forEach { l -> PickChip(l.name, filter.list == l.id) { change(filter.copy(list = if (filter.list == l.id) "" else l.id)) } }
                    val top = remember(entries) { PcFilter.genres(entries).take(8).map { it.first } }
                    (filter.with.toList() + top).distinct().forEach { name ->
                        PickChip(name, name in filter.with) { change(filter.copy(with = if (name in filter.with) filter.with - name else filter.with + name, without = filter.without - name)) }
                    }
                }
                if (filter.count > 0 || filter.sort != PcSort.NAME || query.isNotBlank()) Text(
                    pluralStringResource(R.plurals.pcf_shown, shown.size, shown.size, stringResource(sortName(filter.sort))),
                    style = MaterialTheme.typography.bodyMedium, color = p.muted,
                )
                looking?.let { w -> if (work == null) ShortWait(stringResource(R.string.pcf_reading, w.done, w.total)) }
                if (sizing > 0 && looking == null && work == null && (filter.sizes.isNotEmpty() || filter.sort == PcSort.SMALLEST || filter.sort == PcSort.BIGGEST))
                    ShortWait(stringResource(R.string.pcf_sizing))
                work?.let { w ->
                    if (w.failed) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.pc_failed), style = MaterialTheme.typography.bodyMedium, color = p.muted, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { app.pcLibrary.refresh() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.retry)) }
                    } else if (games.isNotEmpty()) ShortWait(stringResource(R.string.pc_looking, w.done, w.total))
                }
            }
        }
        if (games.isEmpty()) item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
            val w = work
            val openAccounts = LocalOpenAccounts.current
            val modifier = Modifier.fillMaxWidth().padding(top = 30.dp)
            when {
                stores.isEmpty() && games.isEmpty() -> KrakenState(KrakenMood.SLEEP, stringResource(R.string.gp_empty_title), stringResource(R.string.pc_connect), modifier, scroll = false) {
                    OutlinedButton(onClick = { adding = true }, modifier = Modifier.weight(1f).focusRing()) { Text(stringResource(R.string.own_add), maxLines = 1) }
                    Button(onClick = openAccounts, modifier = Modifier.weight(1f).focusRing()) { Text(stringResource(R.string.gp_connect), maxLines = 1) }
                }
                w != null && !w.failed -> KrakenState(KrakenMood.WAVE, stringResource(R.string.gp_loading), stringResource(R.string.pc_looking, w.done, w.total), modifier, scroll = false)
                ready == null -> KrakenState(KrakenMood.WAVE, stringResource(R.string.gp_loading), stringResource(R.string.one_moment), modifier, scroll = false)
                w == null -> KrakenState(KrakenMood.SLEEP, stringResource(R.string.gp_empty_title), stringResource(R.string.pc_none), modifier, scroll = false)
            }
        }
        if (games.isNotEmpty() && shown.isEmpty()) item(key = "nothing", span = { GridItemSpan(maxLineSpan) }) {
            KrakenState(
                KrakenMood.SLEEP, stringResource(R.string.gp_empty_title), stringResource(R.string.pc_no_match), Modifier.fillMaxWidth(), scroll = false,
                actions = if (filter.count > 0) {
                    { Button(onClick = { change(PcFilter(sort = filter.sort)) }, modifier = Modifier.weight(1f).focusRing()) { Text(stringResource(R.string.pcf_clear)) } }
                } else null,
            )
        }
        if (free.isNotEmpty() && filter == PcFilter(sort = filter.sort) && query.isBlank()) item(key = "free", span = { GridItemSpan(maxLineSpan) }) { FreeGamesRow(free) }
        // Goes on with a game in one press; only over the whole list.
        val last = if (filter == PcFilter(sort = filter.sort) && query.isBlank()) Shelves.recent(played, here).mapNotNull(byKey::get) else emptyList()
        if (last.isNotEmpty()) item(key = "continue", span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                PartTitle(stringResource(R.string.pcl_continue), last.size)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    last.forEach { g -> PcShelfCover(ShelfGame.OfPc(g, infos[g.key], true), start = true, Modifier.width(if (isPortrait()) 104.dp else 132.dp)) }
                }
            }
        }
        // What is on the device has its own part at the top, in the order chosen.
        val (mine, rest) = shown.partition { it.key in here }
        if (mine.isNotEmpty()) item(key = "mine", span = { GridItemSpan(maxLineSpan) }) { PartTitle(stringResource(R.string.pcf_installed), mine.size) }
        items(mine, key = { it.key }, contentType = { "game" }) { g -> GameTile(g, infos[g.key], filter.sort, true, Modifier.animateItem()) { openKey = g.key } }
        if (mine.isNotEmpty() && rest.isNotEmpty()) item(key = "rest", span = { GridItemSpan(maxLineSpan) }) { PartTitle(stringResource(R.string.pc_rest), rest.size) }
        items(rest, key = { it.key }, contentType = { "game" }) { g -> GameTile(g, infos[g.key], filter.sort, false, Modifier.animateItem()) { openKey = g.key } }
    }
    if (filtering) PcFilterPanel(filter, entries, stores, ::change) { filtering = false }
    }
}

/** The engine on its way in, or what went wrong with it; nothing once it is ready. */
@Composable
internal fun EngineCard() {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val engine by app.windowsGames.engine.collectAsStateWithLifecycle()
    val support by app.windowsGames.support.collectAsStateWithLifecycle()
    val part by app.windowsGames.enginePart.collectAsStateWithLifecycle()
    if (support == WindowsGames.Support.OLD_ANDROID || support == WindowsGames.Support.OTHER_CHIP) {
        Column(Modifier.fillMaxWidth().background(p.surface, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.pc_no_title), style = MaterialTheme.typography.titleMedium, color = p.text)
            Text(stringResource(if (support == WindowsGames.Support.OLD_ANDROID) R.string.pc_no_android else R.string.pc_no_chip), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        }
        return
    }
    if (engine == WindowsGames.Engine.READY || engine == WindowsGames.Engine.MISSING) return
    Column(Modifier.fillMaxWidth().background(p.surface, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.pc_engine), style = MaterialTheme.typography.titleMedium, color = p.text)
        when {
            engine == WindowsGames.Engine.GETTING -> {
                Text(stringResource(R.string.pc_engine_getting), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                LinearProgressIndicator({ part }, Modifier.fillMaxWidth())
            }
            engine == WindowsGames.Engine.UNPACKING -> ShortWait(stringResource(R.string.pc_engine_unpacking))
            engine == WindowsGames.Engine.FAILED -> {
                Text(stringResource(R.string.pc_engine_failed), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                OutlinedButton(onClick = { app.windowsGames.getEngine() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.retry)) }
            }
        }
    }
}

/** Every PC game of the stores by its key, for the screens that show some of them. */
@Composable
internal fun rememberPcGames(): Map<String, PcGame> {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    LaunchedEffect(Unit) { app.pcLibrary.refresh() }
    val known by app.pcLibrary.known.collectAsStateWithLifecycle()
    val epic by app.epic.library.collectAsStateWithLifecycle()
    val amazon by app.amazon.library.collectAsStateWithLifecycle()
    val own by app.ownGames.games.collectAsStateWithLifecycle()
    val onDevice by app.windowsGames.games.collectAsStateWithLifecycle()
    return remember(known, epic, amazon, own, onDevice.keys) { app.pcLibrary.withoutPort(emptyList(), known).associateBy { it.key } }
}

/** The PC games of the connected stores that have no port: the library shows them among the ports. */
@Composable
internal fun rememberLibraryPc(ports: List<Port>): List<PcGame> {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val known by app.pcLibrary.known.collectAsStateWithLifecycle()
    val steam by app.steam.library.collectAsStateWithLifecycle()
    val gog by app.gog.library.collectAsStateWithLifecycle()
    val epic by app.epic.library.collectAsStateWithLifecycle()
    val amazon by app.amazon.library.collectAsStateWithLifecycle()
    val own by app.ownGames.games.collectAsStateWithLifecycle()
    val onDevice by app.windowsGames.games.collectAsStateWithLifecycle()
    val stores = connectedSources().filter { it in STORES } + if (own.isEmpty()) emptyList() else listOf(FileSource.OWN)
    LaunchedEffect(steam, gog, stores) { app.pcLibrary.refresh() }
    return remember(ports, known, steam, gog, epic, amazon, stores, own, onDevice.keys) {
        app.pcLibrary.withoutPort(ports, known).filter { it.source in stores || it.key in onDevice }.sortedBy { it.title.lowercase() }
    }
}

/** The addresses of a game's cover; the one it has on Steam when its store has none. */
internal fun coversOf(game: PcGame, info: GameInfo?): List<String> {
    val found = listOfNotNull(info?.cover?.ifEmpty { null }, info?.steam?.takeIf { it != 0 && !game.waiting }?.let { "https://shared.steamstatic.com/store_item_assets/steam/apps/$it/library_600x900.jpg" })
    // Amazon's own pictures aren't shaped like a cover: they are for a game no other store knows.
    return if (game.source == FileSource.AMAZON) found + game.covers else game.covers.ifEmpty { found }
}

/** A game's cover: a light runs over it while it is asked for or loads; its name stays when there is none. */
@Composable
internal fun PcCover(game: PcGame, info: GameInfo?, modifier: Modifier) {
    val p = LocalPalette.current
    val covers = remember(game.covers, info?.steam, info?.cover) { coversOf(game, info) }
    var here by remember(game.key) { mutableStateOf(false) }
    Box(modifier.aspectRatio(2f / 3f).clip(CoverShape).background(p.surface)) {
        if (game.waiting && covers.isEmpty()) Box(Modifier.matchParentSize().shimmer(CoverShape))
        FallbackImage(covers, Modifier.matchParentSize(), contentDescription = game.title, waiting = CoverShape) { here = it }
        // The name is under the cover or beside it: here only its first letter.
        if (!here) Text(game.title.take(1).uppercase(), style = MaterialTheme.typography.displaySmall, color = p.muted.copy(alpha = 0.4f), modifier = Modifier.align(Alignment.Center))
    }
}

@Composable
private fun PartTitle(text: String, count: Int) {
    val p = LocalPalette.current
    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, color = p.text)
        Text("$count", style = MaterialTheme.typography.titleMedium, color = p.muted)
    }
}

@Composable
internal fun GameTile(game: PcGame, info: GameInfo?, sort: PcSort, installed: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(modifier.clickable(interaction, null, role = Role.Button, onClick = onClick), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    // The band at the foot is cut to the cover's corners along with the art.
    Box(Modifier.consoleRing(focused, p.corner).clip(CoverShape)) {
        PcCover(game, info, Modifier.fillMaxWidth())
        if (installed) InstalledBand()
        // What the list is sorted by.
        val fact = info?.let {
            when (sort) {
                PcSort.NAME -> null
                PcSort.SCORE, PcSort.POPULAR -> if (it.reviews >= PcFilter.ENOUGH_REVIEWS) "${it.score}%" else null
                PcSort.NEWEST, PcSort.OLDEST -> if (it.released > 0) "${PcFilter.yearOf(it.released)}" else null
                PcSort.SMALLEST, PcSort.BIGGEST -> pcSize(it)
            }
        }
        if (fact != null) Text(fact, style = MaterialTheme.typography.labelLarge, color = Color.White,
            modifier = Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color.Black.copy(alpha = 0.72f), TagShape).padding(horizontal = 8.dp, vertical = 4.dp))
    }
    CoverName(game.title)
    sourceIcon(paneOf(game.source))?.let { Icon(it, contentDescription = storeName(game.source), tint = p.muted, modifier = Modifier.size(13.dp)) }
    }
}

/** A game's size; "~" when it is that of the same game in another store. */
internal fun pcSize(info: GameInfo): String? = if (info.bytes > 0) (if (info.roughSize) "~" else "") + sizeText(info.bytes) else null

private val STORES = listOf(FileSource.STEAM, FileSource.GOG, FileSource.EPIC, FileSource.AMAZON)

internal fun paneOf(source: FileSource) = when (source) {
    FileSource.STEAM -> SourcePane.STEAM
    FileSource.EPIC -> SourcePane.EPIC
    FileSource.AMAZON -> SourcePane.AMAZON
    FileSource.OWN -> SourcePane.GAMES
    else -> SourcePane.GOG
}
