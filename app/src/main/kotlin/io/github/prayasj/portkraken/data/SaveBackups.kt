package io.github.prayasj.portkraken.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.prayasj.portkraken.core.library.SaveBackupRules
import io.github.prayasj.portkraken.core.library.SaveCopy
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.sources.SafWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Copies of the ports' saves, from the folder each port keeps them in to one the player chose,
 * both picked with Android's own picker. Nothing leaves the device: a folder that some other
 * app keeps in step with a cloud makes them travel.
 */
class SaveBackups(private val context: Context, private val downloads: () -> Collection<GameDownloads.Item>) {
    sealed interface State {
        data object BackingUp : State
        data object Restoring : State
        data class Saved(val files: Int) : State
        data class Restored(val files: Int) : State
        data class Failed(val problem: Problem) : State
    }

    enum class Problem { NO_SAVES, TOO_BIG, BAD_COPY, FOLDER }

    private class Trouble(val problem: Problem) : Exception()

    private val prefs = context.getSharedPreferences("save_backups", Context.MODE_PRIVATE)
    private val resolver get() = context.contentResolver
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    private val _folder = MutableStateFlow(prefs.getString(FOLDER, null))
    /** Where the copies go. */
    val folder: StateFlow<String?> = _folder.asStateFlow()

    private val _saves = MutableStateFlow(prefs.all.filterKeys { it.startsWith(PORT) }.mapNotNull { (k, v) -> (v as? String)?.let { k.removePrefix(PORT) to it } }.toMap())
    /** The folder with each port's saves. */
    val saves: StateFlow<Map<String, String>> = _saves.asStateFlow()

    private val _states = MutableStateFlow<Map<String, State>>(emptyMap())
    val states: StateFlow<Map<String, State>> = _states.asStateFlow()

    fun setFolder(tree: Uri) {
        prefs.edit { putString(FOLDER, tree.toString()) }
        _folder.value = tree.toString()
    }

    fun setSaves(portId: String, tree: Uri) {
        prefs.edit { putString(PORT + portId, tree.toString()) }
        _saves.update { it + (portId to tree.toString()) }
        _states.update { it - portId }
    }

    /** The copies there are of [portId]'s saves, newest first. */
    fun copies(portId: String): List<SaveCopy> = runCatching {
        val tree = _folder.value?.toUri() ?: return emptyList()
        SaveBackupRules.copies(list(tree, DocumentsContract.getTreeDocumentId(tree)).map { it.name }, portId)
    }.getOrDefault(emptyList())

    /** Before an update: a copy, for ports whose folders are chosen. */
    fun beforeUpdate(portId: String) {
        if (_folder.value != null && portId in _saves.value) backUp(portId)
    }

    fun backUp(portId: String) = work(portId, State.BackingUp) { from, to -> State.Saved(copy(portId, from, to)) }

    /** Puts [copy] back, after keeping what is there now as one more copy. */
    fun restore(copy: SaveCopy) = work(copy.portId, State.Restoring) { saves, folder ->
        val name = list(folder, DocumentsContract.getTreeDocumentId(folder)).firstOrNull { it.name == copy.name } ?: throw Trouble(Problem.BAD_COPY)
        val source = DocumentsContract.buildDocumentUriUsingTree(folder, name.id)
        // Read whole first: a damaged copy must not leave the saves half replaced.
        if (check(source) == 0) throw Trouble(Problem.BAD_COPY)
        // The oldest copies are left alone here, or the one being restored could be among them.
        try { copy(copy.portId, saves, folder, prune = false) } catch (e: Trouble) { if (e.problem != Problem.NO_SAVES) throw e }
        val writer = SafWriter(context, saves)
        var files = 0
        ZipInputStream((resolver.openInputStream(source) ?: throw Trouble(Problem.BAD_COPY)).buffered()).use { zip ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val entry = zip.nextEntry ?: break
                val path = SaveBackupRules.safePath(entry.name) ?: continue
                writer.open(path).use { out ->
                    var at = 0L
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        out.write(at, buffer, 0, n)
                        at += n
                    }
                    out.truncate(at)
                }
                files++
            }
        }
        State.Restored(files)
    }

    private fun work(portId: String, busy: State, block: (saves: Uri, folder: Uri) -> State) {
        val saves = _saves.value[portId]?.toUri() ?: return
        val folder = _folder.value?.toUri() ?: return
        val now = _states.value[portId]
        if (now == State.BackingUp || now == State.Restoring) return
        _states.update { it + (portId to busy) }
        scope.launch {
            val end = lock.withLock {
                try {
                    block(saves, folder)
                } catch (e: Trouble) {
                    State.Failed(e.problem)
                } catch (e: Exception) {
                    // The folder was deleted, its permission taken back, or the storage is full.
                    State.Failed(Problem.FOLDER)
                }
            }
            _states.update { it + (portId to end) }
        }
    }

    private class Doc(val id: String, val name: String, val dir: Boolean, val size: Long)

    private fun list(tree: Uri, parent: String): List<Doc> {
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
        val cursor = resolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent), columns, null, null, null) ?: throw IOException("cannot list")
        return cursor.use { c ->
            buildList { while (c.moveToNext()) add(Doc(c.getString(0), c.getString(1).orEmpty(), c.getString(2) == Document.MIME_TYPE_DIR, if (c.isNull(3)) 0 else c.getLong(3))) }
        }
    }

    private fun copy(portId: String, saves: Uri, folder: Uri, prune: Boolean = true): Int {
        // A port's own folder may also hold the game downloaded into it: that is not a save.
        val game = downloads().filter { it.key.substringBefore('/') == portId }.flatMap { item ->
            val target = item.target as? GameDownloads.Target.Tree
            if (target?.uri == saves.toString()) item.plan.files.map { listOf(target.base, it.path).filter(String::isNotEmpty).joinToString("/").lowercase() } else emptyList()
        }.toSet()
        val files = mutableListOf<Pair<String, Doc>>()
        fun walk(id: String, path: String) {
            list(saves, id).forEach { doc ->
                val full = path + doc.name
                if (doc.dir) walk(doc.id, "$full/")
                else if (full.lowercase() !in game && SaveBackupRules.safePath(full) != null) files += full to doc
            }
            if (files.sumOf { it.second.size } > SaveBackupRules.MAX_BYTES) throw Trouble(Problem.TOO_BIG)
        }
        walk(DocumentsContract.getTreeDocumentId(saves), "")
        if (files.isEmpty()) throw Trouble(Problem.NO_SAVES)

        val root = DocumentsContract.buildDocumentUriUsingTree(folder, DocumentsContract.getTreeDocumentId(folder))
        val name = SaveBackupRules.name(portId, LocalDateTime.now())
        // It gets its real name only when it is whole.
        var made = DocumentsContract.createDocument(resolver, root, "application/octet-stream", "$name.part") ?: throw Trouble(Problem.FOLDER)
        try {
            ZipOutputStream((resolver.openOutputStream(made, "w") ?: throw Trouble(Problem.FOLDER)).buffered()).use { zip ->
                files.forEach { (path, doc) ->
                    zip.putNextEntry(ZipEntry(path))
                    (resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(saves, doc.id)) ?: throw Trouble(Problem.FOLDER)).use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            if (check(made) != files.size) throw Trouble(Problem.FOLDER)
            made = DocumentsContract.renameDocument(resolver, made, name) ?: made
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, made) }
            throw e
        }
        if (prune) {
            val all = list(folder, DocumentsContract.getTreeDocumentId(folder))
            val old = SaveBackupRules.expired(all.map { it.name }, portId).map { it.name }.toSet()
            all.filter { it.name in old }.forEach { doc -> runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(folder, doc.id)) } }
        }
        return files.size
    }

    /** Reads a copy to its end, which also checks each file's CRC; how many files it has. */
    private fun check(zip: Uri): Int = runCatching {
        ZipInputStream((resolver.openInputStream(zip) ?: return 0).buffered()).use { z ->
            val buffer = ByteArray(64 * 1024)
            var n = 0
            while (true) {
                val entry = z.nextEntry ?: break
                while (z.read(buffer) >= 0) Unit
                if (SaveBackupRules.safePath(entry.name) != null) n++
            }
            n
        }
    }.getOrDefault(0)

    private companion object {
        const val FOLDER = "folder"
        const val PORT = "port_"
    }
}
