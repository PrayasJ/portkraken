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
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.library.ControlLayout
import io.github.prayasj.portkraken.core.library.ControlLayouts

/** What each button does in a game: the player's own notes, else the ones shared with everybody. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ControlsSection(port: Port) {
    val context = LocalContext.current
    val store = remember(context) { (context.applicationContext as PortKrakenApplication).controls }
    val mine by store.mine.collectAsStateWithLifecycle()
    val shared by store.shared.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { store.refresh() }
    val own = mine[port.id]
    val layout = own ?: shared[port.id]
    var editing by rememberSaveable(port.id) { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (layout == null) Text(stringResource(R.string.controls_none), color = MaterialTheme.colorScheme.onSurfaceVariant)
        else {
            ControlLayouts.BUTTONS.forEach { b ->
                layout.actions[b]?.let { action ->
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(buttonName(b), Modifier.width(120.dp), style = MaterialTheme.typography.titleSmall)
                        Text(action, Modifier.weight(1f))
                    }
                }
            }
            if (layout.notes.isNotEmpty()) Text(layout.notes)
            if (own == null && layout.by.isNotEmpty()) Text(stringResource(R.string.controls_by, layout.by), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { editing = true }, modifier = Modifier.focusRing()) { Text(stringResource(if (layout == null) R.string.controls_write else R.string.controls_edit)) }
            if (own != null) TextButton(onClick = {
                val url = Uri.parse("https://github.com/PrayasJ/portkraken/issues/new").buildUpon()
                    .appendQueryParameter("title", "Controls: ${port.name}")
                    .appendQueryParameter("body", "```json\n${ControlLayouts.encode(own)}\n```").build()
                context.startSafely(Intent(Intent.ACTION_VIEW, url))
            }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.controls_share)) }
        }
    }
    if (editing) EditControls(layout ?: ControlLayout(port.id), { store.set(it.copy(port = port.id, by = "")) }) { editing = false }
}

@Composable
private fun EditControls(start: ControlLayout, onSave: (ControlLayout) -> Unit, onDismiss: () -> Unit) {
    val actions = remember { mutableStateMapOf<String, String>().apply { putAll(start.actions) } }
    var notes by remember { mutableStateOf(start.notes) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.section_controls)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ControlLayouts.BUTTONS.forEach { b ->
                    OutlinedTextField(actions[b].orEmpty(), { actions[b] = it.take(ControlLayouts.MAX_TEXT) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(buttonName(b)) })
                }
                OutlinedTextField(notes, { notes = it.take(ControlLayouts.MAX_NOTES) }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.controls_notes)) })
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onSave(start.copy(actions = actions.toMap(), notes = notes))
                onDismiss()
            }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun buttonName(id: String): String = when (id) {
    "dpad" -> stringResource(R.string.controls_dpad)
    "left_stick" -> stringResource(R.string.controls_left_stick)
    "right_stick" -> stringResource(R.string.controls_right_stick)
    "start" -> "Start"
    "select" -> "Select"
    else -> id.uppercase()
}
