package io.github.prayasj.portkraken.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import android.text.format.Formatter
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.library.Mod
import io.github.prayasj.portkraken.core.library.ModRules
import io.github.prayasj.portkraken.mods.ModManager
import io.github.prayasj.portkraken.mods.SteamWorkshop
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The mods of a port: where they go, each with its switch, and how to add more. */
@Composable
internal fun ModsSection(port: Port) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val mods = app.mods
    val folders by mods.folders.collectAsStateWithLifecycle()
    val all by mods.mods.collectAsStateWithLifecycle()
    val states by mods.states.collectAsStateWithLifecycle()
    val portFolders by app.portFolders.folders.collectAsStateWithLifecycle()
    val login by app.steam.login.collectAsStateWithLifecycle()
    val folder = folders[port.id]
    val own = all[port.id].orEmpty()
    val state = states[port.id]
    val busy = state == ModManager.State.Busy
    var placing by remember(port.id) { mutableStateOf<Mod?>(null) }
    var deleting by remember(port.id) { mutableStateOf<Mod?>(null) }
    var workshop by rememberSaveable(port.id) { mutableStateOf(false) }
    val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val tree = result.data?.data ?: return@rememberLauncherForActivityResult
        if (runCatching { context.contentResolver.takePersistableUriPermission(tree, flags) }.isSuccess) mods.setFolder(port.id, tree)
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) mods.add(port.id, uris) }
    val appId = port.steamFor(null)?.appid?.toInt()

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageNote(stringResource(R.string.mods_help))
        val changeable = !busy && mods.canChangeFolder(port.id)
        val chosen = folder?.let { runCatching { gamesFolderLabel(context, Uri.parse(it)) }.getOrNull() }
        PageList(buildList {
            add {
                PageRow(
                    HugeIcons.Folder, stringResource(R.string.mods_folder), chosen ?: stringResource(R.string.saves_not_chosen),
                    onClick = { runCatching { pickFolder.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(flags or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)) }; Unit }
                        .takeIf { changeable },
                    end = {
                        Text(
                            stringResource(if (folder == null) R.string.saves_choose else R.string.saves_change),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (changeable) LocalPalette.current.accentText else LocalPalette.current.muted.copy(alpha = 0.5f),
                        )
                    },
                )
            }
            // The port's own folder, when the app already has it.
            if (folder == null) portFolders[port.id]?.let { known ->
                add { PageRow(HugeIcons.FolderOpen, stringResource(R.string.mods_use_port_folder), onClick = { mods.setFolder(port.id, Uri.parse(known)) }) }
            }
        })
        if (busy) SearchWait(stringResource(R.string.mods_working))
        (state as? ModManager.State.Failed)?.let { failed ->
            PageWarn(when (failed.problem) {
                ModManager.Problem.NOT_ZIP -> stringResource(R.string.mods_err_zip)
                ModManager.Problem.UNSAFE -> stringResource(R.string.mods_err_unsafe)
                ModManager.Problem.FOLDER -> stringResource(R.string.mods_err_folder)
                ModManager.Problem.SPACE -> stringResource(R.string.mods_err_space)
                ModManager.Problem.CLASH -> stringResource(R.string.mods_err_clash, failed.detail)
            })
        }
        // A mod left half done counts as on: its switch takes it out.
        fun state(mod: Mod) = mod.on || mod.files.isNotEmpty()
        @Composable fun help(mod: Mod) =
            if (mod.on) pluralStringResource(R.plurals.mods_on, mod.files.size, mod.files.size) else stringResource(if (mod.files.isEmpty()) R.string.mods_off else R.string.mods_half)
        if (own.isNotEmpty()) PageList(own.map { mod ->
            {
                PageSwitchRow(MingIcons.Puzzle, mod.name, help(mod), state(mod), enabled = !busy && (state(mod) || folder != null)) {
                    if (it) placing = mod else mods.turnOff(port.id, mod.id)
                }
            }
        })
        PageButtons {
            PageButton(stringResource(R.string.mods_add), { runCatching { pickFiles.launch(arrayOf("*/*")) } }, Modifier.weight(1f), primary = true, enabled = !busy)
        }
        val actions = buildList<@Composable () -> Unit> {
            if (appId != null && login?.expired == false) add {
                PageRow(MingIcons.Package, stringResource(R.string.mods_workshop), stringResource(R.string.cmods_workshop_help), onClick = { workshop = true })
            }
            if (own.isNotEmpty()) add {
                ModPickRow(
                    MingIcons.Trash, stringResource(R.string.cmods_delete), stringResource(R.string.cmods_delete_help),
                    own.map { it.name to help(it) }, enabled = !busy,
                ) { deleting = own[it] }
            }
        }
        if (actions.isNotEmpty()) PageList(actions)
        PageNote(stringResource(R.string.pmd_own_risk))
    }
    placing?.let { mod -> PlaceDialog(port, mod, mods) { placing = null } }
    deleting?.let { mod ->
        ConfirmDialog(
            stringResource(R.string.mods_delete_title, mod.name), stringResource(R.string.mods_delete_text), stringResource(R.string.mods_delete),
            onConfirm = {
                mods.delete(port.id, mod.id)
                deleting = null
            },
            onDismiss = { deleting = null },
        )
    }
    if (workshop && appId != null) WorkshopDialog(port, appId, app.workshop) { workshop = false }
}

/** A row for something done to one mod: pressing it asks which, among [mods] (name and the line under it). */
@Composable
internal fun ModPickRow(icon: ImageVector, title: String, help: String, mods: List<Pair<String, String>>, enabled: Boolean, pick: (Int) -> Unit) {
    var choosing by rememberSaveable { mutableStateOf(false) }
    PageRow(icon, title, help, onClick = { choosing = true }, enabled = enabled)
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PageList(mods.mapIndexed { i, (name, line) -> { PageRow(MingIcons.Puzzle, name, line, onClick = { choosing = false; pick(i) }) } })
            }
        },
        confirmButton = { TextButton(onClick = { choosing = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Where a mod goes inside the port's folder, and what it would put there. */
@Composable
private fun PlaceDialog(port: Port, mod: Mod, mods: ModManager, onDismiss: () -> Unit) {
    var folder by rememberSaveable(mod.id) { mutableStateOf(mod.folder) }
    val files by produceState(emptyList<String>(), mod.id) { value = withContext(Dispatchers.IO) { mods.files(port.id, mod.id) } }
    val prefix = folder.trim().trim('/').let { if (it.isEmpty()) "" else "$it/" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(mod.name) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.mods_place_help))
                OutlinedTextField(folder, { folder = it.take(200) }, singleLine = true, label = { Text(stringResource(R.string.mods_place)) }, placeholder = { Text("mods") })
                Text((files.take(SHOWN).map { prefix + it } + if (files.size > SHOWN) listOf("+${files.size - SHOWN}") else emptyList()).joinToString("\n"), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                mods.turnOn(port.id, mod.id, folder)
                onDismiss()
            }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.mods_turn_on)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val SHOWN = 8

/** The items of a game's Workshop the player is subscribed to, or one by its link. */
@Composable
private fun WorkshopDialog(port: Port, appId: Int, workshop: SteamWorkshop, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val lists by workshop.lists.collectAsStateWithLifecycle()
    val problems by workshop.problems.collectAsStateWithLifecycle()
    val asked by workshop.asked.collectAsStateWithLifecycle()
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    val mods by app.mods.mods.collectAsStateWithLifecycle()
    var link by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(appId) { workshop.list(appId) }

    @Composable fun Get(id: Long) {
        when {
            mods[port.id].orEmpty().any { it.workshop == id } -> Text(stringResource(R.string.mods_added))
            id in asked || SteamWorkshop.PREFIX + id in downloads -> Text(stringResource(R.string.phase_downloading))
            else -> TextButton(onClick = { workshop.bring(port.id, appId, id) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.mods_get)) }
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.mods_workshop)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.mods_workshop_help), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(link, { link = it.take(300) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.mods_link)) })
                ModRules.workshopId(link)?.let { id ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$id", Modifier.weight(1f))
                        Get(id)
                    }
                    problems[id]?.let { Text(stringResource(app.storePlans.steamMessage(it)), color = MaterialTheme.colorScheme.error) }
                }
                when (val list = lists[appId]) {
                    null, SteamWorkshop.Listing.Loading -> SearchWait(stringResource(R.string.mods_working))
                    is SteamWorkshop.Listing.Failed -> {
                        Text(stringResource(app.storePlans.steamMessage(list.reason)), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { workshop.list(appId, again = true) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.store_retry)) }
                    }
                    is SteamWorkshop.Listing.Ready -> if (list.items.isEmpty()) Text(stringResource(R.string.mods_workshop_none)) else list.items.forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(problems[item.id]?.let { stringResource(app.storePlans.steamMessage(it)) } ?: Formatter.formatShortFileSize(context, item.size), style = MaterialTheme.typography.bodySmall)
                            }
                            Get(item.id)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_close)) } },
    )
}
