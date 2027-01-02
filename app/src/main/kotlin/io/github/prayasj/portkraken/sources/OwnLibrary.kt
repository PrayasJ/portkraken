package io.github.prayasj.portkraken.sources

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.epic.EpicContent
import io.github.prayasj.portkraken.core.library.OwnGame
import io.github.prayasj.portkraken.core.library.OwnGames
import io.github.prayasj.portkraken.core.library.SaveBackupRules
import io.github.prayasj.portkraken.core.sources.FileSource
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Windows games the player brings from their own files: a folder with the game, a .zip, a program, or an installer with
 * the files beside it. They are copied into PortKraken's own storage, where Windows runs them faster; what the player
 * picked stays as it is.
 */
class OwnLibrary(private val app: PortKrakenApplication) {
    enum class Problem { NOTHING, HIDDEN, SPACE, ARCHIVE, FAILED }

    /** What is being copied in. [total] is 0 while it isn't known. */
    data class Adding(val title: String, val bytes: Long, val total: Long)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file = File(app.filesDir, "own-games.json")
    private val _games = MutableStateFlow(try { if (file.isFile) OwnGames.decode(file.readText()) else emptyList() } catch (_: IOException) { emptyList() } catch (_: IllegalArgumentException) { emptyList() })
    val games: StateFlow<List<OwnGame>> = _games.asStateFlow()

    private val _adding = MutableStateFlow<Adding?>(null)
    val adding: StateFlow<Adding?> = _adding.asStateFlow()
    private val _problem = MutableStateFlow<Problem?>(null)
    val problem: StateFlow<Problem?> = _problem.asStateFlow()
    /** The key of the game that was added last, to open its page. */
    private val _added = MutableStateFlow<String?>(null)
    val added: StateFlow<String?> = _added.asStateFlow()
    private var job: Job? = null

    fun seen() { _added.value = null; _problem.value = null }
    fun cancel() { job?.cancel() }

    fun of(game: PcGame): OwnGame? = if (game.source == FileSource.OWN) _games.value.firstOrNull { it.id == game.id } else null

    fun listed(): List<PcGame> = _games.value.map { PcGame(FileSource.OWN, it.id, it.title, listOfNotNull(picture(it.cover)), banner = picture(it.banner).orEmpty()) }

    private val art = File(app.filesDir, "own-art")

    /** Where one of the player's pictures is, for the screen to load. */
    fun picture(name: String): String? = name.takeIf(String::isNotEmpty)?.let { Uri.fromFile(File(art, it)).toString() }

    /** Takes [from] as the cover of [game], or its [wide] header picture; false when it isn't a picture that can be read. */
    suspend fun setPicture(game: PcGame, from: Uri, wide: Boolean): Boolean = withContext(Dispatchers.IO) {
        // A new name each time, so that an old picture isn't shown from memory.
        val name = "${game.id}-${if (wide) "wide" else "cover"}-${System.currentTimeMillis()}"
        val to = File(art, name)
        try {
            art.mkdirs()
            app.contentResolver.openInputStream(from)?.use { input ->
                to.outputStream().use { out ->
                    val buffer = ByteArray(1 shl 16)
                    var size = 0L
                    while (size <= PICTURE_MOST) { val n = input.read(buffer); if (n < 0) break; size += n; out.write(buffer, 0, n) }
                }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(to.path, bounds)
            if (bounds.outWidth <= 0 || to.length() > PICTURE_MOST) { to.delete(); return@withContext false }
        } catch (e: IOException) {
            to.delete()
            return@withContext false
        } catch (e: SecurityException) {
            to.delete()
            return@withContext false
        }
        replacePicture(game, name, wide)
        true
    }

    /** Back to the store's picture, if it has one. */
    fun clearPicture(game: PcGame, wide: Boolean) = replacePicture(game, "", wide)

    private fun replacePicture(game: PcGame, name: String, wide: Boolean) {
        val old = of(game) ?: return
        set(_games.value.map { if (it.id != game.id) it else if (wide) it.copy(banner = name) else it.copy(cover = name) })
        val gone = if (wide) old.banner else old.cover
        if (gone.isNotEmpty()) File(art, gone).delete()
    }

    fun describe(game: PcGame, text: String) = set(_games.value.map { if (it.id == game.id) it.copy(about = text.trim().take(ABOUT_MOST)) else it })

    fun addFolder(tree: Uri) = add { into ->
        val name = nameOf(DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)))
        val ids = ArrayList<Triple<String, String, Long>>()
        val empty = ArrayList<String>()
        walk(tree, DocumentsContract.getTreeDocumentId(tree), "", ids, empty, 0)
        // Android's Downloads shortcut can name a folder's subfolders and none of its files.
        if (tree.authority == DOWNLOADS && ids.none { it.first.endsWith(".exe", ignoreCase = true) }) throw Stop(Problem.HIDDEN)
        // Old games save into a folder that came empty with them, and don't make it themselves.
        empty.forEach { safe(into, it)?.mkdirs() }
        copy(name, ids.sumOf { it.third }, ids.map { (path, id, _) -> path to DocumentsContract.buildDocumentUriUsingTree(tree, id) }, into)
        name
    }

    /** Files picked together: a program, an installer with its parts, or one .zip. */
    fun addFiles(files: List<Uri>) = add { into ->
        val named = files.map { nameOf(it) to it }
        val zip = named.singleOrNull()?.takeIf { it.first.endsWith(".zip", ignoreCase = true) }
        if (zip != null) {
            unpack(zip.first, zip.second, into)
            zip.first
        } else {
            copy(named.first().first, named.sumOf { sizeOf(it.second) }, named, into)
            (named.firstOrNull { it.first.endsWith(".exe", ignoreCase = true) } ?: named.first()).first
        }
    }

    private class Stop(val why: Problem) : Exception()

    private fun add(bring: suspend (File) -> String) {
        synchronized(this) {
            if (job?.isActive == true) return
            _problem.value = null
            _adding.value = Adding("", 0, 0)
            job = scope.launch {
                val id = UUID.randomUUID().toString().replace("-", "").take(8)
                val temp = File(app.windowsGames.root(), ".new-$id")
                try {
                    temp.mkdirs()
                    val name = bring(temp)
                    // A folder that wraps everything adds nothing.
                    var root = temp
                    while (true) { val only = root.listFiles()?.singleOrNull()?.takeIf(File::isDirectory) ?: break; root = only }
                    // A folder is named for what it is more often than the archive around it.
                    val title = OwnGames.title(name)
                    val files = root.walkTopDown().filter(File::isFile).associate { it.relativeTo(root).path to it.length() }
                    val kind = OwnGames.kind(files, title) { path -> try { File(root, path).inputStream().use(OwnGames::installs) } catch (_: IOException) { false } }
                    if (kind == OwnGames.Kind.Nothing) throw Stop(Problem.NOTHING)
                    val folder = "${EpicContent.folderName(title.replace("..", " ")).ifEmpty { "game" }.take(60)} ($id)"
                    val dir = File(app.windowsGames.root(), folder)
                    if (!root.renameTo(dir)) throw IOException("can't be put in its place")
                    val game = OwnGame(id, title, folder, (kind as? OwnGames.Kind.Installer)?.program.orEmpty(), added = System.currentTimeMillis())
                    app.windowsGames.put(PcGame(FileSource.OWN, id, title, emptyList()), dir)
                    set(_games.value + game)
                    _added.value = "${FileSource.OWN.id}:$id"
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Stop) {
                    _problem.value = e.why
                } catch (e: IOException) {
                    Log.w("OwnLibrary", "not added: ${e.javaClass.simpleName}")
                    _problem.value = if (full(e)) Problem.SPACE else Problem.FAILED
                } catch (e: SecurityException) {
                    _problem.value = Problem.FAILED
                } catch (e: IllegalArgumentException) {
                    // Names in an archive that aren't text, or a folder that is gone.
                    _problem.value = Problem.FAILED
                } finally {
                    temp.deleteRecursively()
                    _adding.value = null
                }
            }
        }
        PcCopyService.start(app)
    }

    private fun full(e: Throwable): Boolean = generateSequence(e) { it.cause }.any { it is ErrnoException && it.errno == OsConstants.ENOSPC }

    private suspend fun copy(name: String, total: Long, files: List<Pair<String, Uri>>, into: File) {
        if (files.isEmpty()) throw Stop(Problem.NOTHING)
        _adding.value = Adding(OwnGames.title(name), 0, total)
        if ((app.storage.freeBytes(into) ?: Long.MAX_VALUE) < total + SPARE) throw Stop(Problem.SPACE)
        for ((path, uri) in files) {
            val to = safe(into, path) ?: continue
            (app.contentResolver.openInputStream(uri) ?: throw IOException("can't be read")).use { write(it, to) }
        }
    }

    private suspend fun unpack(name: String, uri: Uri, into: File) {
        _adding.value = Adding(OwnGames.title(name), 0, 0)
        var any = false
        ZipInputStream((app.contentResolver.openInputStream(uri) ?: throw IOException("can't be read")).buffered(1 shl 16)).use { zip ->
            while (true) {
                val entry = try { zip.nextEntry } catch (e: java.util.zip.ZipException) { throw Stop(Problem.ARCHIVE) } ?: break
                val to = safe(into, entry.name.replace('\\', '/').trimEnd('/')) ?: throw Stop(Problem.ARCHIVE)
                if (entry.isDirectory) { to.mkdirs(); continue }
                try { write(zip, to) } catch (e: java.util.zip.ZipException) { throw Stop(Problem.ARCHIVE) }
                any = true
                if ((app.storage.freeBytes(into) ?: Long.MAX_VALUE) < SPARE) throw Stop(Problem.SPACE)
            }
        }
        if (!any) throw Stop(Problem.ARCHIVE)
    }

    /** Where [path] goes; never outside of [into]. */
    private fun safe(into: File, path: String): File? = SaveBackupRules.safePath(path.removePrefix("./"))?.let { File(into, it) }

    private suspend fun write(from: InputStream, to: File) {
        to.parentFile?.mkdirs()
        val buffer = ByteArray(1 shl 18)
        var told = 0L
        to.outputStream().use { out ->
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = from.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                told += n
                if (told >= STEP) { val more = told; _adding.update { it?.copy(bytes = it.bytes + more) }; told = 0 }
            }
        }
        _adding.update { it?.copy(bytes = it.bytes + told) }
    }

    private fun walk(tree: Uri, parent: String, path: String, into: MutableList<Triple<String, String, Long>>, all: MutableList<String>, depth: Int) {
        if (depth > DEEPEST) return
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE)
        val folders = ArrayList<Pair<String, String>>()
        (app.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent), columns, null, null, null) ?: throw IOException("can't be read")).use { c ->
            while (c.moveToNext()) {
                val name = path + c.getString(1)
                if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) folders += c.getString(0) to "$name/"
                else into += Triple(name, c.getString(0), if (c.isNull(3)) 0 else c.getLong(3))
            }
        }
        folders.forEach { (id, name) ->
            all += name.removeSuffix("/")
            walk(tree, id, name, into, all, depth + 1)
        }
    }

    private fun nameOf(uri: Uri): String = column(uri, OpenableColumns.DISPLAY_NAME) { getString(it) }?.replace('/', '_')?.ifEmpty { null } ?: "Game"
    private fun sizeOf(uri: Uri): Long = column(uri, OpenableColumns.SIZE) { if (isNull(it)) 0 else getLong(it) } ?: 0

    private fun <T> column(uri: Uri, name: String, read: android.database.Cursor.(Int) -> T): T? =
        app.contentResolver.query(uri, arrayOf(name), null, null, null)?.use { if (it.moveToFirst()) it.read(0) else null }

    fun rename(game: PcGame, title: String) {
        val clean = title.trim().take(OwnGames.MAX_TITLE).ifEmpty { return }
        app.pcSaves.renamed(game, clean)
        set(_games.value.map { if (it.id == game.id) it.copy(title = clean, brought = "") else it })
        // Its store page may be another one's now.
        app.gameInfos.forget(game)
    }

    /** The game is [found] on Steam, or "" when it is known as none: see [OwnGames.named]. */
    fun named(game: PcGame, found: String) {
        val own = of(game) ?: return
        // A folder is named for the title it was brought with: another title is the player's.
        val renamed = own.folder != "${EpicContent.folderName(own.title.replace("..", " ")).ifEmpty { "game" }.take(60)} (${own.id})"
        val now = OwnGames.named(own, found, renamed)
        if (now == own) return
        app.pcSaves.renamed(game, now.title)
        set(_games.value.map { if (it.id == own.id) it.copy(title = now.title, brought = now.brought) else it })
    }

    fun forget(id: String) {
        _games.value.firstOrNull { it.id == id }?.let { listOf(it.cover, it.banner).filter(String::isNotEmpty).forEach { name -> File(art, name).delete() } }
        set(_games.value.filter { it.id != id })
    }

    /** Not an installer after all, or the other way round. */
    fun isInstaller(game: PcGame, program: String) = set(_games.value.map { if (it.id == game.id) it.copy(installer = program) else it })

    /**
     * After a program ran in the Windows folder [prefix] ([windows]): when it was an installer, takes the game it left there
     * out of it, to where all games are, as the engine makes that folder anew at times. A link stays in its place.
     * True when a game was found.
     */
    suspend fun settle(game: PcGame, prefix: String, windows: File): Boolean = withContext(Dispatchers.IO) {
        val own = of(game) ?: return@withContext false
        val drive = File(windows, "drive_c")
        val files = drive.walkTopDown().onEnter { !java.nio.file.Files.isSymbolicLink(it.toPath()) && (it == drive || it.parentFile != drive || it.name != "windows") }.maxDepth(DEEPEST)
            .filter { it.isFile && it.name.endsWith(".exe", ignoreCase = true) }.associate { it.relativeTo(drive).path to it.length() }
        val place = OwnGames.installed(files, own.title) ?: return@withContext false
        val from = File(drive, place.folder)
        val to = File(app.windowsGames.root(), own.folder)
        val away = File(app.windowsGames.root(), ".old-${own.id}")
        try {
            if (to.exists() && !to.renameTo(away)) return@withContext false
            if (!from.renameTo(to)) { away.renameTo(to); return@withContext false }
            // Windows knows it by the place it was installed to.
            try { Os.symlink(to.path, from.path) } catch (e: ErrnoException) { Log.w("OwnLibrary", "no link: ${e.errno}") }
        } finally {
            away.deleteRecursively()
        }
        set(_games.value.map { if (it.id == own.id) it.copy(installer = "", prefix = prefix) else it })
        app.windowsGames.put(game, to)
        true
    }

    private fun set(all: List<OwnGame>) = synchronized(this) {
        _games.value = all
        val new = File(file.path + ".new")
        try {
            new.writeText(OwnGames.encode(all))
            if (!new.renameTo(file)) new.delete()
        } catch (e: IOException) {
            Log.w("OwnLibrary", "the list isn't kept", e)
        }
    }

    companion object {
        private const val DEEPEST = 24
        private const val PICTURE_MOST = 20L shl 20
        private const val ABOUT_MOST = 4000
        private const val SPARE = 200L shl 20
        private const val STEP = 4L shl 20
        /** What the system's file picker is asked for: a .exe has no type of its own there. */
        val TYPES = arrayOf("*/*")
        private const val DOWNLOADS = "com.android.providers.downloads.documents"

        /** Where the folder picker starts: Download on the phone's own storage, which shows every file in it. */
        val START: Uri get() = DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:Download")

        fun openTree(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
    }
}
