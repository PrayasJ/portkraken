package io.github.prayasj.portkraken.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.library.SaveCopy
import io.github.prayasj.portkraken.data.SaveBackups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

/** Copies of a port's saves: the two folders, "Back up now", and the copies there are to go back to. */
@Composable
internal fun SavesSection(port: Port) {
    val context = LocalContext.current
    val backups = remember(context) { (context.applicationContext as PortKrakenApplication).saveBackups }
    val folder by backups.folder.collectAsStateWithLifecycle()
    val saves by backups.saves.collectAsStateWithLifecycle()
    val states by backups.states.collectAsStateWithLifecycle()
    val state = states[port.id]
    val busy = state == SaveBackups.State.BackingUp || state == SaveBackups.State.Restoring
    var restoring by remember(port.id) { mutableStateOf<SaveCopy?>(null) }
    val copies by produceState(emptyList<SaveCopy>(), folder, state) { value = withContext(Dispatchers.IO) { backups.copies(port.id) } }

    fun keep(uri: Uri) = runCatching { context.contentResolver.takePersistableUriPermission(uri, READ_WRITE) }.isSuccess
    val pickSaves = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.data?.let { if (keep(it)) backups.setSaves(port.id, it) }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.data?.let { if (keep(it)) backups.setFolder(it) }
    }
    val picker = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(READ_WRITE or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.saves_help), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FolderRow(stringResource(R.string.saves_from), saves[port.id]?.toUri(), !busy) { runCatching { pickSaves.launch(picker) } }
        FolderRow(stringResource(R.string.saves_to), folder?.toUri(), !busy) { runCatching { pickFolder.launch(picker) } }
        when (state) {
            SaveBackups.State.BackingUp, SaveBackups.State.Restoring -> SearchWait(stringResource(if (state == SaveBackups.State.Restoring) R.string.saves_restoring else R.string.saves_backing_up))
            is SaveBackups.State.Saved -> Text(pluralStringResource(R.plurals.saves_saved, state.files, state.files))
            is SaveBackups.State.Restored -> Text(pluralStringResource(R.plurals.saves_restored, state.files, state.files))
            is SaveBackups.State.Failed -> Text(
                stringResource(when (state.problem) {
                    SaveBackups.Problem.NO_SAVES -> R.string.saves_err_none
                    SaveBackups.Problem.TOO_BIG -> R.string.saves_err_big
                    SaveBackups.Problem.BAD_COPY -> R.string.saves_err_copy
                    SaveBackups.Problem.FOLDER -> R.string.saves_err_folder
                }),
                color = MaterialTheme.colorScheme.error,
            )
            null -> Unit
        }
        val ready = saves[port.id] != null && folder != null
        if (ready) Button(onClick = { backups.backUp(port.id) }, enabled = !busy, modifier = Modifier.focusRing()) { Text(stringResource(R.string.saves_back_up)) }
        if (saves[port.id] != null) copies.forEach { copy ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(whenText(copy), Modifier.weight(1f))
                TextButton(onClick = { restoring = copy }, enabled = !busy, modifier = Modifier.focusRing()) { Text(stringResource(R.string.saves_restore)) }
            }
        }
    }
    restoring?.let { copy ->
        ConfirmDialog(
            title = stringResource(R.string.saves_restore_title, whenText(copy)),
            text = stringResource(R.string.saves_restore_text),
            confirm = stringResource(R.string.saves_restore),
            onConfirm = {
                backups.restore(copy)
                restoring = null
            },
            onDismiss = { restoring = null },
        )
    }
}

private fun whenText(copy: SaveCopy): String = copy.at.format(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT))

@Composable
internal fun FolderRow(label: String, tree: Uri?, enabled: Boolean, onPick: () -> Unit) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            Text(
                tree?.let { runCatching { gamesFolderLabel(context, it) }.getOrNull() } ?: stringResource(R.string.saves_not_chosen),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        OutlinedButton(onClick = onPick, enabled = enabled, modifier = Modifier.focusRing()) {
            Text(stringResource(if (tree == null) R.string.saves_choose else R.string.saves_change))
        }
    }
}
