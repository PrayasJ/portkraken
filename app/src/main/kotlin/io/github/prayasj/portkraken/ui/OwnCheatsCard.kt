package io.github.prayasj.portkraken.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
    Column(Modifier.fillMaxWidth().widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeading(stringResource(R.string.och_title))
        PageList(buildList {
            add { PageSwitchRow(MingIcons.Search, stringResource(R.string.och_finder), stringResource(R.string.och_finder_help), kept.finder) { app.ownCheats.finder(game, it) } }
            if (kept.table.isEmpty()) add {
                ChooseRow(HugeIcons.Document, stringResource(R.string.och_table), stringResource(R.string.och_table_help), !kept.busy) { runCatching { table.launch(arrayOf("*/*")) } }
            } else {
                add {
                    PageRow(
                        HugeIcons.Document, stringResource(R.string.och_table),
                        kept.table + "\n" + pluralStringResource(R.plurals.och_values, kept.values, kept.values) + if (kept.scripts > 0) ". " + pluralStringResource(R.plurals.och_scripts, kept.scripts, kept.scripts) else "",
                    )
                }
                add { DeleteRow(stringResource(R.string.cur_cheats_delete_table_help), !kept.busy) { app.ownCheats.dropTable(game) } }
            }
            if (kept.trainer.isEmpty()) add {
                ChooseRow(
                    MingIcons.Desktop, stringResource(R.string.och_trainer),
                    stringResource(R.string.och_trainer_help) + "\n" + stringResource(R.string.och_trainer_wand), !kept.busy,
                ) { warned = true }
            } else {
                add { PageRow(MingIcons.Desktop, stringResource(R.string.och_trainer), kept.trainer + "\n" + stringResource(R.string.och_trainer_wand)) }
                add { DeleteRow(stringResource(R.string.cur_cheats_delete_trainer_help), !kept.busy) { app.ownCheats.dropTrainer(game) } }
            }
        })
        kept.problem?.let { why ->
            PageWarn(stringResource(when (why) {
                Problem.TABLE -> R.string.och_error_table
                Problem.TRAINER -> R.string.och_error_trainer
                Problem.SPACE -> R.string.mods_err_space
                Problem.RUNNING -> R.string.pmd_error_running
            }))
        }
        if (kept.busy) ShortWait(stringResource(R.string.mods_working))
    }
}

/** A file that isn't there yet: the row asks for it. */
@Composable
private fun ChooseRow(icon: ImageVector, title: String, help: String, enabled: Boolean, onClick: () -> Unit) = PageRow(
    icon, title, help, onClick = onClick, enabled = enabled,
    end = { Text(stringResource(R.string.och_pick), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = LocalPalette.current.accentText) },
)

@Composable
private fun DeleteRow(help: String, enabled: Boolean, onClick: () -> Unit) =
    PageRow(MingIcons.Trash, stringResource(R.string.mods_delete), help, onClick = onClick, enabled = enabled, end = {})
