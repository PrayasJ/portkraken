package io.github.prayasj.portkraken.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.cheats.OwnCheats.Problem
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** The player's own cheats for an installed game that is played alone. */
@Composable
internal fun OwnCheatsCard(game: PcGame) {
    val p = LocalPalette.current
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    val installed by app.windowsGames.games.collectAsStateWithLifecycle()
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    if (game.key !in installed || !remember(game.key, infos[game.key]) { app.ownCheats.allowed(game) }) return
    val all by app.ownCheats.all.collectAsStateWithLifecycle()
    LaunchedEffect(game.key) { app.ownCheats.look(game) }
    val kept = all[game.key] ?: return
    val table = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> app.ownCheats.addTable(game, uri) } }
    val trainer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let { uri -> app.ownCheats.addTrainer(game, uri) } }
    var warned by remember { mutableStateOf(false) }
    if (warned) ConfirmDialog(stringResource(R.string.och_trainer), stringResource(R.string.och_trainer_warn), stringResource(R.string.och_pick),
        onConfirm = { warned = false; runCatching { trainer.launch(arrayOf("*/*")) } }, onDismiss = { warned = false })
    Column(Modifier.fillMaxWidth().widthIn(max = 900.dp).background(p.surface, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.och_title), style = MaterialTheme.typography.titleLarge, color = p.text)
        Text(stringResource(R.string.och_help), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Told(stringResource(R.string.och_finder), stringResource(R.string.och_finder_help), Modifier.weight(1f))
            Switch(kept.finder, onCheckedChange = { app.ownCheats.finder(game, it) }, modifier = Modifier.focusRing())
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Told(
                stringResource(R.string.och_table),
                if (kept.table.isEmpty()) stringResource(R.string.och_table_help)
                else kept.table + "\n" + pluralStringResource(R.plurals.och_values, kept.values, kept.values) + if (kept.scripts > 0) ". " + pluralStringResource(R.plurals.och_scripts, kept.scripts, kept.scripts) else "",
                Modifier.weight(1f),
            )
            if (kept.table.isEmpty()) OutlinedButton(onClick = { runCatching { table.launch(arrayOf("*/*")) } }, enabled = !kept.busy, modifier = Modifier.focusRing()) { Text(stringResource(R.string.och_pick)) }
            else TextButton(onClick = { app.ownCheats.dropTable(game) }, enabled = !kept.busy, modifier = Modifier.focusRing()) { Text(stringResource(R.string.mods_delete)) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Told(stringResource(R.string.och_trainer), kept.trainer.ifEmpty { stringResource(R.string.och_trainer_help) } + "\n" + stringResource(R.string.och_trainer_wand), Modifier.weight(1f))
            if (kept.trainer.isEmpty()) OutlinedButton(onClick = { warned = true }, enabled = !kept.busy, modifier = Modifier.focusRing()) { Text(stringResource(R.string.och_pick)) }
            else TextButton(onClick = { app.ownCheats.dropTrainer(game) }, enabled = !kept.busy, modifier = Modifier.focusRing()) { Text(stringResource(R.string.mods_delete)) }
        }
        kept.problem?.let { why ->
            Text(stringResource(when (why) {
                Problem.TABLE -> R.string.och_error_table
                Problem.TRAINER -> R.string.och_error_trainer
                Problem.SPACE -> R.string.mods_err_space
                Problem.RUNNING -> R.string.pmd_error_running
            }), style = MaterialTheme.typography.bodyMedium, color = p.alert)
        }
        if (kept.busy) ShortWait(stringResource(R.string.mods_working))
    }
}

@Composable
private fun Told(title: String, text: String, modifier: Modifier) = Column(modifier.padding(end = 14.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
    val p = LocalPalette.current
    Text(title, style = MaterialTheme.typography.titleMedium, color = p.text)
    Text(text, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 5, overflow = TextOverflow.Ellipsis)
}
