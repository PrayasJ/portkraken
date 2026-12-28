package io.github.prayasj.portkraken.ui

import android.text.format.DateUtils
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.sources.PcSaveCopies
import io.github.prayasj.portkraken.sources.PcSaveCopies.Note
import io.github.prayasj.portkraken.sources.PcSaveCopies.Work
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import java.io.File

/** The copies of an installed game's saves: made after each time it was played, put back or carried to another device from here. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PcSavesCard(game: PcGame) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val installed by app.windowsGames.games.collectAsStateWithLifecycle()
    val jobs by app.gameDownloads.items.collectAsStateWithLifecycle()
    if (game.key !in installed || !app.windowsGames.whole(game.key, jobs) || app.ownGames.of(game)?.installer?.isNotEmpty() == true) return
    LaunchedEffect(game.key) { app.pcSaves.look(game) }
    val all by app.pcSaves.status.collectAsStateWithLifecycle()
    val now = all[game.key] ?: return
    var picking by remember(game.key) { mutableStateOf(false) }
    var restoring by remember(game.key) { mutableStateOf<PcSaveCopies.Copy?>(null) }
    var giving by remember(game.key) { mutableStateOf(false) }
    var taking by remember(game.key) { mutableStateOf(false) }
    val out = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { to -> now.copies.firstOrNull()?.let { if (to != null) app.pcSaves.write(game, it, to) } }
    val from = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) app.pcSaves.bring(game, it) }
    val free = now.work == null
    Column(Modifier.fillMaxWidth().widthIn(max = 900.dp).background(p.surface, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.psv_title), style = MaterialTheme.typography.titleLarge, color = p.text)
        val newest = now.copies.firstOrNull()
        val text = when (now.work) {
            Work.SAVING -> stringResource(R.string.psv_saving)
            Work.RESTORING -> stringResource(R.string.psv_restoring)
            null -> when (now.note) {
                Note.SAVED -> stringResource(R.string.psv_saved)
                Note.SAME -> stringResource(R.string.psv_same)
                Note.NOTHING -> stringResource(R.string.psv_nothing)
                Note.RESTORED -> stringResource(R.string.psv_restored)
                Note.WRITTEN -> stringResource(R.string.psv_written)
                Note.RUNNING -> stringResource(R.string.cloud_running)
                Note.TOO_BIG -> stringResource(R.string.psv_too_big)
                Note.BAD_COPY -> stringResource(R.string.psv_bad)
                Note.OTHER_GAME -> stringResource(R.string.psv_other)
                Note.FAILED -> stringResource(R.string.psv_failed)
                null -> if (newest == null) stringResource(R.string.psv_none) else
                    pluralStringResource(R.plurals.psv_have, now.copies.size, now.copies.size, agoText(newest.info.time))
            }
        }
        Text(text, style = MaterialTheme.typography.bodyMedium, color = p.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = { app.pcSaves.save(game) }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.psv_save)) }
            if (now.copies.isNotEmpty()) OutlinedButton(onClick = { picking = true }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.psv_restore)) }
            OutlinedButton(onClick = { giving = true }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.psv_send)) }
            OutlinedButton(onClick = { taking = true }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.psv_take)) }
            if (newest != null) TextButton(onClick = { runCatching { out.launch("${game.title.filter { it.isLetterOrDigit() || it in " -_" }.trim().ifEmpty { "Game" }} saves.zip") } }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.psv_write)) }
            TextButton(onClick = { runCatching { from.launch(arrayOf("application/zip", "application/octet-stream")) } }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.psv_bring)) }
        }
    }
    if (giving) NearGiveDialog(game, saves = true) { giving = false }
    if (taking) {
        val coming = remember { File(context.cacheDir, "near/coming-saves.zip") }
        NearTakeDialog(game, saves = coming, onYes = { taking = false; app.pcSaves.bring(game, coming) }) { taking = false }
    }
    if (picking) AlertDialog(
        onDismissRequest = { picking = false },
        title = { Text(stringResource(R.string.psv_pick)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                now.copies.forEach { copy ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(DateUtils.formatDateTime(context, copy.info.time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL), color = p.text)
                            Text(sizeText(copy.bytes), style = MaterialTheme.typography.bodySmall, color = p.muted)
                        }
                        TextButton(onClick = { picking = false; restoring = copy }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.psv_restore)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { picking = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
    restoring?.let { copy ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text(stringResource(R.string.psv_restore)) },
            text = { Text(stringResource(R.string.psv_restore_sure)) },
            confirmButton = { Button(onClick = { restoring = null; app.pcSaves.restore(game, copy) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.psv_restore)) } },
            dismissButton = { TextButton(onClick = { restoring = null }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
        )
    }
}
