package io.github.prayasj.portkraken.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.sources.Nearby
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.File

/** The number that both devices show, easy to compare. */
@Composable
private fun Code(code: String) = Text("${code.take(3)} ${code.drop(3)}", style = MaterialTheme.typography.displayMedium, color = LocalPalette.current.accent)

/** Offers an installed game to another device of the player's. Closed, it goes on; the notification stops it too. */
@Composable
internal fun NearGiveDialog(game: PcGame, saves: Boolean = false, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val giving by app.nearby.giving.collectAsStateWithLifecycle()
    var failed by remember { mutableStateOf(false) }
    val key = if (saves) Nearby.SAVES + game.key else game.key
    LaunchedEffect(key) {
        if (app.nearby.giving.value?.key != key) failed = !withContext(Dispatchers.IO) { if (saves) app.pcSaves.toGive(game)?.let { app.nearby.giveSaves(game, it) } == true else app.nearby.give(game) }
    }
    val now = giving
    val question = now?.question
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.near_giving, game.title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    failed -> Text(stringResource(if (saves) R.string.psv_cant_send else R.string.near_cant))
                    question != null -> {
                        Text(stringResource(R.string.near_question, question.name))
                        Code(question.code)
                    }
                    now?.to != null -> Text(stringResource(R.string.near_sent, now.to, Formatter.formatShortFileSize(context, now.bytes)))
                    now != null -> {
                        Text(stringResource(if (saves) R.string.psv_send_help else R.string.near_give_help, game.title))
                        now.address?.let { Text(stringResource(R.string.near_address, it), style = MaterialTheme.typography.bodySmall, color = p.muted) }
                        ShortWait(stringResource(R.string.near_nobody))
                    }
                    // It was stopped elsewhere, or nobody came.
                    else -> Text(stringResource(R.string.near_over))
                }
            }
        },
        confirmButton = {
            if (question != null) Button(onClick = { app.nearby.answer(true) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.near_yes)) }
            else TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_close)) }
        },
        dismissButton = {
            if (question != null) TextButton(onClick = { app.nearby.answer(false) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.near_no)) }
            else if (now != null) TextButton(onClick = { app.nearby.stop(); onDismiss() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.near_stop)) }
        },
    )
}

/** Looks for the device that offers [game], and asks it. */
@Composable
internal fun NearTakeDialog(game: PcGame, saves: File? = null, onYes: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val scope = rememberCoroutineScope()
    val found by remember { app.nearby.find() }.collectAsStateWithLifecycle(emptyList())
    var asking by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf<String?>(null) }
    var open by remember { mutableStateOf<Closeable?>(null) }
    var note by remember { mutableStateOf<Nearby.Result?>(null) }
    var typed by remember { mutableStateOf("") }
    // Left while the other still thinks: it hears no more of us.
    DisposableEffect(Unit) { onDispose { open?.let { Thread { it.close() }.start() } } }
    fun ask(host: String, port: Int) {
        asking = true
        note = null
        scope.launch {
            val result = withContext(Dispatchers.IO) { 
                val show = { shown: String, stop: Closeable -> code = shown; open = stop }
                if (saves != null) app.nearby.askSaves(game, host, port, saves, show) else app.nearby.ask(game, host, port, show)
            }
            asking = false
            code = null
            open = null
            if (result == Nearby.Result.Yes) onYes() else note = result
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (saves != null) R.string.psv_take else R.string.near_get)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val shown = code
                if (shown != null) {
                    Text(stringResource(R.string.near_compare))
                    Code(shown)
                    return@Column
                }
                if (asking) return@Column ShortWait(stringResource(R.string.one_moment))
                note?.let { Text(when (it) {
                    is Nearby.Result.OtherGame -> stringResource(R.string.near_other, it.title)
                    Nearby.Result.No -> stringResource(R.string.near_refused)
                    else -> stringResource(R.string.near_unreachable)
                }, color = p.alert) }
                Text(stringResource(if (saves != null) R.string.psv_take_help else R.string.near_get_help, game.title))
                found.forEach { one -> OutlinedButton(onClick = { ask(one.host, one.port) }, modifier = Modifier.fillMaxWidth().focusRing()) { Text(one.name) } }
                if (found.isEmpty()) ShortWait(stringResource(R.string.near_looking))
                OutlinedTextField(typed, { typed = it.trim().take(60) }, label = { Text(stringResource(R.string.near_type)) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val port = typed.substringAfterLast(':', "").toIntOrNull()?.takeIf { it in 1..65535 }
                if (port != null) Button(onClick = { ask(typed.substringBeforeLast(':'), port) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.near_connect)) }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}
