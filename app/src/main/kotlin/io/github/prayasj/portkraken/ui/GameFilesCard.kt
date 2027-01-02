package io.github.prayasj.portkraken.ui

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import android.text.format.Formatter
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.library.GameFiles
import io.github.prayasj.portkraken.core.library.ModArchive
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SHOWN_FILES = 200
private const val SPARE = 200L shl 20
private const val DEEPEST = 32

/** What waits for the player to say it may replace files of the game. */
private class Replacing(val count: Int, val go: () -> Unit, val drop: () -> Unit)

/**
 * The folder of an installed PC game: look through it, add, unpack, rename, delete and edit. A game with an anti-cheat is
 * only looked through, as changed files would set that off.
 */
@Composable
internal fun GameFilesCard(game: PcGame) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val dir = app.windowsGames.games.value[game.key]?.dir ?: return
    val files = remember(dir) { GameFiles(dir) }
    val locked = remember(game.key) { app.windowsGames.guarded(game) }
    val scope = rememberCoroutineScope()
    var path by rememberSaveable(game.key) { mutableStateOf("") }
    var changes by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<Int?>(null) }
    var picked by remember { mutableStateOf<GameFiles.Entry?>(null) }
    var naming by remember { mutableStateOf<GameFiles.Entry?>(null) }
    var making by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<GameFiles.Entry?>(null) }
    var editing by remember { mutableStateOf<Pair<GameFiles.Entry, GameFiles.Text>?>(null) }
    var replacing by remember { mutableStateOf<Replacing?>(null) }
    var filter by rememberSaveable(game.key, path) { mutableStateOf("") }
    val all by produceState<List<GameFiles.Entry>?>(null, path, changes) { value = withContext(Dispatchers.IO) { files.list(path) } }

    // One change at a time, off the screen's thread, and none while a game runs.
    fun change(block: suspend () -> Unit) {
        if (busy) return
        if (app.windowsGames.running()) { problem = R.string.pmd_error_running; return }
        busy = true
        problem = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (_: ModArchive.Unfit) {
                problem = R.string.pmd_error_archive
            } catch (_: ModArchive.Full) {
                problem = R.string.mods_err_space
            } catch (e: IOException) {
                Log.w("GameFiles", "not changed", e)
                problem = R.string.files_error
            } catch (e: SecurityException) {
                Log.w("GameFiles", "not changed", e)
                problem = R.string.files_error
            } finally {
                busy = false
                changes++
            }
        }
    }

    // New files wait apart until it is known what of the game's they replace.
    fun bring(fill: (File, () -> Boolean) -> Unit) {
        val into = path
        change {
            val temp = File(app.cacheDir, "game-files-${System.nanoTime()}")
            var waiting = false
            try {
                temp.mkdirs()
                fill(temp) { dir.usableSpace > SPARE && temp.usableSpace > SPARE }
                val over = files.clashes(temp, into).size
                if (over == 0) files.merge(temp, into) else {
                    waiting = true
                    replacing = Replacing(over, { change { try { files.merge(temp, into) } finally { temp.deleteRecursively() } } }, { temp.deleteRecursively() })
                }
            } finally {
                if (!waiting) temp.deleteRecursively()
            }
        }
    }

    fun nameOf(uri: Uri): String = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"

    val add = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) bring { temp, room ->
            uris.forEach { uri ->
                val name = nameOf(uri).replace('/', '_').replace('\\', '_').replace(':', '_')
                val input = app.contentResolver.openInputStream(uri) ?: throw IOException("can't be read")
                input.use { ModArchive.copy(it, File(temp, name), room) }
            }
        }
    }
    val addFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) bring { temp, room -> copyFolder(app, tree, temp, room) }
    }
    var saving by rememberSaveable { mutableStateOf<String?>(null) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val from = saving?.let(files::file)
        if (uri != null && from != null) change {
            val out = app.contentResolver.openOutputStream(uri) ?: throw IOException("can't be written")
            out.use { to -> from.inputStream().use { it.copyTo(to) } }
        }
    }

    picked?.let { entry ->
        // Text is told by what is in the file, not by its name.
        val text by produceState(false, entry.path) {
            value = !entry.folder && !locked && entry.size <= GameFiles.TEXT_LIMIT &&
                withContext(Dispatchers.IO) { runCatching { files.file(entry.path)?.let { GameFiles.isText(it.readBytes()) } == true }.getOrDefault(false) }
        }
        AlertDialog(
            onDismissRequest = { picked = null },
            title = { Text(entry.name) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    @Composable fun act(label: Int, run: () -> Unit) = TextButton(onClick = { picked = null; run() }, modifier = Modifier.fillMaxWidth().focusRing()) { Text(stringResource(label)) }
                    if (text) act(R.string.files_edit) {
                        change { files.file(entry.path)?.let { editing = entry to GameFiles.read(it.readBytes()) } }
                    }
                    if (!entry.folder && !locked && entry.name.substringAfterLast('.', "").lowercase() in setOf("zip", "7z")) act(R.string.files_unpack) {
                        bring { temp, room -> ModArchive.unpack(files.file(entry.path) ?: throw IOException("gone"), temp, room) }
                    }
                    if (!entry.folder) act(R.string.files_save) { saving = entry.path; runCatching { save.launch(entry.name) } }
                    if (!locked) act(R.string.files_rename) { naming = entry }
                    if (!locked) act(R.string.mods_delete) { deleting = entry }
                }
            },
            confirmButton = { TextButton(onClick = { picked = null }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
        )
    }
    naming?.let { entry -> NameDialog(R.string.files_rename, entry.name, { naming = null }) { name -> naming = null; change { if (!files.rename(entry.path, name)) throw IOException("name") } } }
    if (making) NameDialog(R.string.files_new_folder, "", { making = false }) { name -> making = false; val into = path; change { if (!files.newFolder(into, name)) throw IOException("name") } }
    deleting?.let { entry ->
        ConfirmDialog(stringResource(R.string.mods_delete_title, entry.name), stringResource(if (entry.folder) R.string.files_delete_folder else R.string.files_delete_file), stringResource(R.string.mods_delete),
            onConfirm = { deleting = null; change { if (!files.delete(entry.path)) throw IOException("not deleted") } }, onDismiss = { deleting = null })
    }
    replacing?.let { waiting ->
        ConfirmDialog(stringResource(R.string.files_replace_title), stringResource(R.string.files_replace_text, waiting.count), stringResource(R.string.files_replace),
            onConfirm = { replacing = null; waiting.go() }, onDismiss = { replacing = null; waiting.drop() })
    }
    editing?.let { (entry, text) ->
        var words by remember(entry.path) { mutableStateOf(text.words) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(entry.name) },
            text = { OutlinedTextField(words, { words = it }, Modifier.fillMaxWidth().heightIn(max = 420.dp), textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, color = LocalPalette.current.text)) },
            confirmButton = { Button(onClick = { editing = null; change { files.file(entry.path)?.writeBytes(text.bytes(words)) } }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.files_keep)) } },
            dismissButton = { TextButton(onClick = { editing = null }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
        )
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageNote(stringResource(if (locked) R.string.files_locked else R.string.files_help))
        problem?.let { PageWarn(stringResource(it)) }
        if (busy) ShortWait(stringResource(R.string.mods_working))
        if (!locked) PageButtons {
            PageButton(stringResource(R.string.files_add), { runCatching { add.launch(arrayOf("*/*")) } }, Modifier.weight(1f), primary = true, enabled = !busy)
            PageButton(stringResource(R.string.files_add_folder), { runCatching { addFolder.launch(null) } }, Modifier.weight(1f), enabled = !busy)
            PageButton(stringResource(R.string.files_new_folder), { making = true }, Modifier.weight(1f), enabled = !busy)
        }
        val here = all ?: return@Column
        if (here.size > SHOWN_FILES) OutlinedTextField(filter, { filter = it }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.files_filter)) })
        val found = here.filter { it.name.contains(filter, ignoreCase = true) }
        PageList(buildList<@Composable () -> Unit> {
            if (path.isNotEmpty()) add { PageRow(MingIcons.Up, stringResource(R.string.files_up), path, onClick = { path = path.substringBeforeLast('/', "") }) }
            found.take(SHOWN_FILES).forEach { entry ->
                add {
                    if (entry.folder) PageRow(MingIcons.FolderOpen, entry.name, onClick = { path = entry.path }, end = {
                        IconButton(onClick = { picked = entry }, modifier = Modifier.focusRing()) {
                            Icon(MingIcons.Pencil, contentDescription = stringResource(R.string.files_actions, entry.name), tint = LocalPalette.current.muted)
                        }
                    }) else PageRow(MingIcons.Box, entry.name, Formatter.formatShortFileSize(context, entry.size), onClick = { picked = entry }, end = {})
                }
            }
        })
        if (found.size > SHOWN_FILES) PageNote(stringResource(R.string.files_more, found.size - SHOWN_FILES))
        if (here.isEmpty()) PageNote(stringResource(R.string.files_empty))
    }
}

/** Copies the folder the player chose, itself and all under it, into [into]. */
private fun copyFolder(context: Context, tree: Uri, into: File, room: () -> Boolean) {
    val resolver = context.contentResolver
    fun plain(name: String) = name.replace('/', '_').replace('\\', '_').replace(':', '_').takeUnless { it.isBlank() || it == "." || it == ".." } ?: "_"
    fun walk(id: String, to: File, depth: Int) {
        if (depth > DEEPEST) throw IOException("too deep")
        to.mkdirs()
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        val children = resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null) ?: throw IOException("can't be read")
        children.use { c ->
            while (c.moveToNext()) {
                val child = File(to, plain(c.getString(1).orEmpty()))
                if (c.getString(2) == Document.MIME_TYPE_DIR) walk(c.getString(0), child, depth + 1) else {
                    val input = resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))) ?: throw IOException("can't be read")
                    input.use { ModArchive.copy(it, child, room) }
                }
            }
        }
    }
    val root = DocumentsContract.getTreeDocumentId(tree)
    val name = resolver.query(DocumentsContract.buildDocumentUriUsingTree(tree, root), arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
    walk(root, File(into, plain(name.orEmpty())), 0)
}

@Composable
private fun NameDialog(title: Int, old: String, onDismiss: () -> Unit, onName: (String) -> Unit) {
    var name by remember { mutableStateOf(old) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(title)) },
        text = { OutlinedTextField(name, { name = it.take(200) }, Modifier.fillMaxWidth(), singleLine = true) },
        confirmButton = { Button(onClick = { onName(name.trim()) }, enabled = name.isNotBlank() && name.trim() != old, modifier = Modifier.focusRing()) { Text(stringResource(R.string.files_keep)) } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}
