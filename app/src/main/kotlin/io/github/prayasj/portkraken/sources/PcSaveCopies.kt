package io.github.prayasj.portkraken.sources

import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.PcSaveList
import io.github.prayasj.portkraken.core.library.PcSaves
import io.github.prayasj.portkraken.core.library.SaveBackupRules
import io.github.prayasj.portkraken.core.sources.FileSource
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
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
import kotlinx.coroutines.withContext

/**
 * Copies of what a PC game keeps of its player, whatever store it is from: made by itself each time the game was played
 * and before it is deleted, and put back when the player says so. The newest goes to the folder for save copies too, when
 * the player chose one: that outlives the app.
 */
class PcSaveCopies(private val app: PortKrakenApplication) {
    data class Copy(val file: File, val info: PcSaves.Info, val bytes: Long)
    enum class Work { SAVING, RESTORING }
    enum class Note { SAVED, SAME, NOTHING, RESTORED, WRITTEN, RUNNING, TOO_BIG, BAD_COPY, OTHER_GAME, FAILED }
    data class Status(val copies: List<Copy> = emptyList(), val work: Work? = null, val note: Note? = null)

    private class Stop(val why: Note) : Exception()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val root = File(app.filesDir, "pc-saves")
    private val _status = MutableStateFlow<Map<String, Status>>(emptyMap())
    val status: StateFlow<Map<String, Status>> = _status.asStateFlow()

    private val list: PcSaveList by lazy {
        try { app.assets.open("pc-saves.tsv").bufferedReader().useLines(PcSaveList::parse) } catch (_: IOException) { PcSaveList.parse(emptySequence()) }
    }

    /** What its copies are kept under: an own game that is added again has another number, but its name. */
    private fun keyOf(game: PcGame) = keyOf(game, game.title)
    private fun keyOf(game: PcGame, title: String) = if (game.source == FileSource.OWN) OWN + title.lowercase().filter { it.isLetterOrDigit() } else game.key

    /** An own [game] gets another name. */
    fun renamed(game: PcGame, title: String) {
        val to = dir(keyOf(game, title))
        if (!to.exists()) dir(keyOf(game)).renameTo(to)
    }

    private fun dir(key: String) = File(root, key.map { if (it.isLetterOrDigit() || it in "-_") it else '-' }.joinToString(""))

    private fun copies(key: String): List<Copy> = dir(key).listFiles { f -> f.name.endsWith(".zip") }.orEmpty().sortedByDescending { it.name }
        .mapNotNull { file -> PcSaves.read(file)?.takeIf { it.key == key || key.startsWith(OWN) }?.let { Copy(file, it, file.length()) } }

    fun look(game: PcGame) { scope.launch { mutex.withLock { tell(game) { it } } } }

    private fun tell(game: PcGame, change: (Status) -> Status) {
        val copies = copies(keyOf(game))
        _status.update { it + (game.key to change((it[game.key] ?: Status()).copy(copies = copies))) }
    }

    fun seen(game: PcGame) = _status.update { all -> all[game.key]?.let { all + (game.key to it.copy(note = null)) } ?: all }

    /** Makes a copy now. [quiet]: nobody asked, so nothing is said of it. */
    fun save(game: PcGame, quiet: Boolean = false) = run(game, Work.SAVING, quiet) { saves ->
        if (keep(game, saves, copies(keyOf(game)).firstOrNull()?.info?.digest)) Note.SAVED else if (copies(keyOf(game)).isEmpty()) Note.NOTHING else Note.SAME
    }

    fun restore(game: PcGame, copy: Copy) = run(game, Work.RESTORING) { saves ->
        // What is here now can be had back as well.
        keep(game, saves, copy.info.digest)
        saves.restore(copy.file)
        Note.RESTORED
    }

    /** Puts a copy from elsewhere among the game's own ones, and then in its place. */
    fun bring(game: PcGame, from: Uri) = run(game, Work.RESTORING) { saves ->
        val temp = File(root, "coming.zip")
        try {
            root.mkdirs()
            (app.contentResolver.openInputStream(from) ?: throw IOException("can't be read")).use { input -> temp.outputStream().use { input.copyTo(it) } }
            take(game, saves, temp)
        } finally {
            temp.delete()
        }
        Note.RESTORED
    }

    /** The same with one that came over the Wi-Fi, which goes. */
    fun bring(game: PcGame, from: File) = run(game, Work.RESTORING) { saves ->
        try { take(game, saves, from) } finally { from.delete() }
        Note.RESTORED
    }

    private fun take(game: PcGame, saves: PcSaves, from: File) {
        val info = PcSaves.read(from) ?: throw Stop(Note.BAD_COPY)
        // The same game of another store has another number, but its name.
        if (info.key != keyOf(game) && !info.title.equals(game.title, ignoreCase = true)) throw Stop(Note.OTHER_GAME)
        keep(game, saves, info.digest)
        saves.restore(from)
    }

    /** Writes a copy where the player says. */
    fun write(game: PcGame, copy: Copy, to: Uri) = run(game, null) { _ ->
        (app.contentResolver.openOutputStream(to, "wt") ?: throw IOException("can't be written")).use { out -> copy.file.inputStream().use { it.copyTo(out) } }
        Note.WRITTEN
    }

    /** The saves as they are now, in a file to give to another device; null when there are none or the game runs. */
    suspend fun toGive(game: PcGame): File? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val saves = open(game) ?: return@withLock null
            try {
                keep(game, saves, copies(keyOf(game)).firstOrNull()?.info?.digest)
                copies(keyOf(game)).firstOrNull()?.file
            } catch (e: IOException) {
                null
            }
        }
    }

    /** Before a game's files go: with the places as they were known. */
    suspend fun last(game: PcGame) = withContext(Dispatchers.IO) {
        try {
            mutex.withLock { open(game)?.let { keep(game, it, copies(keyOf(game)).firstOrNull()?.info?.digest) } }
        } catch (e: IOException) {
            Log.w("PcSaveCopies", "no last copy: ${e.javaClass.simpleName}")
        }
    }

    private suspend fun open(game: PcGame): PcSaves? {
        val (dir, user) = app.windowsGames.savePlaces(game) ?: return null
        val prefix = user.parentFile?.parentFile?.parentFile ?: return null
        val steam = app.gameInfos.infos.value[game.key]?.steam ?: 0
        return PcSaves(prefix, dir, list.of(listOfNotNull(game.key, if (steam != 0) "steam:$steam" else null), game.title))
    }

    /** True when there was something new to keep. */
    private fun keep(game: PcGame, saves: PcSaves, last: String?): Boolean {
        val dir = dir(keyOf(game)).apply { mkdirs() }
        val part = File(dir, "new")
        val now = System.currentTimeMillis()
        val info = try { saves.write(part::outputStream, keyOf(game), game.title, now, last) } catch (e: IOException) { part.delete(); throw e } ?: return false
        val file = File(dir, "%015d.zip".format(now))
        if (!part.renameTo(file)) { part.delete(); throw IOException("no copy") }
        copies(keyOf(game)).drop(COPIES).forEach { it.file.delete() }
        Log.i("PcSaveCopies", "${info.files} files kept")
        mirror(game, file)
        return true
    }

    /** The folder for the ports' saves takes these as well. */
    private fun mirror(game: PcGame, copy: File) {
        val tree = app.saveBackups.folder.value?.let(Uri::parse) ?: return
        try {
            val id = DocumentsContract.getTreeDocumentId(tree)
            val name = "pc-" + dir(keyOf(game)).name
            val to = DocumentsContract.createDocument(app.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, id), "application/zip", SaveBackupRules.name(name, LocalDateTime.now())) ?: return
            (app.contentResolver.openOutputStream(to, "wt") ?: return).use { out -> copy.inputStream().use { it.copyTo(out) } }
            val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val there = app.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, id), columns, null, null, null)?.use { c ->
                buildMap { while (c.moveToNext()) put(c.getString(1), c.getString(0)) }
            }.orEmpty()
            SaveBackupRules.expired(there.keys, name).forEach { old -> DocumentsContract.deleteDocument(app.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, there.getValue(old.name))) }
        } catch (e: Exception) {
            // The folder is gone or no longer ours; the copy in the app is there.
            Log.w("PcSaveCopies", "not in the folder: ${e.javaClass.simpleName}")
        }
    }

    private fun run(game: PcGame, work: Work?, quiet: Boolean = false, block: suspend (PcSaves) -> Note) {
        if (_status.value[game.key]?.work != null) return
        if (!quiet) _status.update { it + (game.key to (it[game.key] ?: Status()).copy(work = work, note = null)) }
        scope.launch {
            mutex.withLock {
                val note = try {
                    block(open(game) ?: throw Stop(Note.RUNNING))
                } catch (e: Stop) {
                    e.why
                } catch (e: PcSaves.TooBig) {
                    Note.TOO_BIG
                } catch (e: PcSaves.Damaged) {
                    Note.BAD_COPY
                } catch (e: IOException) {
                    Log.w("PcSaveCopies", "$work didn't work: ${e.javaClass.simpleName}")
                    Note.FAILED
                } catch (e: SecurityException) {
                    Note.FAILED
                }
                tell(game) { if (quiet) it else it.copy(work = null, note = note) }
            }
        }
    }

    private companion object { const val COPIES = 8; val OWN = "${FileSource.OWN.id}:" }
}
