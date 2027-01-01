package io.github.prayasj.portkraken.ui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import io.github.prayasj.portkraken.core.sources.FileSource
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
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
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
    LaunchedEffect(Unit) {
        delay(250)
        runCatching { first.requestFocus() }
    }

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
            app.wand.login.value?.expired == true -> SourcePane.WAND
            else -> SourcePane.STEAM
        })
    }
    val rows = sourceRows()
    var showingDetail by remember { mutableStateOf(start != null) }
    // One source's controls: the same ones as before, now on their own page.
    val detail: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            val row = rows.first { it.pane == pane }
            SourceHeader(pane, row.title, row.status, row.on, row.stats)
            when (pane) {
                SourcePane.STEAM -> SteamSection()
                SourcePane.GOG -> GogSection()
                SourcePane.EPIC -> EpicSection()
                SourcePane.WAND -> WandSection()
                SourcePane.ROMM -> RommSection()
                SourcePane.LOCAL -> {
                    val connected = state as? LocalFolderSource.State.Connected
                    val message = when {
                        connected != null ->
                            pluralStringResource(R.plurals.sources_gn_found, connected.games.size, connected.games.size)
                        state == LocalFolderSource.State.Scanning -> stringResource(R.string.sources_gn_scanning)
                        state == LocalFolderSource.State.FolderLost -> stringResource(R.string.sources_gn_lost)
                        else -> stringResource(R.string.sources_gn_no_folder)
                    }
                    Text(message, style = MaterialTheme.typography.bodySmall)
                    if (wrongFolder) Text(stringResource(R.string.sources_gn_wrong), color = MaterialTheme.colorScheme.error)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (connected != null) {
                            TextButton(onClick = { source.rescan(force = true) }, modifier = Modifier.focusRing()) {
                                Text(stringResource(R.string.sources_gn_rescan))
                            }
                            TextButton(onClick = { source.forget(); wrongFolder = false }, modifier = Modifier.focusRing()) {
                                Text(stringResource(R.string.sources_gn_remove))
                            }
                        } else {
                            TextButton(
                                onClick = { wrongFolder = false; pickFolder.launch(source.pickFolderIntent()) },
                                modifier = Modifier.focusRing(),
                            ) { Text(stringResource(R.string.sources_gn_pick)) }
                        }
                    }
                    if (connected != null) {
                        Text(stringResource(R.string.sources_gn_sync_help), style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { pickSync.launch(null) }, modifier = Modifier.focusRing()) {
                            Text(stringResource(R.string.sources_gn_sync))
                        }
                    }
                }
                SourcePane.GAMES -> GamesFolderSection()
            }
            // How the sign-in works, where the player signs in.
            if (!row.on && (pane == SourcePane.STEAM || pane == SourcePane.GOG || pane == SourcePane.EPIC)) {
                Text(stringResource(R.string.sources_privacy), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    // Signing in from the first start stays over that screen, as a sheet.
    if (sheet) {
        ModalBottomSheet(
            onDismissRequest = onDismiss,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = io.github.prayasj.portkraken.ui.theme.LocalPalette.current.surface,
        ) {
            Box(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) { detail() }
        }
        return
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = if (isPortrait()) 16.dp else 32.dp, vertical = 16.dp)) {
                val wide = maxWidth >= 700.dp
                val p = io.github.prayasj.portkraken.ui.theme.LocalPalette.current
                // Opened on one source, there is no list to go back to.
                val inside = !wide && showingDetail && start == null
                BackHandler(enabled = inside) { showingDetail = false }
                Column(Modifier.fillMaxSize().widthIn(max = 1120.dp).align(Alignment.TopCenter), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    // One source's page on a phone says its name in its own header.
                    if (wide || !showingDetail) ArtBanner(stringResource(R.string.accounts_title), HugeIcons.Layers, onBack = onDismiss)
                    else IconButton(onClick = { if (inside) showingDetail = false else onDismiss() }, modifier = Modifier.focusRing()) {
                        Icon(HugeIcons.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                    val list: @Composable (Modifier) -> Unit = { mod ->
                        SourceList(rows, pane, wide, first, mod) { picked ->
                            pane = picked
                            if (!wide) showingDetail = true
                        }
                    }
                    when {
                        wide -> Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            list(Modifier.width(320.dp).fillMaxHeight())
                            Box(Modifier.weight(1f).background(p.surface, CardShape).padding(28.dp)) { detail() }
                        }
                        showingDetail -> detail()
                        else -> list(Modifier.fillMaxSize())
                    }
                }
            }
        }
    }
}

internal enum class SourcePane { STEAM, GOG, EPIC, WAND, ROMM, LOCAL, GAMES }

/** A source as the list and its page show it. */
internal class SourceRow(val pane: SourcePane, val title: String, val status: String, val on: Boolean, val stats: List<Pair<String, String>> = emptyList(), val expired: Boolean = false) {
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
        )
    }
    val found = (local as? LocalFolderSource.State.Connected)?.games?.size
    return listOf(
        account(SourcePane.STEAM, "Steam", FileSource.STEAM, steam?.accountName, steam?.expired == true, games(FileSource.STEAM, steamGames - familyGames), games(FileSource.STEAM, familyGames)),
        account(SourcePane.GOG, "GOG", FileSource.GOG, gog?.name, gog?.expired == true, games(FileSource.GOG, gogGames)),
        account(SourcePane.EPIC, "Epic Games", FileSource.EPIC, epic?.name, epic?.expired == true, epicGames.count { !it.dlc }),
        SourceRow(
            SourcePane.WAND, "Wand", wand?.let { if (it.expired) stringResource(R.string.sources_expired) else stringResource(R.string.sources_connected_as, it.name) } ?: off,
            wand?.expired == false, expired = wand?.expired == true,
        ),
        SourceRow(SourcePane.ROMM, stringResource(R.string.sources_romm), romm?.let { it.url.substringAfter("://").substringBefore('/') } ?: off, romm != null),
        SourceRow(SourcePane.LOCAL, stringResource(R.string.local_title), found?.let { pluralStringResource(R.plurals.sources_gn_found, it, it) } ?: off, found != null),
        SourceRow(SourcePane.GAMES, stringResource(R.string.games_folder_title), games?.let { gamesFolderLabel(context, it.toUri()) } ?: stringResource(R.string.accounts_not_chosen), games != null),
    )
}

/**
 * The sources in three groups, each with how it stands: choosing one shows its page. Moving the
 * focus over them with a gamepad shows each page at once on a wide screen.
 */
@Composable
private fun SourceList(rows: List<SourceRow>, selected: SourcePane, wide: Boolean, first: FocusRequester, modifier: Modifier, onPick: (SourcePane) -> Unit) {
    val groups = mapOf(SourcePane.STEAM to R.string.accounts_stores, SourcePane.WAND to R.string.accounts_trainers, SourcePane.ROMM to R.string.accounts_own, SourcePane.GAMES to R.string.accounts_files)
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { row ->
            groups[row.pane]?.let {
                Text(stringResource(it), Modifier.padding(start = 4.dp, top = if (row.pane == SourcePane.STEAM) 0.dp else 12.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val isSelected = wide && row.pane == selected
            Surface(
                onClick = { onPick(row.pane) },
                shape = CardShape,
                color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else io.github.prayasj.portkraken.ui.theme.LocalPalette.current.surface,
                modifier = Modifier.fillMaxWidth()
                    .then(if (row.pane == selected) Modifier.focusRequester(first) else Modifier)
                    .onFocusChanged { if (it.isFocused && wide) onPick(row.pane) }
                    .focusRing(CardShape),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    SourceMark(row.pane, 44.dp)
                    Column(Modifier.weight(1f)) {
                        Text(row.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        Text(row.status, style = MaterialTheme.typography.bodyMedium, color = if (row.expired) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    }
                    if (row.on) Box(Modifier.size(9.dp).background(ReadyGreen, CircleShape))
                }
            }
        }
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
    return steam?.expired == true || gog?.expired == true || epic?.expired == true || wand?.expired == true
}

/** Opens the accounts from anywhere in the library. */
internal val LocalOpenAccounts = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

/**
 * The games folder: where game files brought from Steam, GOG, Epic or RomM are written, one subfolder per
 * game, in internal storage or on an SD card. Chosen with the system's folder picker (it opens at
 * `Games`); its free space is shown.
 */
@OptIn(ExperimentalLayoutApi::class)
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
    Text(stringResource(R.string.games_folder_help), style = MaterialTheme.typography.bodyLarge)
    val current = folder?.toUri()
    if (current == null) {
        Text(stringResource(R.string.games_folder_none), style = MaterialTheme.typography.bodySmall)
    } else {
        val free = remember(current) { io.github.prayasj.portkraken.sources.SafWriter.freeBytesOf(current) }
        val where = remember(current) { gamesFolderLabel(context, current) }
        Text(
            if (free != null) stringResource(R.string.games_folder_free, where, android.text.format.Formatter.formatShortFileSize(context, free))
            else where,
        )
    }
    TextButton(onClick = { pick.launch(gamesFolderPicker()) }, modifier = Modifier.focusRing()) {
        Text(stringResource(if (current == null) R.string.games_folder_pick else R.string.games_folder_change))
    }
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
