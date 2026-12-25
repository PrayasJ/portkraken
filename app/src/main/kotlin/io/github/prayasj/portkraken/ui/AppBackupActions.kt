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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import android.widget.Toast
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.library.AppBackup
import kotlinx.coroutines.launch
import java.time.LocalDate

/** "Save a backup" and "Restore a backup" of this app's own data, for the settings. */
internal class AppBackupActions(val save: () -> Unit, val restore: () -> Unit)

@Composable
internal fun rememberAppBackupActions(ports: List<Port>): AppBackupActions {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val scope = rememberCoroutineScope()
    val openBatch = LocalOpenBatch.current
    val latest by rememberUpdatedState(ports)
    var found by remember { mutableStateOf<AppBackup?>(null) }
    fun say(text: Int) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) scope.launch { say(if (app.appBackups.save(uri, latest)) R.string.backup_saved else R.string.backup_err_save) }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch { app.appBackups.read(uri)?.let { found = it } ?: say(R.string.backup_err_read) }
    }
    found?.let { backup ->
        AlertDialog(
            onDismissRequest = { found = null },
            title = { Text(stringResource(R.string.backup_restore)) },
            text = { Text(stringResource(R.string.backup_restore_text, backup.favorites.size, backup.collections.size, backup.installed.size)) },
            confirmButton = {
                TextButton(onClick = {
                    found = null
                    app.appBackups.apply(backup)
                    say(R.string.backup_restored)
                    // The games come back with the same screen that installs several at once.
                    if (backup.installed.isNotEmpty()) openBatch(backup.installed)
                }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.backup_restore_do)) }
            },
            dismissButton = { TextButton(onClick = { found = null }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
        )
    }
    return remember {
        AppBackupActions(
            { runCatching { create.launch("PortKraken-${LocalDate.now()}.json") } },
            // Some file apps call a .json "octet-stream": any file may be chosen, and is checked.
            { runCatching { open.launch(arrayOf("*/*")) } },
        )
    }
}
