package io.github.prayasj.portkraken.ui

import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.activity.result.PickVisualMediaRequest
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
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) { app.ownGames.addFolder(tree); onDismiss() }
    }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { picked ->
        if (picked.isNotEmpty()) { app.ownGames.addFiles(picked); onDismiss() }
    }
    val text = stringResource(R.string.own_add_text)
    val folderName = stringResource(R.string.own_add_folder)
    val folderHelp = stringResource(R.string.own_add_folder_help)
    val fileName = stringResource(R.string.own_add_file)
    val fileHelp = stringResource(R.string.own_add_file_help)
    BannerScreen(stringResource(R.string.own_add), MingIcons.Add, onDismiss) {
        PageNote(text)
        PageList(
            listOf(
                { PageRow(HugeIcons.FolderOpen, folderName, folderHelp, onClick = { runCatching { folder.launch(OwnLibrary.START) } }) },
                { PageRow(MingIcons.Package, fileName, fileHelp, onClick = { runCatching { files.launch(OwnLibrary.TYPES) } }) },
            ),
        )
    }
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
                    OwnLibrary.Problem.HIDDEN -> R.string.own_problem_hidden
                    OwnLibrary.Problem.SPACE -> R.string.own_problem_space
                    OwnLibrary.Problem.ARCHIVE -> R.string.own_problem_archive
                    OwnLibrary.Problem.FAILED -> R.string.own_problem_failed
                }), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = p.text,
            )
            TextButton(onClick = own::seen, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_close)) }
        }
    }
}

/** The name, pictures and description of a game of the player's own, theirs to set where the stores know nothing. */
@Composable
internal fun EditOwnGameScreen(game: PcGame, onDismiss: () -> Unit) {
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    val library = app.ownGames
    val games by library.games.collectAsStateWithLifecycle()
    val own = games.firstOrNull { it.id == game.id } ?: return
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var name by rememberSaveable { mutableStateOf(own.title) }
    var about by rememberSaveable { mutableStateOf(own.about) }
    var bad by remember { mutableStateOf(false) }
    // Which of the two the picker was opened for; kept, as the app may be gone while it is up.
    var wide by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked ->
        if (picked != null) scope.launch { bad = !library.setPicture(game, picked, wide) }
    }
    fun pick(header: Boolean) {
        wide = header
        bad = false
        runCatching { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
    fun save() {
        if (name.isNotBlank() && name.trim() != own.title) library.rename(game, name)
        library.describe(game, about)
        onDismiss()
    }
    val shown = game.copy(covers = listOfNotNull(library.picture(own.cover)), banner = library.picture(own.banner).orEmpty())
    ArtScreen(own.title, stringResource(R.string.own_edit), { at -> FallbackImage(heroArt(shown, infos[game.key]), at) }, onDismiss) {
        PageForm {
            PageField(name, { name = it }, stringResource(R.string.own_edit_name))
            PageNote(stringResource(R.string.own_rename_help))
            PageField(about, { about = it }, stringResource(R.string.own_edit_about), minLines = 4)
        }
        PageList(
            listOfNotNull(
                { PageRow(MingIcons.Package, stringResource(R.string.own_edit_cover), stringResource(R.string.own_edit_cover_help), onClick = { pick(false) }) },
                if (own.cover.isEmpty()) null else ({ PageRow(MingIcons.Trash, stringResource(R.string.own_edit_cover_remove), onClick = { library.clearPicture(game, false) }) }),
                { PageRow(MingIcons.Package, stringResource(R.string.own_edit_banner), stringResource(R.string.own_edit_banner_help), onClick = { pick(true) }) },
                if (own.banner.isEmpty()) null else ({ PageRow(MingIcons.Trash, stringResource(R.string.own_edit_banner_remove), onClick = { library.clearPicture(game, true) }) }),
            ),
        )
        if (bad) PageWarn(stringResource(R.string.own_edit_bad_picture))
        PageButtons { PageButton(stringResource(R.string.own_save), { save() }, Modifier.weight(1f), primary = true, enabled = name.isNotBlank()) }
    }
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
