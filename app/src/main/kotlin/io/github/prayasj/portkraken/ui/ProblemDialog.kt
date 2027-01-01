package io.github.prayasj.portkraken.ui

import android.widget.Toast
import androidx.compose.material3.Button
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import kotlinx.coroutines.launch

/** A problem report to PortKraken. The log goes only when ticked, and is shown as it will be sent. */
@Composable
internal fun ProblemDialog(game: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as PortKrakenApplication
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf("") }
    var attach by rememberSaveable { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    val log by produceState("") { value = app.stats.lastLog() }
    BannerScreen(stringResource(R.string.prob_title), HugeIcons.Warning, onDismiss) {
        OutlinedTextField(text, { text = it.take(2000) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.prob_what)) }, minLines = 3)
        Text(stringResource(R.string.prob_help), style = MaterialTheme.typography.bodySmall)
        if (log.isNotEmpty()) {
            Row(Modifier.toggleable(attach, onValueChange = { attach = it }), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(attach, onCheckedChange = null)
                Text(stringResource(R.string.prob_log), Modifier.padding(start = 8.dp))
            }
            if (attach) Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
                Text(log.takeLast(SHOWN), style = MaterialTheme.typography.bodySmall)
            }
        }
        Button(
            onClick = {
                sending = true
                scope.launch {
                    val sent = app.stats.problem(game, text, if (attach) log else "")
                    sending = false
                    Toast.makeText(context, if (sent) R.string.prob_sent else R.string.shs_share_failed, Toast.LENGTH_LONG).show()
                    if (sent) onDismiss()
                }
            },
            enabled = text.isNotBlank() && !sending, modifier = Modifier.fillMaxWidth().focusRing(),
        ) { Text(stringResource(R.string.prob_send)) }
    }
}

/** As much of the log as the dialog lays out. */
private const val SHOWN = 6000
