package io.github.prayasj.portkraken.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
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
    val p = LocalPalette.current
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
    Column(Modifier.fillMaxWidth().widthIn(max = 900.dp).background(p.surface, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.pmd_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = p.text)
            if (shelf.mods.isNotEmpty()) Text(stringResource(R.string.pmd_on, shelf.mods.count { it.on }, shelf.mods.size), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        }
        Text(stringResource(R.string.pmd_help) + " " + stringResource(R.string.pmd_own_risk), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        shelf.mods.forEachIndexed { n, mod ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(mod.name, style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(if (mod.on) mod.folder.ifEmpty { stringResource(R.string.pmd_root) } else stringResource(R.string.pmd_first), style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (n > 0) TextButton(onClick = { app.pcMods.swap(game, mod.id, -1) }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pmd_up)) }
                        if (n < shelf.mods.lastIndex) TextButton(onClick = { app.pcMods.swap(game, mod.id, 1) }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pmd_down)) }
                        TextButton(onClick = { deleting = mod }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.mods_delete)) }
                    }
                }
                Switch(mod.on, onCheckedChange = { if (it) placing = mod else app.pcMods.on(game, mod.id, null) }, enabled = free, modifier = Modifier.focusRing())
            }
        }
        if (shelf.mods.size > 1) Text(stringResource(R.string.pmd_order), style = MaterialTheme.typography.bodySmall, color = p.muted)
        if (shelf.shared.isNotEmpty()) Text(stringResource(R.string.pmd_shared, shelf.shared.joinToString(", ")), style = MaterialTheme.typography.bodySmall, color = p.muted)
        shelf.problem?.let { why ->
            Text(stringResource(when (why) {
                PcModShelf.Problem.ARCHIVE -> R.string.pmd_error_archive
                PcModShelf.Problem.SPACE -> R.string.mods_err_space
                PcModShelf.Problem.RUNNING -> R.string.pmd_error_running
                PcModShelf.Problem.FOLDER -> R.string.pmd_error_folder
            }), style = MaterialTheme.typography.bodyMedium, color = p.alert)
        }
        if (shelf.busy) ShortWait(stringResource(R.string.mods_working))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { runCatching { pick.launch(arrayOf("*/*")) } }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pmd_add)) }
            if (shelf.mods.count { it.on } > 1) OutlinedButton(onClick = { app.pcMods.allOff(game) }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pmd_all_off)) }
        }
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
