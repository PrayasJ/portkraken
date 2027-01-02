package io.github.prayasj.portkraken.ui

import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
    val newest = now.copies.firstOrNull()
    val told = when (now.work) {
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
            null -> null
        }
    }
    val have = if (newest == null) stringResource(R.string.psv_none) else
        pluralStringResource(R.plurals.psv_have, now.copies.size, now.copies.size, agoText(newest.info.time))
    Column(Modifier.fillMaxWidth().widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PageHeading(stringResource(R.string.psv_title))
        if (told != null) when (now.note) {
            Note.RUNNING, Note.TOO_BIG, Note.BAD_COPY, Note.OTHER_GAME, Note.FAILED -> PageWarn(told)
            else -> PageNote(told)
        }
        PageList(buildList {
            add { SaveRow(MingIcons.SaveDisk, stringResource(R.string.psv_save), have, free) { app.pcSaves.save(game) } }
            if (now.copies.isNotEmpty()) add {
                SaveRow(HugeIcons.Restore, stringResource(R.string.psv_restore), stringResource(R.string.cur_saves_restore_help), free) { picking = true }
            }
            add { SaveRow(MingIcons.Send, stringResource(R.string.psv_send), stringResource(R.string.cur_saves_give_help), free) { giving = true } }
            add { SaveRow(MingIcons.Download, stringResource(R.string.psv_take), stringResource(R.string.cur_saves_take_help), free) { taking = true } }
            if (newest != null) add {
                SaveRow(HugeIcons.Document, stringResource(R.string.psv_write), stringResource(R.string.cur_saves_write_help), free) {
                    runCatching { out.launch("${game.title.filter { it.isLetterOrDigit() || it in " -_" }.trim().ifEmpty { "Game" }} saves.zip") }
                }
            }
            add {
                SaveRow(MingIcons.FolderOpen, stringResource(R.string.psv_bring), stringResource(R.string.cur_saves_open_help), free) {
                    runCatching { from.launch(arrayOf("application/zip", "application/octet-stream")) }
                }
            }
        })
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
        ConfirmDialog(
            stringResource(R.string.psv_restore), stringResource(R.string.psv_restore_sure), stringResource(R.string.psv_restore),
            onConfirm = { restoring = null; app.pcSaves.restore(game, copy) }, onDismiss = { restoring = null },
        )
    }
}
