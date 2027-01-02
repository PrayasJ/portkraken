package io.github.prayasj.portkraken.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.amphora.sdk.session.ChildKill
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.library.ChildLimit

/** Once after a session in which Android ended a process: says so, and how to lift the limit. */
@Composable
fun ChildLimitNotice() {
    val context = LocalContext.current
    val games = remember(context) { (context.applicationContext as PortKrakenApplication).windowsGames }
    val last by games.lastEnded.collectAsStateWithLifecycle(null)
    var closed by rememberSaveable { mutableStateOf<String?>(null) }
    val ended = last ?: return
    val what = ended.childKill ?: return
    if (ended.id == closed || lifted(context)) return
    val cpu = what == ChildKill.CpuUse
    val way = ChildLimit.way(Build.VERSION.SDK_INT, cpu)
    AlertDialog(
        onDismissRequest = { closed = ended.id },
        title = { Text(stringResource(R.string.child_limit_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(if (cpu) R.string.child_limit_cpu else R.string.child_limit_process, ended.title))
                if (way == null) {
                    Text(stringResource(R.string.child_limit_no_way))
                } else {
                    Text(stringResource(R.string.child_limit_how))
                    way.steps.forEachIndexed { index, step -> Text("${index + 1}. $step") }
                    way.command?.let { command ->
                        SelectionContainer { Text(command, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
                        TextButton(
                            onClick = { context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText("adb", command)) },
                            modifier = Modifier.focusRing(),
                        ) { Text(stringResource(R.string.child_limit_copy)) }
                    }
                    way.after.forEach { SelectionContainer { Text(it, style = MaterialTheme.typography.bodySmall) } }
                    Text(stringResource(R.string.child_limit_still), style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = { TextButton(onClick = { closed = ended.id }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.child_limit_close)) } },
        dismissButton = if (way == null || way.command != null) null else {
            {
                // Only opens the screen: the switch is the player's to turn.
                TextButton(onClick = { openDeveloperOptions(context) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.child_limit_developer)) }
            }
        },
    )
}

private fun lifted(context: Context): Boolean = try {
    ChildLimit.lifted(Build.VERSION.SDK_INT, Settings.Global.getString(context.contentResolver, ChildLimit.SETTING))
} catch (_: SecurityException) {
    false
}

private fun openDeveloperOptions(context: Context) {
    // Before they are shown, the screen doesn't open: then Settings itself, for the first step.
    runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) }
        .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS)) } }
}
