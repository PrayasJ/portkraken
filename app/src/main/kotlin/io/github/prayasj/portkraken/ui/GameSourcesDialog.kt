package io.github.prayasj.portkraken.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.sources.LocalFolderSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One line for the settings list: what the sources are, and which are connected. */
@Composable
fun gameSourcesSummary(): String {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val local by app.localFolder.state.collectAsStateWithLifecycle()
    val connected = connectedSources()
    val wand by app.wand.login.collectAsStateWithLifecycle()
    val names = buildList {
        if (FileSource.STEAM in connected) add("Steam")
        if (FileSource.GOG in connected) add("GOG")
        if (FileSource.EPIC in connected) add("Epic Games")
        if (FileSource.AMAZON in connected) add("Amazon Games")
        if (wand?.expired == false) add("Wand")
        if (FileSource.ROMM in connected) add("RomM")
        (local as? LocalFolderSource.State.Connected)?.let { s ->
            add(stringResource(R.string.local_title) + ": " + pluralStringResource(R.plurals.sources_gn_found, s.games.size, s.games.size))
        }
    }
    // What is connected; before anything is, what this is for.
    return names.joinToString(" · ").ifEmpty { stringResource(R.string.sources_help) }
}

/**
 * Settings > Accounts and sources: where PortKraken gets the player's own copies of games. Steam,
 * GOG, Epic Games, Wand for trainers, the player's RomM server, a local folder of PC games, and the games folder where
 * what PortKraken brings is written. Every control is a button, so a gamepad reaches all.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun GameSourcesDialog(start: SourcePane? = null, sheet: Boolean = false, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val source = app.localFolder
    val state by source.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var wrongFolder by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }

    LaunchedEffect(Unit) { source.rescan() }

    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        scope.launch { wrongFolder = !source.usePickedFolder(uri) }
    }
    val pickSync = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let { scope.launch { source.useSyncFolder(it) } }
    }

    // An account that needs signing in again comes first.
    var pane by remember {
        mutableStateOf(start ?: when {
            app.gog.login.value?.expired == true -> SourcePane.GOG
            app.epic.login.value?.expired == true -> SourcePane.EPIC
            app.amazon.login.value?.expired == true -> SourcePane.AMAZON
            app.wand.login.value?.expired == true -> SourcePane.WAND
            else -> SourcePane.STEAM
        })
    }
    val rows = sourceRows()
    var showingDetail by remember { mutableStateOf(start != null) }
    // One source's controls, without the top of its page.
    val body: @Composable () -> Unit = {
        val row = rows.first { it.pane == pane }
        when (pane) {
            SourcePane.STEAM -> SteamSection(row.owned, row.family)
            SourcePane.GOG -> GogSection(row.owned)
            SourcePane.EPIC -> EpicSection(row.owned)
            SourcePane.AMAZON -> AmazonSection()
            SourcePane.WAND -> WandSection()
            SourcePane.ROMM -> RommSection()
            SourcePane.LOCAL -> {
                // Your own copies: where brought files go, the folder with PC games and GameNative's.
                PageHeading(stringResource(R.string.games_folder_title))
                GamesFolderSection()
                PageHeading(stringResource(R.string.local_title))
                val connected = state as? LocalFolderSource.State.Connected
                if (wrongFolder) PageWarn(stringResource(R.string.sources_gn_wrong))
                if (state == LocalFolderSource.State.FolderLost) PageWarn(stringResource(R.string.sources_gn_lost))
                val pick = stringResource(R.string.sources_gn_pick)
                val pickHelp = stringResource(
                    when (state) {
                        LocalFolderSource.State.Scanning -> R.string.sources_gn_scanning
                        is LocalFolderSource.State.Connected, LocalFolderSource.State.FolderLost -> R.string.acct_local_help
                        else -> R.string.sources_gn_no_folder
                    },
                )
                val rescan = stringResource(R.string.sources_gn_rescan)
                val found = connected?.let { pluralStringResource(R.plurals.sources_gn_found, it.games.size, it.games.size) }
                val remove = stringResource(R.string.sources_gn_remove)
                PageList(
                    buildList {
                        add { PageRow(HugeIcons.Folder, pick, pickHelp, onClick = { wrongFolder = false; pickFolder.launch(source.pickFolderIntent()) }) }
                        if (connected != null) {
                            add { PageRow(HugeIcons.Reload, rescan, found, onClick = { source.rescan(force = true) }) }
                            add { PageRow(HugeIcons.Close, remove, onClick = { source.forget(); wrongFolder = false }) }
                        }
                    },
                )
                if (connected != null) {
                    PageHeading(stringResource(R.string.acct_gamenative))
                    val sync = stringResource(R.string.sources_gn_sync)
                    val syncHelp = stringResource(R.string.acct_sync_help)
                    PageList(listOf { PageRow(HugeIcons.Folder, sync, syncHelp, onClick = { pickSync.launch(null) }) })
                }
            }
            SourcePane.GAMES -> {
                PageNote(stringResource(R.string.games_folder_help))
                GamesFolderSection()
            }
        }
        // How the sign-in works, where the player signs in.
        if (!row.on && (pane == SourcePane.STEAM || pane == SourcePane.GOG || pane == SourcePane.EPIC || pane == SourcePane.AMAZON)) {
            PageNote(stringResource(R.string.sources_privacy))
        }
    }

    // Signing in from the first start stays over that screen, as a sheet.
    if (sheet) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = LocalPalette.current.surface,
        ) {
            Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                val p = LocalPalette.current
                // The sheet is the usual panel colour, so what lies on it is a shade lighter.
                CompositionLocalProvider(LocalPanelColor provides lerp(p.surface, p.raised, 0.5f)) {
                    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        val row = rows.first { it.pane == pane }
                        SourceHeader(pane, row.title, row.status, row.on, row.stats)
                        body()
                    }
                }
            }
        }
        return
    }

    PageDialog(onDismissRequest = onDismiss) {
        // Opened on one source, there is no list to go back to.
        val inside = showingDetail && start == null
        BackHandler(enabled = inside) { showingDetail = false }
        // The gamepad starts on the way back of a source's page, and in the list on its source.
        LaunchedEffect(showingDetail) {
            delay(250)
            runCatching { first.requestFocus() }
        }
        if (!showingDetail) PageScreen(stringResource(R.string.accounts_title), onDismiss) {
            PageBanner(stringResource(R.string.accounts_title), HugeIcons.Layers)
            PageBody {
                SourceList(rows, pane, first) { picked ->
                    pane = picked
                    showingDetail = true
                }
            }
        } else key(pane) {
            val row = rows.first { it.pane == pane }
            val title = if (pane == SourcePane.LOCAL) stringResource(R.string.set_copies) else row.title
            PageScreen(title, { if (inside) showingDetail = false else onDismiss() }, first, onClose = onDismiss) {
                when (pane) {
                    // The store's mark is on the account's pill below.
                    SourcePane.STEAM, SourcePane.GOG, SourcePane.EPIC, SourcePane.AMAZON -> PageBanner(title, null, storeCovers(pane))
                    SourcePane.WAND -> PageBanner(title, HugeIcons.Wand)
                    SourcePane.LOCAL, SourcePane.GAMES -> PageBanner(title, HugeIcons.Folder)
                    // RomM has its own top: the server, linked to the kraken.
                    SourcePane.ROMM -> Unit
                }
                PageBody {
                    when (pane) {
                        SourcePane.STEAM, SourcePane.GOG, SourcePane.EPIC, SourcePane.AMAZON -> AccountCard(row)
                        SourcePane.ROMM -> KrakenLink(
                            HugeIcons.Box, title,
                            if (row.on) stringResource(R.string.settings_connected) + " \u00b7 " + row.status else row.status,
                        )
                        else -> Unit
                    }
                    body()
                }
            }
        }
    }
}

/** The covers behind a store's page: of the ports the player's games there go with. */
@Composable
private fun storeCovers(pane: SourcePane): List<Port> {
    val context = LocalContext.current
    val matches by remember(context) { (context.applicationContext as PortKrakenApplication).sourceMatches.sources }.collectAsStateWithLifecycle()
    val source = when (pane) {
        SourcePane.GOG -> FileSource.GOG
        SourcePane.EPIC -> FileSource.EPIC
        SourcePane.AMAZON -> FileSource.AMAZON
        else -> FileSource.STEAM
    }
    return bannerCovers(source.id, matches[source.id].orEmpty())
}

internal enum class SourcePane { STEAM, GOG, EPIC, AMAZON, WAND, ROMM, LOCAL, GAMES }

/** A source as the list and its page show it. */
internal class SourceRow(
    val pane: SourcePane, val title: String, val status: String, val on: Boolean, val stats: List<Pair<String, String>> = emptyList(), val expired: Boolean = false,
    /** For a store: games in the account, shared by its family, and with a port here. */
    val owned: Int = 0, val family: Int = 0, val ports: Int = 0,
) {
    /** What the key on its settings line says. */
    val key: Int
        get() = when {
            pane == SourcePane.LOCAL && !on || pane == SourcePane.GAMES && !on -> R.string.sources_gn_pick
            pane == SourcePane.GAMES -> R.string.games_folder_change
            on -> R.string.key_manage
            else -> R.string.key_connect
        }
}

@Composable
internal fun sourceRows(): List<SourceRow> {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val steam by app.steam.login.collectAsStateWithLifecycle()
    val gog by app.gog.login.collectAsStateWithLifecycle()
    val epic by app.epic.login.collectAsStateWithLifecycle()
    val steamGames by app.steam.library.collectAsStateWithLifecycle()
    val gogGames by app.gog.library.collectAsStateWithLifecycle()
    // A store's list also holds DLC, tools and demos: only what it calls a game, and so has a name here, is counted.
    val known by app.pcLibrary.known.collectAsStateWithLifecycle()
    LaunchedEffect(steamGames, gogGames) { app.pcLibrary.refresh() }
    val familyGames by app.steam.family.collectAsStateWithLifecycle()
    fun games(source: FileSource, ids: Collection<Any>) = ids.count { !known["${source.id}:$it"]?.title.isNullOrEmpty() }
    val epicGames by app.epic.library.collectAsStateWithLifecycle()
    val wand by app.wand.login.collectAsStateWithLifecycle()
    val amazon by app.amazon.login.collectAsStateWithLifecycle()
    val amazonGames by app.amazon.library.collectAsStateWithLifecycle()
    val romm by app.romm.connection.collectAsStateWithLifecycle()
    val local by app.localFolder.state.collectAsStateWithLifecycle()
    val games by app.prefs.gamesFolder.collectAsStateWithLifecycle()
    val matches by app.sourceMatches.sources.collectAsStateWithLifecycle()
    val off = stringResource(R.string.sources_not_connected)
    val inAccount = stringResource(R.string.accounts_games)
    val withPort = stringResource(R.string.accounts_with_port)
    val fromFamily = stringResource(R.string.accounts_family_games)

    @Composable fun account(pane: SourcePane, title: String, source: FileSource, name: String?, expired: Boolean, owned: Int, family: Int = 0): SourceRow {
        val on = name != null && !expired
        return SourceRow(
            pane, title, if (name == null) off else if (expired) stringResource(R.string.sources_expired) else stringResource(R.string.sources_connected_as, name), on,
            if (on) listOfNotNull("$owned" to inAccount, ("$family" to fromFamily).takeIf { family > 0 }, "${matches[source.id].orEmpty().size}" to withPort) else emptyList(), expired,
            owned = owned, family = family, ports = matches[source.id].orEmpty().size,
        )
    }
    val found = (local as? LocalFolderSource.State.Connected)?.games?.size
    return listOf(
        account(SourcePane.STEAM, "Steam", FileSource.STEAM, steam?.accountName, steam?.expired == true, games(FileSource.STEAM, steamGames - familyGames), games(FileSource.STEAM, familyGames)),
        account(SourcePane.GOG, "GOG", FileSource.GOG, gog?.name, gog?.expired == true, games(FileSource.GOG, gogGames)),
        account(SourcePane.EPIC, "Epic Games", FileSource.EPIC, epic?.name, epic?.expired == true, epicGames.count { !it.dlc }),
        account(SourcePane.AMAZON, "Amazon Games", FileSource.AMAZON, amazon?.name, amazon?.expired == true, amazonGames.size),
        SourceRow(
            SourcePane.WAND, "Wand", wand?.let { if (it.expired) stringResource(R.string.sources_expired) else stringResource(R.string.sources_connected_as, it.name) } ?: off,
            wand?.expired == false, expired = wand?.expired == true,
        ),
        SourceRow(SourcePane.ROMM, stringResource(R.string.sources_romm), romm?.let { it.url.substringAfter("://").substringBefore('/') } ?: off, romm != null),
        SourceRow(SourcePane.LOCAL, stringResource(R.string.local_title), found?.let { pluralStringResource(R.plurals.sources_gn_found, it, it) } ?: off, found != null),
        SourceRow(SourcePane.GAMES, stringResource(R.string.games_folder_title), games?.let { gamesFolderLabel(context, it.toUri()) } ?: stringResource(R.string.accounts_not_chosen), games != null),
    )
}

/** The sources in groups, each with how it stands: choosing one shows its page. */
@Composable
private fun SourceList(rows: List<SourceRow>, selected: SourcePane, first: FocusRequester, onPick: (SourcePane) -> Unit) {
    val groups = listOf(
        R.string.accounts_stores to listOf(SourcePane.STEAM, SourcePane.GOG, SourcePane.EPIC, SourcePane.AMAZON),
        R.string.accounts_trainers to listOf(SourcePane.WAND),
        R.string.accounts_own to listOf(SourcePane.ROMM, SourcePane.LOCAL),
        R.string.accounts_files to listOf(SourcePane.GAMES),
    )
    val byPane = rows.associateBy { it.pane }
    groups.forEach { (heading, panes) ->
        PageHeading(stringResource(heading))
        PageList(
            panes.map { pane ->
                {
                    val row = byPane.getValue(pane)
                    PageRow(
                        null, row.title, row.status, if (pane == selected) Modifier.focusRequester(first) else Modifier, onClick = { onPick(pane) },
                        mark = { SourceMark(pane, 38.dp) }, alert = row.expired,
                        end = {
                            if (row.on) Box(Modifier.size(9.dp).background(ReadyGreen, CircleShape))
                            Icon(HugeIcons.Forward, contentDescription = null, tint = LocalPalette.current.text, modifier = Modifier.size(16.dp))
                        },
                    )
                }
            },
        )
    }
}

/** Whether some account has to be signed in to again. */
@Composable
internal fun accountExpired(): Boolean {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val steam by app.steam.login.collectAsStateWithLifecycle()
    val gog by app.gog.login.collectAsStateWithLifecycle()
    val epic by app.epic.login.collectAsStateWithLifecycle()
    val wand by app.wand.login.collectAsStateWithLifecycle()
    val amazon by app.amazon.login.collectAsStateWithLifecycle()
    return amazon?.expired == true || steam?.expired == true || gog?.expired == true || epic?.expired == true || wand?.expired == true
}

/** Opens the accounts from anywhere in the library. */
internal val LocalOpenAccounts = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

/**
 * The games folder: where game files brought from Steam, GOG, Epic or RomM are written, one subfolder per
 * game, in internal storage or on an SD card. Chosen with the system's folder picker (it opens at
 * `Games`); its free space is shown.
 */
@Composable
private fun GamesFolderSection() {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val folder by app.prefs.gamesFolder.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        app.prefs.gamesFolder.value?.takeIf { it != uri.toString() }?.let { old ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(old.toUri(),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        }
        app.prefs.setGamesFolder(uri.toString())
    }
    val current = folder?.toUri()
    val help = if (current == null) {
        stringResource(R.string.acct_games_help)
    } else {
        val free = remember(current) { io.github.prayasj.portkraken.sources.SafWriter.freeBytesOf(current) }
        val where = remember(current) { gamesFolderLabel(context, current) }
        if (free != null) stringResource(R.string.games_folder_free, where, android.text.format.Formatter.formatShortFileSize(context, free)) else where
    }
    val title = stringResource(if (current == null) R.string.games_folder_pick else R.string.games_folder_change)
    PageList(listOf { PageRow(HugeIcons.FolderOpen, title, help, onClick = { pick.launch(gamesFolderPicker()) }) })
}

/** The folder picker for the games folder, opened at `Games` in internal storage. */
fun gamesFolderPicker(): android.content.Intent = android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
    putExtra(
        android.provider.DocumentsContract.EXTRA_INITIAL_URI,
        android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Games"),
    )
    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
        android.content.Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
}

/** "Internal storage > Games" (or the SD card's name) for a picked folder. */
fun gamesFolderLabel(context: android.content.Context, tree: android.net.Uri): String {
    val id = android.provider.DocumentsContract.getTreeDocumentId(tree)
    val volume = id.substringBefore(':')
    val label = if (volume == "primary") context.getString(R.string.gn_internal)
    else (context.applicationContext as PortKrakenApplication).storage.sdLabel() ?: volume
    return (listOf(label) + id.substringAfter(':').split('/').filter { it.isNotEmpty() }).joinToString(" > ")
}
