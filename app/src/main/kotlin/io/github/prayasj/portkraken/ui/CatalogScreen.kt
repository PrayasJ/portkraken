package io.github.prayasj.portkraken.ui

import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import io.github.prayasj.portkraken.core.library.Shelves
import io.github.prayasj.portkraken.ui.theme.OnSecondary
import io.github.prayasj.portkraken.ui.theme.OnAccent
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.size
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.sources.LibraryFilters
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.catalog.NewPorts
import io.github.prayasj.portkraken.core.catalog.Genres
import io.github.prayasj.portkraken.core.library.PcEntry
import io.github.prayasj.portkraken.core.library.PcFilter
import io.github.prayasj.portkraken.core.library.PcSort
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.core.catalog.PortSearch
import io.github.prayasj.portkraken.core.install.PortStatus
import io.github.prayasj.portkraken.ui.theme.Accent
import io.github.prayasj.portkraken.ui.theme.Night
import io.github.prayasj.portkraken.ui.theme.LocalAppStyle
import io.github.prayasj.portkraken.data.AppStyle
import kotlinx.coroutines.launch

private val TopBarHeight = 56.dp
private const val FocusScale = 1.12f

internal enum class Filter(val label: Int) {
    ALL(R.string.filter_all),
    NEW(R.string.filter_new),
    COMPATIBLE(R.string.filter_compatible),
    INSTALLED(R.string.filter_installed),
    FAVORITES(R.string.filter_favorites),
    DUAL_SCREEN(R.string.filter_dual_screen),
    /** Versions whose author says they run well on Mali GPUs (MediaTek, Tensor...). */
    MALI(R.string.filter_mali),
    /** "You have it": ports whose game the player surely has in an account or source (see SourceMatches). */
    HAVE(R.string.filter_have),
    /** "Ready to play": the port installed and its files downloaded or prepared. */
    READY(R.string.filter_ready),
}

@Composable
fun CatalogScreen(
    state: CatalogState,
    onRetry: () -> Unit,
    onOpen: (PortItem) -> Unit,
    onDiagnostics: () -> Unit,
    onSettings: () -> Unit,
    /** Whether the settings are showing over the library. */
    settingsOpen: Boolean = false,
) {
    when (state) {
        is CatalogState.Ready -> Library(state, onOpen, onDiagnostics, onSettings, settingsOpen)
        else -> if (isConsole) LibraryWait(state, onRetry, onDiagnostics) else CatalogWait(state, onRetry, onDiagnostics, onSettings)
    }
}

/** The catalog on its way, or why it did not arrive, under the library's bar. */
@Composable
private fun LibraryWait(state: CatalogState, onRetry: () -> Unit, onDiagnostics: () -> Unit) {
    LibraryStateScreen { modifier ->
        if (state is CatalogState.Failed) {
            val message = when (state.reason) {
                CatalogState.Reason.NETWORK -> R.string.error_network
                CatalogState.Reason.NEWER_CATALOG -> R.string.error_newer_catalog
            }
            KrakenState(KrakenMood.BAD, stringResource(R.string.gp_error), stringResource(message), modifier) {
                OutlinedButton(onClick = onDiagnostics, modifier = Modifier.weight(1f).focusRing()) { Text(stringResource(R.string.gp_diagnostics), maxLines = 1) }
                Button(onClick = onRetry, modifier = Modifier.weight(1f).focusRing()) { Text(stringResource(R.string.retry), maxLines = 1) }
            }
        } else KrakenState(KrakenMood.WAVE, stringResource(R.string.gp_loading), stringResource(R.string.one_moment), modifier)
    }
}

/** The catalog on its way, or why it did not arrive. */
@Composable
private fun CatalogWait(state: CatalogState, onRetry: () -> Unit, onDiagnostics: () -> Unit, onSettings: () -> Unit) {
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            TopBar(filter = null, onFilter = {}, offline = false, onDiagnostics = onDiagnostics, onSettings = onSettings)
            Column(
                Modifier.align(Alignment.Center).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (state is CatalogState.Failed) {
                    val message = when (state.reason) {
                        CatalogState.Reason.NETWORK -> R.string.error_network
                        CatalogState.Reason.NEWER_CATALOG -> R.string.error_newer_catalog
                    }
                    if (isConsole) {
                        KrakenWait(null, bar = false, pose = ::searching)
                        Spacer(Modifier.height(20.dp))
                    }
                    Text(stringResource(message), textAlign = TextAlign.Center)
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
                } else {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.loading))
                }
            }
        }
}

/**
 * The library: the selected port's art fills the background, its details sit beside or above
 * a grid of covers. Built for a gamepad: the D-pad moves between covers, A opens one, L1/R1
 * switch between All, New (the ports added on the latest day that added any),
 * Compatible, Installed and Favourites, L2/R2 between original platforms,
 * Y marks the selected port as a favourite, X opens the search and Select changes the order
 * (game name, recently added, recently updated, best rated). Compatible ports come first in
 * every order.
 */
@Composable
private fun Library(
    state: CatalogState.Ready,
    onOpen: (PortItem) -> Unit,
    onDiagnostics: () -> Unit,
    onSettings: () -> Unit,
    settingsOpen: Boolean,
) {
    val manager = rememberInstallManager()
    val prefs = rememberUserPrefs()
    val favorites by prefs.favorites.collectAsStateWithLifecycle()
    val sort by prefs.sort.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val nextSort: () -> Unit = {
        val next = sort.next()
        prefs.setSort(next)
        android.widget.Toast.makeText(
            context,
            context.getString(R.string.sort_toast, context.getString(next.label)),
            android.widget.Toast.LENGTH_SHORT,
        ).show()
    }
    val updatingAll by manager.updatingAll.collectAsStateWithLifecycle()
    val revision by manager.revision.collectAsStateWithLifecycle()
    LifecycleResumeEffect(manager) {
        manager.refresh()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.items) { manager.recoverRecords(state.items.map { it.port }) }
    LaunchedEffect(state.items, revision) { manager.look(state.items.map { it.port }) }
    val overview by manager.overview.collectAsStateWithLifecycle()
    val statuses = overview.statuses
    val updates = overview.updates
    val signatureBreaks = overview.breaks
    val signatureChanges = remember(signatureBreaks) { signatureBreaks.map { it.port.id }.toSet() }
    val newIds = remember(state.items) { NewPorts.latestBatch(state.items.map { it.port }) }
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    val gameNativeState by app.localFolder.state.collectAsStateWithLifecycle()
    val gameNativeFolder by app.prefs.gameNativeTree.collectAsStateWithLifecycle()
    LaunchedEffect(state.items, gameNativeState) { app.sourceMatches.updateGameNative(state.items.map { it.port }, gameNativeState) }
    val steamGames by app.steam.library.collectAsStateWithLifecycle()
    val steamLogin by app.steam.login.collectAsStateWithLifecycle()
    LaunchedEffect(state.items, steamGames) { app.sourceMatches.updateSteam(state.items.map { it.port }, steamGames) }
    val gogGames by app.gog.library.collectAsStateWithLifecycle()
    val gogLogin by app.gog.login.collectAsStateWithLifecycle()
    LaunchedEffect(state.items, gogGames) { app.sourceMatches.updateGog(state.items.map { it.port }, gogGames) }
    val epicGames by app.epic.library.collectAsStateWithLifecycle()
    val epicLogin by app.epic.login.collectAsStateWithLifecycle()
    val epicChoices by app.epic.choices.collectAsStateWithLifecycle()
    LaunchedEffect(state.items, epicGames, epicChoices) { app.sourceMatches.updateEpic(state.items.map { it.port }, epicChoices, app.epic::owned) }
    val readyIds by app.sourceMatches.ready.collectAsStateWithLifecycle()
    val bySource by app.sourceMatches.sources.collectAsStateWithLifecycle()
    val readyMarks by app.filesReady.ids.collectAsStateWithLifecycle()
    // Only which ones are done: their progress moves four times a second.
    val gameFiles by remember(app) {
        app.gameDownloads.items.map { all ->
            all.values.filter { it.status == io.github.prayasj.portkraken.sources.GameDownloads.Status.Done }.map { it.key.substringBefore('/') }.toSet()
        }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(emptySet())
    val filesReady = remember(readyMarks, gameFiles) { readyMarks + gameFiles }
    val installedIds = remember(statuses) { statuses.filterValues { it != PortStatus.NotInstalled }.keys }

    var picksText by rememberSaveable { mutableStateOf("") }
    val picks = remember(picksText) { LibraryPicks.decode(picksText) }
    fun change(next: LibraryPicks) { picksText = next.encode() }
    val filter = picks.only.firstOrNull() ?: Filter.ALL
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    var suggesting by rememberSaveable { mutableStateOf(false) }
    if (suggesting) {
        SuggestPortDialog(state.items.map { it.port }, initialGame = query.trim(), onDismiss = { suggesting = false })
    }
    if (searching) {
        BackHandler {
            query = ""
            searching = false
        }
    }
    val inFilter: (PortItem, Filter) -> Boolean = { item, f ->
        when (f) {
            Filter.ALL -> true
            Filter.NEW -> item.port.id in newIds
            Filter.COMPATIBLE -> item.compatible && item.port.recommendedFork != null
            Filter.INSTALLED -> item.port.id in installedIds
            Filter.FAVORITES -> item.port.id in favorites
            Filter.DUAL_SCREEN -> item.port.dualScreen
            Filter.MALI -> item.port.maliGood
            Filter.HAVE -> LibraryFilters.have(item.port.id, bySource)
            Filter.READY -> LibraryFilters.readyToPlay(item.port.id, installedIds, filesReady)
        }
    }
    // Compatible ports first, then the chosen order (the sort is stable).
    val sorted = remember(state.items, sort) { sort.sort(state.items) { it.port }.sortedBy { !it.compatible } }
    val names = remember(state.items) { PortSearch.Names() }
    val collections by app.collections.all.collectAsStateWithLifecycle()
    val listed = remember(collections, picks.pc.list) { collections.firstOrNull { it.id == picks.pc.list }?.ports.orEmpty().toSet() }
    val genreNames = Genres.ALL.associateWith { genreName(it) }
    val searched = remember(sorted, picks, query, installedIds, favorites, newIds, bySource, filesReady, listed) {
        val search = PortSearch.Query(query)
        sorted.filter { item ->
            picks.only.all { inFilter(item, it) } && search.matches(item.port, names) &&
                picks.accepts(item.port, bySource[picks.store].orEmpty(), genreNames, listed)
        }
    }
    // Platforms of the current list, the most common first and "other" last.
    // A port counts once under each platform its versions come from.
    val platforms = remember(searched) {
        searched.flatMap { it.port.platforms }.groupingBy { it }.eachCount().entries
            .sortedWith(compareBy({ it.key == "other" }, { -it.value }))
            .map { it.key to it.value }
    }
    val activePlatform = picks.platforms.singleOrNull()
    val visible = remember(searched, picks.platforms) { searched.filter { item -> picks.platforms.isEmpty() || item.port.platforms.any { it in picks.platforms } } }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    // A new order starts at the top of the list (with Select, the sort button or Settings);
    // staying on the same port could jump from the start to the end of the list.
    var sortShown by rememberSaveable { mutableStateOf(sort.id) }
    if (sortShown != sort.id) {
        sortShown = sort.id
        selectedId = null
    }
    val selected = visible.firstOrNull { it.port.id == selectedId } ?: visible.firstOrNull()
    val secondScreen = rememberSecondScreen()
    // With a second screen showing the selected port, the layouts leave out their own details.
    val secondShowing by secondScreen.showing.collectAsStateWithLifecycle()
    LaunchedEffect(selected) { secondScreen.select(selected) }
    val focusTarget = remember { FocusRequester() }
    // Changing the style in the settings rebuilds the library under them, so the button that
    // opened them is gone and nothing has focus when they close: the gamepad buttons (Select,
    // Y, X...) then reach nothing until the D-pad moves. Give focus back to the selected port.
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(settingsOpen) {
        if (settingsOpen) {
            wasOpen = true
        } else if (wasOpen) {
            wasOpen = false
            withFrameNanos { }
            runCatching { focusTarget.requestFocus() }
        }
    }
    val hasDual = remember(state.items) { state.items.any { it.port.dualScreen } }
    val hasMali = remember(state.items) { state.items.any { it.port.maliGood } }
    val filters = availableFilters(hasNew = newIds.isNotEmpty(), hasDual = hasDual, hasMali = hasMali, hasSources = gameNativeFolder != null || steamLogin != null || gogLogin != null || epicLogin != null || readyIds.isNotEmpty())

    val played by app.playLog.last.collectAsStateWithLifecycle()
    val plain = picks.none && !searching
    val byPort = remember(state.items) { state.items.associateBy { it.port.id } }
    val recent = remember(byPort, played, installedIds) { Shelves.recent(played, installedIds).mapNotNull(byPort::get) }
    val ownedGames = remember(sorted, bySource, installedIds) {
        Shelves.owned(sorted.filter { it.compatible && it.port.recommendedFork != null }.map { it.port.id }, { LibraryFilters.have(it, bySource) }, installedIds).mapNotNull(byPort::get)
    }

    // The compatible game most players say runs well, among those that have pictures.
    val praised = remember(state.items) {
        state.items.filter { it.compatible && it.port.recommendedFork != null && it.port.art?.hero != null }
            .maxByOrNull { item -> item.port.recommendedFork!!.reports.sumOf { it.great + it.playable } }
    }

    val inviteAccounts by prefs.accountsInvite.collectAsStateWithLifecycle()
    // PC games are only looked at when one was played or is in a collection: their keys have the store's name in front.
    val pcGames = if (played.keys.any { ':' in it } || collections.any { c -> c.ports.any { ':' in it } }) rememberPcGames() else emptyMap()
    val pcInfos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val pcHere by app.windowsGames.games.collectAsStateWithLifecycle()
    val pcJobs by app.gameDownloads.items.collectAsStateWithLifecycle()
    val pcWhole = remember(pcHere, pcJobs.mapValues { it.value.status == io.github.prayasj.portkraken.sources.GameDownloads.Status.Done }) { pcHere.keys.filterTo(HashSet()) { app.windowsGames.whole(it, pcJobs) } }
    fun shelved(id: String): ShelfGame? = byPort[id]?.let { ShelfGame.OfPort(it) } ?: pcGames[id]?.let { ShelfGame.OfPc(it, pcInfos[id], id in pcWhole) }
    val goOn = remember(byPort, played, installedIds, pcGames, pcInfos, pcWhole) { Shelves.recent(played, installedIds + pcWhole.filter { it in pcGames }).mapNotNull(::shelved) }
    val collected = remember(byPort, collections, pcGames, pcInfos, pcWhole) { collections.map { c -> c to c.ports.mapNotNull(::shelved) } }

    val catalogPorts = remember(state.items) { state.items.map { it.port } }
    val allPc = rememberLibraryPc(catalogPorts)
    // Their covers and details: what is kept from before, and what isn't known yet is asked for.
    LaunchedEffect(allPc) { if (allPc.isNotEmpty()) app.gameInfos.refresh(allPc) }
    // PC games pass what the panel asks the same way; what only ports have leaves them out.
    val family by app.steam.family.collectAsStateWithLifecycle()
    val entries = remember(allPc, pcInfos, pcWhole, favorites, collections, family) {
        allPc.map { g ->
            PcEntry(g.key, g.title, g.source.id, g.key in pcWhole, pcInfos[g.key], g.key in favorites,
                collections.filter { g.key in it.ports }.map { it.id }.toSet(), g.source == FileSource.STEAM && g.id.toIntOrNull() in family)
        }
    }
    val pcListed = remember(allPc, entries, picks, query) {
        val byKey = allPc.associateBy { it.key }
        val found = if (query.isBlank()) entries else entries.filter { it.title.contains(query.trim(), ignoreCase = true) }
        picks.apply(found).mapNotNull { byKey[it.key] }
    }
    val connected = connectedSources()
    val stores = buildList {
        add(PanelStore("", stringResource(R.string.panel_all), MingIcons.Grid, state.items.size + allPc.size))
        listOf(FileSource.STEAM to SteamIcon, FileSource.EPIC to EpicIcon, FileSource.GOG to GogIcon, FileSource.AMAZON to AmazonIcon, FileSource.OWN to FolderIcon).forEach { (source, icon) ->
            val games = bySource[source.id].orEmpty().size + allPc.count { it.source == source }
            if (source in connected || source == FileSource.OWN && games > 0) add(PanelStore(source.id, if (source == FileSource.EPIC) stringResource(R.string.set_epic) else storeName(source), icon, games))
        }
        add(PanelStore(LibraryPicks.PORTS, stringResource(R.string.panel_ports), HugeIcons.Box, state.items.size))
    }
    val panel = LibraryPanelData(
        picks = picks,
        change = ::change,
        stores = stores,
        family = entries.any { it.family },
        lists = collections.map { it.id to it.name },
        listSizes = collections.associate { it.id to it.ports.size },
        genres = remember(entries, genreNames) {
            (PcFilter.genres(entries).map { it.first } + Genres.counts(catalogPorts).mapNotNull { genreNames[it.first] }).distinct()
        },
        tags = remember(entries) { PcFilter.tags(entries).map { it.first } },
        modes = remember(entries) { PcFilter.modes(entries).map { it.first } },
        platforms = remember(catalogPorts) {
            catalogPorts.flatMap { it.platforms }.groupingBy { it }.eachCount().entries.sortedWith(compareBy({ it.key == "other" }, { -it.value })).map { it.key }
        },
        shown = visible.size + pcListed.size,
        games = allPc,
    )
    val ui = LibraryUi(
        pc = pcListed,
        pcInfos = pcInfos,
        pcWhole = pcWhole,
        owners = bySource,
        items = visible,
        catalogEmpty = state.items.isEmpty(),
        selected = selected,
        featured = if (selectedId == null && plain) recent.firstOrNull() ?: ownedGames.firstOrNull() ?: praised else selected,
        statuses = statuses,
        signatureChanges = signatureChanges,
        signatureBreakCount = signatureBreaks.size,
        favorites = favorites,
        newIds = newIds,
        filter = filter,
        filters = filters,
        onFilter = { change(picks.copy(only = if (it == Filter.ALL) emptySet() else setOf(it))) },
        platforms = platforms,
        platform = activePlatform,
        onPlatform = { change(picks.copy(platforms = setOfNotNull(it))) },
        sort = sort,
        pcSort = picks.pc.sort,
        panel = panel,
        onSort = { prefs.setSort(it) },
        offline = state.fromCache,
        updates = updates.size,
        updatingAll = updatingAll,
        onUpdateAll = { manager.updateAll(state.items.map { it.port }) },
        searching = searching,
        query = query,
        onSearch = { searching = true },
        onSettings = onSettings,
        onDiagnostics = onDiagnostics,
        onOpen = {
            selectedId = it.port.id
            OpenedPlatform.set(it.port, activePlatform)
            onOpen(it)
        },
        onOpenOn = { item, code ->
            selectedId = item.port.id
            OpenedPlatform.set(item.port, code ?: activePlatform)
            onOpen(item)
        },
        onSelect = { selectedId = it.port.id },
        focusTarget = focusTarget,
        secondShowing = secondShowing,
        goOn = if (plain) goOn else emptyList(),
        goOnStamp = goOn.firstOrNull()?.let {
            val key = if (it is ShelfGame.OfPort) it.item.port.id else (it as ShelfGame.OfPc).game.key
            "$key@${played[key]}"
        }.orEmpty(),
        recent = if (plain) recent else emptyList(),
        owned = if (plain) ownedGames else emptyList(),
        collections = if (plain) collected else emptyList(),
        inviteAccounts = plain && inviteAccounts,
        onHideAccounts = prefs::hideAccountsInvite,
        searchBar = { modifier ->
            if (searching) {
                SearchField(
                    query,
                    onQuery = { query = it },
                    onClose = {
                        query = ""
                        searching = false
                    },
                    onDone = { runCatching { focusTarget.requestFocus() } },
                    modifier = modifier,
                )
            }
        },
        emptyState = { modifier ->
            var adding by rememberSaveable { mutableStateOf(false) }
            if (adding) AddOwnGameDialog { adding = false }
            val openAccounts = LocalOpenAccounts.current
            val nothing = state.items.isEmpty()
            KrakenState(
                KrakenMood.SLEEP, stringResource(R.string.gp_empty_title),
                stringResource(if (nothing) R.string.gp_empty_text else R.string.empty_filter), modifier.fillMaxSize(),
                actions = if (nothing) {
                    {
                        OutlinedButton(onClick = { adding = true }, modifier = Modifier.weight(1f).focusRing()) { Text(stringResource(R.string.own_add), maxLines = 1) }
                        Button(onClick = openAccounts, modifier = Modifier.weight(1f).focusRing()) { Text(stringResource(R.string.gp_connect), maxLines = 1) }
                    }
                } else if (query.isNotBlank()) {
                    { Button(onClick = { suggesting = true }, modifier = Modifier.weight(1f).focusRing()) { Text(stringResource(R.string.suggest_missing)) } }
                } else null,
            )
        },
    )

    Box(
        Modifier.fillMaxSize().onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (event.key.nativeKeyCode) {
                AndroidKeyEvent.KEYCODE_BUTTON_L1 -> ui.onFilter(filter.cycle(-1, filters))
                AndroidKeyEvent.KEYCODE_BUTTON_R1 -> ui.onFilter(filter.cycle(1, filters))
                AndroidKeyEvent.KEYCODE_BUTTON_L2, AndroidKeyEvent.KEYCODE_BUTTON_R2 -> {
                    val options = listOf(null) + platforms.map { it.first }
                    val step = if (event.key.nativeKeyCode == AndroidKeyEvent.KEYCODE_BUTTON_L2) -1 else 1
                    ui.onPlatform(options[(options.indexOf(activePlatform) + step).mod(options.size)])
                }
                AndroidKeyEvent.KEYCODE_BUTTON_Y -> selected?.let { prefs.toggleFavorite(it.port.id) }
                AndroidKeyEvent.KEYCODE_BUTTON_X -> searching = true
                AndroidKeyEvent.KEYCODE_BUTTON_SELECT -> {
                    change(picks.copy(pc = picks.pc.copy(sort = PcSort.NAME)))
                    nextSort()
                }
                AndroidKeyEvent.KEYCODE_BUTTON_START -> onSettings()
                else -> return@onPreviewKeyEvent false
            }
            true
        },
    ) {
        KrakenLibrary(ui)
    }
}

/**
 * Moves the gamepad focus to the selected port once the layout is drawn: on entering the
 * library, coming back from a port's page and after changing filter or platform.
 */
@Composable
internal fun FocusSelectedOnChange(ui: LibraryUi, vararg keys: Any?, scrollTo: suspend (index: Int) -> Unit) {
    LaunchedEffect(ui.filter, ui.platform, ui.sort, *keys) {
        scrollTo(ui.selectedIndex.coerceAtLeast(0))
        withFrameNanos { }
        runCatching { ui.focusTarget.requestFocus() }
    }
}

/**
 * The filters on offer: New is left out when the catalog has no dates, Dual screen when no port
 * says it uses a second screen (catalogs older than the field, or none marked yet), Mali / MediaTek
 * when no port says it runs well there, and Ready to play when no game source (GameNative...) is set up.
 */
internal fun availableFilters(hasNew: Boolean, hasDual: Boolean, hasSources: Boolean = false, hasMali: Boolean = false): List<Filter> =
    Filter.entries.filter {
        (hasNew || it != Filter.NEW) && (hasDual || it != Filter.DUAL_SCREEN) && (hasMali || it != Filter.MALI) &&
            (hasSources || (it != Filter.READY && it != Filter.HAVE))
    }

/** The next filter of [options] in [step]'s direction. */
internal fun Filter.cycle(step: Int, options: List<Filter>): Filter {
    if (options.isEmpty()) return this
    return options[(options.indexOf(this) + step).mod(options.size)]
}

@Composable
private fun TopBar(
    filter: Filter?,
    filters: List<Filter> = emptyList(),
    onFilter: (Filter) -> Unit,
    offline: Boolean,
    onDiagnostics: () -> Unit,
    onSettings: () -> Unit,
    onSearch: (() -> Unit)? = null,
    onSuggest: (() -> Unit)? = null,
    updates: Int = 0,
    updatingAll: Boolean = false,
    onUpdateAll: () -> Unit = {},
    signatureBreaks: Int = 0,
) {
    // Portrait screens are too narrow for the filters and the buttons on one line: the filters
    // go on a second line under the name and the buttons.
    val chips: @Composable (Modifier) -> Unit = { modifier ->
        // The chips scroll when the bar is too narrow; a focused chip scrolls itself into view, and
        // so does the picked one when it was half hidden under an edge or the Update button.
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = modifier.horizontalScroll(rememberScrollState()),
        ) {
            filter?.let { current ->
                filters.forEach { option ->
                    val reveal = remember { BringIntoViewRequester() }
                    if (option == current) LaunchedEffect(current) { reveal.bringIntoView() }
                    Chip(
                        stringResource(option.label),
                        selected = option == current,
                        onClick = { onFilter(option) },
                        modifier = Modifier.bringIntoViewRequester(reveal),
                    )
                }
            }
        }
    }
    val actions: @Composable () -> Unit = {
        val context = LocalContext.current
        if (offline) Pill(
            stringResource(R.string.offline_badge),
        )
        if (updates > 0 || updatingAll) {
            Button(
                onClick = onUpdateAll,
                enabled = !updatingAll,
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Night),
                contentPadding = PaddingValues(horizontal = 12.dp),
                modifier = Modifier.padding(start = 8.dp).focusRing(),
            ) {
                Icon(MingIcons.Refresh, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    if (updatingAll) stringResource(R.string.updating_all) else stringResource(R.string.update_all, updates),
                    maxLines = 1,
                )
            }
        }
        if (signatureBreaks > 0) SignatureBreaksButton(signatureBreaks) { onFilter(Filter.INSTALLED) }
        if (onSearch != null) {
            IconButton(onClick = onSearch, modifier = Modifier.focusRing(CircleShape)) {
                Icon(MingIcons.Search, contentDescription = stringResource(R.string.search))
            }
        }
        if (onSuggest != null) {
            IconButton(onClick = onSuggest, modifier = Modifier.focusRing(CircleShape)) {
                Icon(MingIcons.Add, contentDescription = stringResource(R.string.suggest_title))
            }
        }
        IconButton(onClick = onSettings, modifier = Modifier.focusRing(CircleShape)) {
            Icon(MingIcons.Gear, contentDescription = stringResource(R.string.settings_title))
        }
        // Diagnostics (hashes and signers of installed apps) only in nightlies, not in releases.
        if (BuildConfig.DEBUG) {
            IconButton(onClick = onDiagnostics, modifier = Modifier.focusRing(CircleShape)) {
                Icon(MingIcons.Info, contentDescription = stringResource(R.string.diagnostics_title))
            }
        }
    }
    val title: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = Accent,
            )
        }
    }
    val bar = Modifier
        .fillMaxWidth()
        .background(Brush.verticalGradient(listOf(Panel, Color.Transparent)))
    if (isPortrait()) {
        Column(bar) {
            HeaderLine(
                Modifier.fillMaxWidth().heightIn(min = TopBarHeight).padding(start = 8.dp, end = 4.dp, top = 4.dp),
                name = title,
                actions = actions,
            )
            if (filter != null) chips(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 4.dp))
        }
    } else {
        Row(
            bar.height(TopBarHeight).padding(start = 16.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            title()
            Spacer(Modifier.width(20.dp))
            chips(Modifier.weight(1f))
            actions()
        }
    }
}

/** Search by name or game; opens with the keyboard focused, closes with Back or the X. */
@Composable
internal fun SearchField(query: String, onQuery: (String) -> Unit, onClose: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        singleLine = true,
        placeholder = { Text(stringResource(R.string.search_hint)) },
        leadingIcon = { Icon(MingIcons.Search, contentDescription = null) },
        trailingIcon = {
            // Held clear of the pill's round end.
            Box(
                Modifier.padding(end = 6.dp).focusRing(CircleShape).size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { Icon(MingIcons.Close, contentDescription = stringResource(R.string.search_close)) }
        },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = {
            keyboard?.hide()
            onDone()
        }),
        shape = CircleShape,
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = Panel,
            unfocusedContainerColor = Panel,
            focusedBorderColor = Accent,
        ),
        modifier = modifier.focusRequester(focus).freesSecondScreen(),
    )
}

/** One chip per original platform in the current list, with how many ports each has. */
@Composable
private fun PlatformBar(platforms: List<Pair<String, Int>>, selected: String?, total: Int, onPlatform: (String?) -> Unit) {
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Lazy rows don't scroll to a focused chip on their own: bring it fully into view, one chip
    // of context to its left, whenever it gets focus or is picked with L2/R2.
    val reveal: (Int) -> Unit = { index ->
        val info = listState.layoutInfo
        val shown = info.visibleItemsInfo.firstOrNull { it.index == index }
        val fits = shown != null && shown.offset >= info.viewportStartOffset &&
            shown.offset + shown.size <= info.viewportEndOffset - info.afterContentPadding
        if (!fits) scope.launch { listState.animateScrollToItem((index - 1).coerceAtLeast(0)) }
    }
    LaunchedEffect(selected) {
        reveal(if (selected == null) 0 else platforms.indexOfFirst { it.first == selected } + 1)
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = if (isPortrait()) 16.dp else 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().height(44.dp),
    ) {
        item(key = "all") {
            Chip(
                stringResource(R.string.platform_all, total),
                selected = selected == null,
                onClick = { onPlatform(null) },
                onFocused = { reveal(0) },
            )
        }
        itemsIndexed(platforms, key = { _, it -> it.first }) { index, (code, count) ->
            Chip(
                "${platformName(code)} · $count",
                selected = code == selected,
                onClick = { onPlatform(code) },
                onFocused = { reveal(index + 1) },
            )
        }
    }
}

@Composable
private fun Chip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onFocused: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // The focus ring is the chip's own border, so it follows the chip's exact shape.
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused() }
    FilterChip(
        interactionSource = interaction,
        shape = RoundedCornerShape(50),
        selected = selected,
        onClick = onClick,
        label = { Text(label, maxLines = 1) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Panel,
            labelColor = MaterialTheme.colorScheme.onSurface,
            selectedContainerColor = Color.White,
            selectedLabelColor = Night,
        ),
        border = if (focused) BorderStroke(2.dp, Accent) else null,
        modifier = modifier,
    )
}

/** Logo, labels and description of the selected port. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Featured(
    item: PortItem,
    status: PortStatus?,
    compact: Boolean,
    modifier: Modifier = Modifier,
    /** Portrait: a small logo and two lines of description. */
    dense: Boolean = false,
) {
    val port = item.port
    // A translucent panel keeps the text readable over bright art.
    Box(modifier) {
        Column(
            Modifier
                .padding(top = if (compact) 0.dp else if (dense) 8.dp else 16.dp)
                .background(Panel, RoundedCornerShape(16.dp))
                .padding(horizontal = if (dense) 12.dp else 16.dp, vertical = if (dense) 8.dp else 12.dp),
        ) {
            PortTitle(
                port,
                logoHeight = if (dense) 40.dp else if (compact) 64.dp else 96.dp,
                style = when {
                    dense -> MaterialTheme.typography.titleLarge
                    compact -> MaterialTheme.typography.headlineSmall
                    else -> MaterialTheme.typography.headlineMedium
                },
            )
            Spacer(Modifier.height(if (dense) 6.dp else 8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(platformLabel(port))
                Pill(typeName(port))
                // Portrait: one line of pills; the genres are on the port's page.
                if (!dense) port.genres.forEach { Pill(genreName(it)) }
                StatusPill(item, status)
            }
            port.description?.let {
                Spacer(Modifier.height(8.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.85f),
                    maxLines = if (dense) 2 else if (compact) 5 else 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun StatusPill(item: PortItem, status: PortStatus?) {
    when {
        status is PortStatus.SignatureChanged || status is PortStatus.PackageChanged ->
            Pill(stringResource(R.string.status_signature_changed),
                color = MaterialTheme.colorScheme.errorContainer,
                textColor = MaterialTheme.colorScheme.onErrorContainer)
        status is PortStatus.UpdateAvailable ->
            Pill(stringResource(R.string.status_update), color = Accent, textColor = OnAccent)
        status != null && status != PortStatus.NotInstalled ->
            Pill(stringResource(R.string.status_installed), color = MaterialTheme.colorScheme.secondary, textColor = OnSecondary)
        item.port.recommendedFork == null && item.port.collections.isEmpty() -> Pill(stringResource(R.string.no_release))
        !item.compatible ->
            Pill(stringResource(R.string.not_compatible), color = MaterialTheme.colorScheme.errorContainer, textColor = MaterialTheme.colorScheme.onErrorContainer)
        else -> Unit
    }
}

@Composable
private fun Poster(
    item: PortItem,
    status: PortStatus?,
    favorite: Boolean,
    new: Boolean,
    signature: Boolean,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val scale by animateFloatAsState(if (focused) FocusScale else 1f, label = "poster-scale")
    // Only the cover takes focus, so the grid would scroll just the cover into view and leave the
    // name under the bottom edge. Bring in the whole poster, name included, as big as it grows.
    val reveal = remember { BringIntoViewRequester() }
    var size by remember { mutableStateOf(IntSize.Zero) }
    LaunchedEffect(focused) {
        if (!focused) return@LaunchedEffect
        onFocused()
        val growX = size.width * (FocusScale - 1f) / 2
        val growY = size.height * (FocusScale - 1f) / 2
        reveal.bringIntoView(Rect(-growX, -growY, size.width + growX, size.height + growY))
    }
    val unavailable = !item.compatible || item.port.recommendedFork == null

    Column(
        modifier
            .bringIntoViewRequester(reveal)
            .onSizeChanged { size = it }
            .graphicsLayer { scaleX = scale; scaleY = scale },
    ) {
        Box(
            Modifier
                .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                .shadow(if (focused) 24.dp else 0.dp, CoverShape, ambientColor = Accent, spotColor = Accent)
                .border(
                    width = if (focused) 4.dp else 1.dp,
                    color = if (focused) Color.White else Color.White.copy(alpha = 0.08f),
                    shape = CoverShape,
                )
                .clickable(interactionSource = interaction, indication = ripple(), onClick = onClick),
        ) {
            PortCover(item.port, Modifier.fillMaxWidth().graphicsLayer { alpha = if (unavailable) 0.45f else 1f })
            val badge = when {
                signature -> stringResource(R.string.status_signature_badge) to SignatureWarn
                status is PortStatus.UpdateAvailable -> stringResource(R.string.status_update) to Accent
                status != null && status != PortStatus.NotInstalled ->
                    stringResource(R.string.status_installed) to MaterialTheme.colorScheme.secondary
                new -> stringResource(R.string.status_new) to Color.White
                else -> null
            }
            badge?.let { (text, color) ->
                Pill(text, color = color, textColor = Night, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
            if (item.port.isCollection) {
                Pill(stringResource(R.string.library_games, item.port.games.size), color = Panel,
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp))
            }
            if (favorite) {
                Icon(
                    MingIcons.HeartFilled,
                    contentDescription = stringResource(R.string.favorite),
                    tint = Accent,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .background(Panel, CircleShape)
                        .padding(4.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            item.port.title,
            style = MaterialTheme.typography.labelLarge,
            color = if (focused) Night else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = if (focused) {
                Modifier.background(Accent, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)
            } else {
                Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            },
        )
    }
}
