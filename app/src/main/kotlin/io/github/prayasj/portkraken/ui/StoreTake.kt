package io.github.prayasj.portkraken.ui

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.catalog.Asset
import io.github.prayasj.portkraken.core.catalog.DeliveryMode
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.core.sources.FileSources
import io.github.prayasj.portkraken.core.sources.PcSourceRules
import io.github.prayasj.portkraken.core.sources.PortFolder
import io.github.prayasj.portkraken.core.sources.StoreOffer
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.sources.LocalFolderSource
import io.github.prayasj.portkraken.sources.StorePlans
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

internal val ReadyGreen = Color(0xFF2E7D32)

internal fun storeName(source: FileSource) = when (source) {
    FileSource.STEAM -> "Steam"
    FileSource.EPIC -> "Epic Games"
    FileSource.AMAZON -> "Amazon Games"
    FileSource.ROMM -> "RomM"
    FileSource.OWN -> "Your own"
    else -> "GOG"
}

/** The sources the player has connected now (a store whose sign-in expired doesn't count). */
@Composable
fun connectedSources(): Set<FileSource> {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val steam by app.steam.login.collectAsStateWithLifecycle()
    val gog by app.gog.login.collectAsStateWithLifecycle()
    val epic by app.epic.login.collectAsStateWithLifecycle()
    val amazon by app.amazon.login.collectAsStateWithLifecycle()
    val romm by app.romm.connection.collectAsStateWithLifecycle()
    val local by app.localFolder.state.collectAsStateWithLifecycle()
    return buildSet {
        if (steam?.expired == false) add(FileSource.STEAM)
        if (gog?.expired == false) add(FileSource.GOG)
        if (epic?.expired == false) add(FileSource.EPIC)
        if (amazon?.expired == false) add(FileSource.AMAZON)
        if (romm != null) add(FileSource.ROMM)
        if (local is LocalFolderSource.State.Connected) add(FileSource.LOCAL)
    }
}

/** The sources that have [port]'s game, whether connected or not: exact matches, and Epic's by title. */
@Composable
fun sourcesWith(port: Port): Set<FileSource> {
    val context = LocalContext.current
    val matches = remember(context) { (context.applicationContext as PortKrakenApplication).sourceMatches }
    val sources by matches.sources.collectAsStateWithLifecycle()
    val likelyEpic by matches.likelyEpic.collectAsStateWithLifecycle()
    return FileSources.have(port.id, sources) + if (port.id in likelyEpic) setOf(FileSource.EPIC) else emptySet()
}

/** Whether [source] (Steam, GOG or Epic) has [port]'s game, for its chip. */
@Composable
fun inStore(port: Port, source: FileSource): Boolean = source in sourcesWith(port)

/** Starts a download from a store, asking first for what's missing (the port's folder). */
private class StoreStarter(val start: (StorePlans.Planned) -> Unit, val missing: StorePlans.Where?)

@Composable
private fun rememberStoreStarter(port: Port, asset: Asset): StoreStarter {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    var waiting by remember(port.id, asset.id) { mutableStateOf<StorePlans.Planned?>(null) }
    var missing by remember(port.id, asset.id) { mutableStateOf<StorePlans.Where?>(null) }
    var explaining by remember(port.id, asset.id) { mutableStateOf(false) }
    var wrongFolder by remember(port.id, asset.id) { mutableStateOf<String?>(null) }
    val wanted = asset.delivery.path?.trim('/').orEmpty()
    // shared_folder: the port's own folder, granted once and remembered; only the one the catalog names.
    val pickPortFolder = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val tree = result.data?.data
        val planned = waiting
        if (tree == null || planned == null) { waiting = null; return@rememberLauncherForActivityResult }
        val docId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrDefault("")
        if (!PortFolder.matches(docId, asset.delivery.path)) {
            wrongFolder = docId.substringAfter(':', docId).ifEmpty { "/" }
            explaining = true
            return@rememberLauncherForActivityResult
        }
        waiting = null
        runCatching {
            context.contentResolver.takePersistableUriPermission(tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        app.portFolders.set(port.id, tree.toString())
        missing = app.storePlans.download(port, asset, planned).takeIf { it !is StorePlans.Where.Ok }
    }
    if (explaining) {
        AlertDialog(
            onDismissRequest = { explaining = false; waiting = null },
            title = { Text(stringResource(R.string.port_folder_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    wrongFolder?.let { Text(stringResource(R.string.port_folder_wrong, it, wanted), color = MaterialTheme.colorScheme.error) }
                    Text(stringResource(R.string.port_folder_help, wanted))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    explaining = false
                    pickPortFolder.launch(portFolderIntent(asset.delivery.path))
                }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.port_folder_choose)) }
            },
            dismissButton = {
                TextButton(onClick = { explaining = false; waiting = null }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
    return StoreStarter({ planned ->
        when (val where = app.storePlans.download(port, asset, planned)) {
            StorePlans.Where.NeedPortFolder -> {
                waiting = planned
                wrongFolder = null
                explaining = true
            }
            is StorePlans.Where.Ok -> missing = null
            else -> missing = where
        }
    }, missing)
}

/** The folder picker, opening on the port's folder from the catalog when it can. */
private fun portFolderIntent(path: String?): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
    path?.trim('/')?.takeIf { it.isNotEmpty() }?.let { p ->
        putExtra(DocumentsContract.EXTRA_INITIAL_URI,
            DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:$p"))
    }
}

/**
 * "Download from Steam · 9.1 GB" or "Download from GOG · …" on a file's card, when the player
 * has the game there: planned once (to tell the size), then downloaded where the port wants it
 * (games folder, the port's folder, or a .zip that goes on as a picked file: [onZipReady]).
 */
@Composable
fun StoreTake(source: FileSource, port: Port, asset: Asset, onZipReady: (File, String) -> Unit) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val expired = when (source) {
        FileSource.STEAM -> app.steam.login.collectAsStateWithLifecycle().value?.expired
        FileSource.EPIC -> app.epic.login.collectAsStateWithLifecycle().value?.expired
        else -> app.gog.login.collectAsStateWithLifecycle().value?.expired
    }
    val note = if (source == FileSource.EPIC) epicNote(port, asset) else null
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    val states by app.storePlans.states.collectAsStateWithLifecycle()
    val key = "${port.id}/${asset.id}"
    val item = downloads[key]?.takeIf { it.plan.source == source.id }
    val state = states[app.storePlans.key(source, port, asset)]
    val starter = rememberStoreStarter(port, asset)
    var showingSettings by remember { mutableStateOf(false) }

    LaunchedEffect(key, expired, item == null) {
        if (expired == false && item == null) app.storePlans.request(source, port, asset)
    }
    // A .zip made: it goes on as a picked file.
    LaunchedEffect(item?.status) {
        val zip = item?.zipFile
        if (item?.status == GameDownloads.Status.Done && zip != null && zip.exists()) onZipReady(zip, zip.name)
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (expired == true) {
            PageWarn(stringResource(when (source) {
                FileSource.STEAM -> R.string.steam_expired
                FileSource.EPIC -> R.string.epic_expired
                else -> R.string.gog_expired
            }))
            AccountsRow { showingSettings = true }
        }
        if (item != null && item.status != GameDownloads.Status.Done) {
            PagePanel {
                DownloadProgress(context, item, stringResource(R.string.store_downloading, storeName(source)),
                    stringResource(R.string.store_paused, storeName(source)), app.gameDownloads, key, paged = true)
            }
            return@Column
        }
        when (val s = state) {
            StorePlans.State.Planning -> PagePanel { SearchWait(stringResource(R.string.store_planning, storeName(source))) }
            is StorePlans.State.Error -> {
                PageWarn(stringResource(s.message))
                PageOne {
                    PageRow(HugeIcons.Reload, stringResource(R.string.store_retry), onClick = { app.storePlans.request(source, port, asset, again = true) })
                }
            }
            is StorePlans.State.Ready -> if (item?.status != GameDownloads.Status.Done) {
                PageOne {
                    PageRow(
                        sourceIcon(paneOf(source)),
                        stringResource(R.string.store_download, storeName(source), Formatter.formatShortFileSize(context, s.planned.plan.totalBytes ?: 0)),
                        note, onClick = { starter.start(s.planned) },
                    )
                }
            }
            null -> Unit
        }
        if (starter.missing == StorePlans.Where.NeedGamesFolder) {
            PageNote(stringResource(R.string.steam_need_folder))
            AccountsRow { showingSettings = true }
        }
    }
    if (showingSettings) GameSourcesDialog(onDismiss = { showingSettings = false })
}

/** The way to the accounts, where a sign-in or a folder is missing. */
@Composable
internal fun AccountsRow(open: () -> Unit) = PageOne {
    PageRow(MingIcons.Account, stringResource(R.string.sources_title), onClick = open)
}

/** The keys of a download: on a page of rows, drawn as the page's keys. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DownloadKeys(paged: Boolean, main: Pair<String, () -> Unit>?, other: Pair<String, () -> Unit>?) {
    if (paged) PageButtons {
        main?.let { (text, act) -> PageButton(text, act, Modifier.weight(1f), primary = true) }
        other?.let { (text, act) -> PageButton(text, act, Modifier.weight(1f)) }
    } else FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        main?.let { (text, act) -> OutlinedButton(onClick = act, modifier = Modifier.focusRing()) { Text(text) } }
        other?.let { (text, act) -> TextButton(onClick = act, modifier = Modifier.focusRing()) { Text(text) } }
    }
}

/** The button that ends the wait. */
internal fun waitNow(reason: io.github.prayasj.portkraken.core.library.DownloadRules.Wait): Int =
    if (reason == io.github.prayasj.portkraken.core.library.DownloadRules.Wait.NETWORK) R.string.wait_try else R.string.wait_now

/** What a download waits for, by the player's own rules. */
@Composable
internal fun waitText(reason: io.github.prayasj.portkraken.core.library.DownloadRules.Wait): String = stringResource(when (reason) {
    io.github.prayasj.portkraken.core.library.DownloadRules.Wait.WIFI -> R.string.wait_wifi
    io.github.prayasj.portkraken.core.library.DownloadRules.Wait.CHARGER -> R.string.wait_charger
    io.github.prayasj.portkraken.core.library.DownloadRules.Wait.NIGHT -> R.string.wait_night
    io.github.prayasj.portkraken.core.library.DownloadRules.Wait.NETWORK -> R.string.wait_network
})

/** A download under way, paused or stopped: its progress, Pause / Resume and Cancel. */
@Composable
internal fun DownloadProgress(
    context: Context, item: GameDownloads.Item, running: String, paused: String, downloads: GameDownloads, key: String,
    paged: Boolean = false,
) {
    // Cancel deletes the files: not offered while a finished game is being repaired.
    val repairing = remember(key, item.status::class) { downloads.isRepairing(key) }
    when (val st = item.status) {
        is GameDownloads.Status.Running -> {
            val fraction = st.total?.takeIf { it > 0 }?.let { st.bytes.toFloat() / it }
            Text(running, style = MaterialTheme.typography.bodySmall)
            if (fraction != null) LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
            PaceNumbers(st.bytes, st.total, st.pace)
            val cancel = stringResource(R.string.cancel)
            DownloadKeys(paged, stringResource(R.string.romm_pause) to { downloads.pause(key) },
                if (repairing) null else cancel to { downloads.cancel(key) })
        }
        is GameDownloads.Status.Checking -> {
            if (isConsole) KrakenBusy(stringResource(R.string.files_checking), ::reading)
            else Text(stringResource(R.string.files_checking), style = MaterialTheme.typography.bodySmall)
            val fraction = st.total?.takeIf { it > 0 }?.let { st.bytes.toFloat() / it }
            if (fraction != null) LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
            DownloadKeys(paged, null, stringResource(R.string.files_check_stop) to { downloads.pause(key) })
        }
        is GameDownloads.Status.Zipping -> {
            Text(stringResource(R.string.store_zipping), style = MaterialTheme.typography.bodySmall)
            val fraction = st.total?.takeIf { it > 0 }?.let { st.bytes.toFloat() / it }
            if (fraction != null) LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        GameDownloads.Status.Queued -> ShortWait(stringResource(R.string.romm_dl_queued))
        is GameDownloads.Status.Waiting -> {
            Text(waitText(st.reason), style = MaterialTheme.typography.bodySmall)
            val cancel = stringResource(R.string.cancel)
            DownloadKeys(paged, stringResource(waitNow(st.reason)) to { downloads.resume(key) },
                if (repairing) null else cancel to { downloads.cancel(key) })
        }
        is GameDownloads.Status.Paused -> {
            Text(paused, style = MaterialTheme.typography.bodySmall)
            val cancel = stringResource(R.string.cancel)
            DownloadKeys(paged, stringResource(R.string.romm_resume) to { downloads.resume(key) },
                if (repairing) null else cancel to { downloads.cancel(key) })
        }
        is GameDownloads.Status.NoSpace, is GameDownloads.Status.Failed -> {
            Text(
                when (st) {
                    is GameDownloads.Status.NoSpace -> stringResource(R.string.romm_no_space, Formatter.formatShortFileSize(context, st.neededBytes))
                    is GameDownloads.Status.Failed -> stringResource(if (st.badHash) R.string.steam_err_hash else R.string.store_err_download)
                    else -> ""
                },
                color = MaterialTheme.colorScheme.error,
            )
            // Carries on from what is already there (a damaged file is fetched again).
            val cancel = stringResource(R.string.cancel)
            DownloadKeys(paged, stringResource(R.string.store_retry) to { downloads.resume(key) },
                if (repairing) null else cancel to { downloads.cancel(key) })
        }
        GameDownloads.Status.Done -> Unit
    }
}

/**
 * A file downloaded from Steam, GOG or Epic into a folder: "Ready in <folder>", how the port takes it
 * (choose that folder in the port, or nothing more when it went into the port's own folder), and
 * Delete files.
 */
@Composable
fun ReadyFromStore(port: Port, asset: Asset, item: GameDownloads.Item) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val manager = rememberInstallManager()
    val target = item.target as? GameDownloads.Target.Tree ?: return
    val ownFolder = asset.delivery.mode == DeliveryMode.SHARED_FOLDER
    val where = gamesFolderLabel(context, target.uri.toUri()) + (if (target.base.isNotBlank()) " > " + target.base else "")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ReadyBox {
            Text(stringResource(R.string.files_ready_in, where), color = ReadyGreen, style = MaterialTheme.typography.titleSmall)
            if (!ownFolder) {
                // One file (Starbound's packed.pak): the port asks for that file, not a folder.
                val single = item.plan.files.singleOrNull()
                if (single != null) Text(stringResource(R.string.files_pick_file, where + " > " + single.path.replace("/", " > ")),
                    style = MaterialTheme.typography.bodySmall)
                else Text(stringResource(R.string.gn_pick_path, where), style = MaterialTheme.typography.bodySmall)
            }
        }
        PageList(buildList {
            if (!ownFolder) add {
                PageRow(MingIcons.Play, stringResource(R.string.gn_open_port), onClick = {
                    (manager.installedFork(port) ?: port.recommendedFork)?.let { manager.play(port, it) }
                })
            }
            add { RepairRow { app.gameDownloads.repair(item.key) } }
            add { DeleteFilesButton(row = true) { app.gameDownloads.deleteFiles(item.key, keepFolder = ownFolder) } }
        })
        val repairs by app.gameDownloads.repairs.collectAsStateWithLifecycle()
        when (val r = repairs[item.key]) {
            is GameDownloads.Repair.Found -> PageNote(
                if (r.files == 0) stringResource(R.string.files_all_good) else pluralStringResource(R.plurals.files_repaired, r.files, r.files))
            GameDownloads.Repair.CouldNotCheck -> PageWarn(stringResource(R.string.files_check_failed))
            null -> Unit
        }
    }
}

/** "Check and repair", after saying that changed files go back to the store's. */
@Composable
private fun RepairRow(repair: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    PageRow(MingIcons.Refresh, stringResource(R.string.files_repair), onClick = { asking = true })
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.files_repair)) },
            text = { Text(stringResource(R.string.files_repair_text)) },
            confirmButton = {
                TextButton(onClick = { asking = false; repair() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.files_repair)) }
            },
            dismissButton = { TextButton(onClick = { asking = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** "Delete files", with a confirmation, then how much room it freed. As a [row] of a page's panel, or a button. */
@Composable
fun DeleteFilesButton(row: Boolean = false, delete: () -> Long) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    var freed by remember { mutableStateOf<Long?>(null) }
    var deleting by remember { mutableStateOf(false) }
    if (deleting) {
        ShortWait(stringResource(R.string.files_deleting), if (row) Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp) else Modifier)
        return
    }
    val done = freed?.let { stringResource(R.string.files_freed, Formatter.formatShortFileSize(context, it)) }
    if (row) PageRow(MingIcons.Trash, stringResource(R.string.files_delete), done, onClick = { asking = true })
    else {
        done?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        OutlinedButton(onClick = { asking = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.files_delete)) }
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(R.string.files_delete_title)) },
            text = { Text(stringResource(R.string.files_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    deleting = true
                    scope.launch {
                        freed = withContext(Dispatchers.IO) { delete() }
                        deleting = false
                    }
                }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.files_delete)) }
            },
            dismissButton = { TextButton(onClick = { asking = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/** "There's a new version of the game on Steam": Update (only the changed files) or Not now. */
@Composable
fun UpdateNotice(port: Port, asset: Asset) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val flags by app.updateFlags.flags.collectAsStateWithLifecycle()
    val key = "${port.id}/${asset.id}"
    val source = FileSource.entries.firstOrNull { it.id == flags[key] } ?: return
    val scope = rememberCoroutineScope()
    var failed by remember(key) { mutableStateOf(false) }
    var busy by remember(key) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (failed) PageWarn(stringResource(R.string.update_failed, storeName(source)))
        if (busy) PagePanel { ShortWait(stringResource(R.string.one_moment)) }
        PageList(listOf(
            {
                PageRow(
                    MingIcons.CircleUp, stringResource(R.string.update_now), stringResource(R.string.game_update_available, storeName(source)),
                    enabled = !busy,
                    onClick = {
                        busy = true
                        scope.launch {
                            failed = !app.storePlans.update(source, port, asset)
                            busy = false
                        }
                    },
                )
            },
            { PageRow(MingIcons.Close, stringResource(R.string.romm_not_now), onClick = { app.updateFlags.dismiss(key) }) },
        ))
    }
}
