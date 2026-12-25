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
import androidx.compose.material3.IconButton
import io.github.prayasj.portkraken.core.library.PlayerCollection

/** Which of the player's collections [portId] is in, and a field to make a new one. */
@Composable
internal fun CollectionsDialog(portId: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { (context.applicationContext as PortKrakenApplication).collections }
    val all by store.all.collectAsStateWithLifecycle()
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.collections_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                all.forEach { c ->
                    CheckRow(portId in c.ports, { store.toggle(c.id, portId) }) { Text(c.name) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it.take(40) }, Modifier.weight(1f), singleLine = true, label = { Text(stringResource(R.string.collections_new)) })
                    TextButton(onClick = { if (store.create(name, portId) != null) name = "" }, enabled = name.isNotBlank(), modifier = Modifier.focusRing()) { Text(stringResource(R.string.collections_add)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_close)) } },
    )
}

/** Renames or deletes a collection; the games in it are not touched. */
@Composable
internal fun EditCollectionDialog(collection: PlayerCollection, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { (context.applicationContext as PortKrakenApplication).collections }
    var name by rememberSaveable { mutableStateOf(collection.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.collections_edit)) },
        text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.collections_name)) }) },
        confirmButton = { TextButton(onClick = { if (store.rename(collection.id, name)) onDismiss() }, enabled = name.isNotBlank(), modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_save)) } },
        dismissButton = {
            TextButton(onClick = {
                store.delete(collection.id)
                onDismiss()
            }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.collections_delete), color = MaterialTheme.colorScheme.error) }
        },
    )
}

/** A whole row that ticks its box. */
@Composable
internal fun CheckRow(checked: Boolean, onToggle: () -> Unit, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().focusRing().clickable(enabled = enabled, onClick = onToggle).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(checked, onCheckedChange = null, enabled = enabled)
        content()
    }
}
