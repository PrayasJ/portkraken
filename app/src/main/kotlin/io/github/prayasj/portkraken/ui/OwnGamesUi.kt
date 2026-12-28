package io.github.prayasj.portkraken.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.sources.OwnLibrary
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** Where a game of the player's own comes from: a folder, or files. */
@Composable
internal fun AddOwnGameDialog(onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) { app.ownGames.addFolder(tree); onDismiss() }
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked ->
        if (picked.isNotEmpty()) { app.ownGames.addFiles(picked); onDismiss() }
    }
    @Composable
    fun Way(title: Int, help: Int, onClick: () -> Unit) = Column(
        Modifier.fillMaxWidth().focusRing(CardShape).background(p.raised, CardShape).clickable(role = Role.Button, onClick = onClick).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = p.text)
        Text(stringResource(help), style = MaterialTheme.typography.bodyMedium, color = p.muted)
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.own_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.own_add_text))
                Way(R.string.own_add_folder, R.string.own_add_folder_help) { runCatching { folder.launch(null) } }
                Way(R.string.own_add_file, R.string.own_add_file_help) { runCatching { files.launch(OwnLibrary.TYPES) } }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}

/** The game being copied in, or why it wasn't. */
@Composable
internal fun AddingOwnGame() {
    val p = LocalPalette.current
    val context = LocalContext.current
    val own = (context.applicationContext as PortKrakenApplication).ownGames
    val adding by own.adding.collectAsStateWithLifecycle()
    val problem by own.problem.collectAsStateWithLifecycle()
    val now = adding
    if (now == null && problem == null) return
    Column(Modifier.fillMaxWidth().background(p.surface, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (now != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.own_adding, now.title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, color = p.text)
                TextButton(onClick = own::cancel, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
            }
            if (now.total > 0) LinearProgressIndicator({ (now.bytes.toFloat() / now.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if (now.total > 0) stringResource(R.string.own_adding_of, sizeText(now.bytes), sizeText(now.total)) else sizeText(now.bytes), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        } else Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(when (problem!!) {
                    OwnLibrary.Problem.NOTHING -> R.string.own_problem_nothing
                    OwnLibrary.Problem.SPACE -> R.string.own_problem_space
                    OwnLibrary.Problem.ARCHIVE -> R.string.own_problem_archive
                    OwnLibrary.Problem.FAILED -> R.string.own_problem_failed
                }), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = p.text,
            )
            TextButton(onClick = own::seen, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_close)) }
        }
    }
}

@Composable
internal fun RenameOwnGameDialog(game: PcGame, onDismiss: () -> Unit) {
    val own = (LocalContext.current.applicationContext as PortKrakenApplication).ownGames
    var name by rememberSaveable { mutableStateOf(game.title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.own_rename)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), singleLine = true)
                Text(stringResource(R.string.own_rename_help), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = { own.rename(game, name); onDismiss() }, enabled = name.isNotBlank(), modifier = Modifier.focusRing()) { Text(stringResource(R.string.own_save)) } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}

/** A PC game on a shelf of covers: a press goes on with one that was played ([start]) or opens its page, a long one always opens the page. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun PcShelfCover(shelved: ShelfGame.OfPc, start: Boolean, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val game = shelved.game
    Column(
        modifier.fillMaxWidth().combinedClickable(interaction, indication = null, role = Role.Button, onLongClick = { DeepLinks.openPc(game.key) }) {
            if (start && shelved.installed) DeepLinks.startPc(game.key) else DeepLinks.openPc(game.key)
        },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.consoleRing(focused, p.corner)) { PcCover(game, shelved.info, Modifier.fillMaxWidth()) }
        CoverName(game.title)
    }
}
