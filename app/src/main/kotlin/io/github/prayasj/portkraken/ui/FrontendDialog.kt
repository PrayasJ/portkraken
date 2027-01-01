package io.github.prayasj.portkraken.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.sources.Frontends
import io.github.prayasj.portkraken.sources.Frontends.Frontend
import io.github.prayasj.portkraken.sources.PcGame
import kotlinx.coroutines.launch

/** Which frontend to add [game] to; asks for its folder the first time. */
@Composable
internal fun FrontendDialog(game: PcGame, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picking by rememberSaveable { mutableStateOf(Frontend.ES_DE) }

    fun add(frontend: Frontend) = scope.launch {
        val message = when (Frontends.add(context, frontend, game)) {
            Frontends.Result.DONE -> if (frontend == Frontend.ES_DE) R.string.frontend_done_esde else R.string.frontend_done_pegasus
            Frontends.Result.NOT_ES_DE -> R.string.frontend_not_esde
            Frontends.Result.FAILED -> R.string.frontend_failed
        }
        // A folder that didn't work is asked for again.
        if (message == R.string.frontend_not_esde || message == R.string.frontend_failed) Frontends.forget(context, frontend)
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        onClose()
    }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.data?.let {
            Frontends.keep(context, picking, it)
            add(picking)
        }
    }
    fun choose(frontend: Frontend) {
        if (Frontends.folder(context, frontend) != null) {
            add(frontend)
            return
        }
        picking = frontend
        runCatching { pick.launch(Frontends.pickFolderIntent(frontend)) }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.frontend_add)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { choose(Frontend.ES_DE) }, modifier = Modifier.fillMaxWidth().focusRing()) { Text("ES-DE") }
                Text(stringResource(R.string.frontend_help_esde), style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { choose(Frontend.PEGASUS) }, modifier = Modifier.fillMaxWidth().focusRing()) { Text("Pegasus") }
                Text(stringResource(R.string.frontend_help_pegasus), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onClose, modifier = Modifier.focusRing()) { Text(stringResource(android.R.string.cancel)) } },
    )
}
