package io.github.prayasj.portkraken.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.library.PcMod
import io.github.prayasj.portkraken.mods.PcModShelf
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** The mods of an installed PC game: add, order, turn on and off. Not for games with an anti-cheat, which changed files would set off. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PcModsCard(game: PcGame) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val installed by app.windowsGames.games.collectAsStateWithLifecycle()
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    if (game.key !in installed || !app.windowsGames.whole(game.key, downloads) || app.ownGames.of(game)?.installer?.isNotEmpty() == true) return
    if (remember(game.key) { app.windowsGames.guarded(game) }) return
    val shelves by app.pcMods.shelves.collectAsStateWithLifecycle()
    LaunchedEffect(game.key) { app.pcMods.look(game) }
    val shelf = shelves[game.key] ?: return
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) app.pcMods.add(game, uris) }
    var placing by remember(game.key) { mutableStateOf<PcMod?>(null) }
    var deleting by remember(game.key) { mutableStateOf<PcMod?>(null) }
    placing?.let { mod -> PlaceDialog(game, mod) { placing = null } }
    deleting?.let { mod ->
        ConfirmDialog(stringResource(R.string.mods_delete_title, mod.name), stringResource(R.string.mods_delete_text), stringResource(R.string.mods_delete),
            onConfirm = { app.pcMods.remove(game, mod.id); deleting = null }, onDismiss = { deleting = null })
    }
    val free = !shelf.busy
    // A mod that is off has no place yet.
    @Composable fun help(mod: PcMod) = if (mod.on) mod.folder.ifEmpty { stringResource(R.string.pmd_root) } else stringResource(R.string.pmd_first)
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageNote(stringResource(R.string.pmd_help) + if (shelf.mods.size > 1) " " + stringResource(R.string.pmd_order) else "")
        if (shelf.mods.isNotEmpty()) {
            PageNote(stringResource(R.string.pmd_on, shelf.mods.count { it.on }, shelf.mods.size))
            PageList(shelf.mods.map { mod ->
                {
                    PageSwitchRow(MingIcons.Puzzle, mod.name, help(mod), mod.on, enabled = free) {
                        if (it) placing = mod else app.pcMods.on(game, mod.id, null)
                    }
                }
            })
        }
        if (shelf.shared.isNotEmpty()) PageNote(stringResource(R.string.pmd_shared, shelf.shared.joinToString(", ")))
        shelf.problem?.let { why ->
            PageWarn(stringResource(when (why) {
                PcModShelf.Problem.ARCHIVE -> R.string.pmd_error_archive
                PcModShelf.Problem.SPACE -> R.string.mods_err_space
                PcModShelf.Problem.RUNNING -> R.string.pmd_error_running
                PcModShelf.Problem.FOLDER -> R.string.pmd_error_folder
            }))
        }
        if (shelf.busy) ShortWait(stringResource(R.string.mods_working))
        PageButtons {
            PageButton(stringResource(R.string.pmd_add), { runCatching { pick.launch(arrayOf("*/*")) } }, Modifier.weight(1f), primary = true, enabled = free)
            if (shelf.mods.count { it.on } > 1) PageButton(stringResource(R.string.pmd_all_off), { app.pcMods.allOff(game) }, Modifier.weight(1f), enabled = free)
        }
        if (shelf.mods.isNotEmpty()) PageList(buildList {
            if (shelf.mods.size > 1) {
                add {
                    val movable = shelf.mods.drop(1)
                    ModPickRow(
                        MingIcons.Up, stringResource(R.string.pmd_up), stringResource(R.string.cmods_up_help),
                        movable.map { it.name to help(it) }, enabled = free,
                    ) { app.pcMods.swap(game, movable[it].id, -1) }
                }
                add {
                    val movable = shelf.mods.dropLast(1)
                    ModPickRow(
                        MingIcons.Down, stringResource(R.string.pmd_down), stringResource(R.string.cmods_down_help),
                        movable.map { it.name to help(it) }, enabled = free,
                    ) { app.pcMods.swap(game, movable[it].id, 1) }
                }
            }
            add {
                ModPickRow(
                    MingIcons.Trash, stringResource(R.string.cmods_delete), stringResource(R.string.cmods_delete_help),
                    shelf.mods.map { it.name to help(it) }, enabled = free,
                ) { deleting = shelf.mods[it] }
            }
        })
        PageNote(stringResource(R.string.pmd_own_risk))
    }
}

/** Where in the game a mod goes, and what it would put there. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlaceDialog(game: PcGame, mod: PcMod, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    val found by produceState<Pair<List<String>, List<String>>?>(null, mod.id) { value = app.pcMods.places(game, mod.id) }
    var folder by remember(mod.id) { mutableStateOf(mod.folder) }
    val prefix = folder.trim().trim('/').let { if (it.isEmpty()) "" else "$it/" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(mod.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.pmd_place), style = MaterialTheme.typography.titleMedium, color = p.text)
                Text(stringResource(R.string.pmd_place_help))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    found?.first.orEmpty().forEach { place -> PickChip(place.ifEmpty { stringResource(R.string.pmd_root) }, place == folder.trim().trim('/'), reveal = false) { folder = place } }
                }
                OutlinedTextField(folder, { folder = it.take(200).replace('\\', '/') }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.pmd_other)) })
                val files = found?.second.orEmpty()
                Text((files.take(SHOWN).map { prefix + it } + if (files.size > SHOWN) listOf("+${files.size - SHOWN}") else emptyList()).joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
        },
        confirmButton = { Button(onClick = { app.pcMods.on(game, mod.id, folder); onDismiss() }, enabled = found != null, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pmd_use)) } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}

private const val SHOWN = 8
