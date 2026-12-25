package io.github.prayasj.portkraken.mods

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.prayasj.portkraken.core.install.Sha256
import io.github.prayasj.portkraken.core.library.Mod
import io.github.prayasj.portkraken.core.library.ModFile
import io.github.prayasj.portkraken.core.library.ModRules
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
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipFile

/**
 * The mods the player adds to each port: files put in a folder the player chose, and taken out again.
 * The app keeps its own copy of every mod, and of every file of the game that one replaces, so
 * turning a mod off leaves the folder as it was. Works on files only: nothing runs, nothing is
 * patched in memory.
 */
class ModManager(private val context: Context) {
    enum class Problem { NOT_ZIP, UNSAFE, FOLDER, SPACE, CLASH }

    sealed interface State {
        data object Busy : State
        /** [detail] names the other mod of a [Problem.CLASH]. */
        data class Failed(val problem: Problem, val detail: String = "") : State
    }

    private class Trouble(val problem: Problem, val detail: String = "") : Exception()

    private val prefs = context.getSharedPreferences("mod_folders", Context.MODE_PRIVATE)
    private val root = File(context.filesDir, "mods")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()

    private val _folders = MutableStateFlow(prefs.all.mapNotNull { (k, v) -> (v as? String)?.let { k to it } }.toMap())
    /** Where each port looks for its mods. */
    val folders: StateFlow<Map<String, String>> = _folders.asStateFlow()

    private val _mods = MutableStateFlow(root.listFiles().orEmpty().mapNotNull { d ->
        runCatching { d.name to ModRules.decode(File(d, LIST).readText()) }.getOrNull()
    }.toMap())
    val mods: StateFlow<Map<String, List<Mod>>> = _mods.asStateFlow()

    private val _states = MutableStateFlow<Map<String, State>>(emptyMap())
    val states: StateFlow<Map<String, State>> = _states.asStateFlow()

    /** The folder only changes while no mod is on: theirs are in the old one. */
    fun canChangeFolder(port: String): Boolean = _mods.value[port].orEmpty().none { it.on || it.files.isNotEmpty() }

    fun setFolder(port: String, tree: Uri) {
        if (!canChangeFolder(port)) return
        prefs.edit { putString(port, tree.toString()) }
        _folders.update { it + (port to tree.toString()) }
        _states.update { it - port }
    }

    /** Adds the .zip or the loose files in [uris] as one mod, off until the player turns it on. */
    fun add(port: String, uris: List<Uri>) = work(port) {
        val names = uris.map(::displayName)
        val zip = uris.singleOrNull()?.takeIf { names[0].endsWith(".zip", ignoreCase = true) }
        val id = newId()
        val files = File(dir(port, id), FILES)
        try {
            if (zip != null) unzip(zip, files) else uris.forEachIndexed { i, uri ->
                val path = ModRules.layout(listOf(names[i]), unwrap = false)?.values?.single() ?: throw Trouble(Problem.UNSAFE)
                if (OTHER_ARCHIVES.any { path.endsWith(it, ignoreCase = true) }) throw Trouble(Problem.NOT_ZIP)
                (context.contentResolver.openInputStream(uri) ?: throw Trouble(Problem.FOLDER)).use { copy(it, File(files, path)) }
            }
        } catch (e: Exception) {
            dir(port, id).deleteRecursively()
            throw e
        }
        save(port, _mods.value[port].orEmpty() + Mod(id, names[0].substringBeforeLast('.').ifBlank { names[0] }))
    }

    /** Takes a downloaded Workshop item as a mod; [from] is moved. */
    fun addWorkshop(port: String, item: Long, name: String, from: File, done: () -> Unit) = work(port, wait = true) {
        val old = _mods.value[port].orEmpty().filter { it.workshop == item }
        old.forEach { takeOut(port, it) }
        val id = newId()
        val files = File(dir(port, id).apply { mkdirs() }, FILES)
        if (!from.renameTo(files) && !(from.copyRecursively(files, overwrite = true) && from.deleteRecursively())) throw Trouble(Problem.SPACE)
        save(port, _mods.value[port].orEmpty().filter { it.workshop != item } + Mod(id, name, folder = old.firstOrNull()?.folder.orEmpty(), workshop = item))
        old.forEach { dir(port, it.id).deleteRecursively() }
        done()
    }

    /** The folders inside the port's one that [mod] could go to are the player's to name: "" is the folder itself. */
    fun turnOn(port: String, mod: String, folder: String) = work(port) { putIn(port, find(port, mod), folder) }

    fun turnOff(port: String, mod: String) = work(port) { takeOut(port, find(port, mod)) }

    fun delete(port: String, mod: String) = work(port) {
        takeOut(port, find(port, mod))
        save(port, _mods.value[port].orEmpty().filter { it.id != mod })
        dir(port, mod).deleteRecursively()
    }

    fun clearState(port: String) = _states.update { if (it[port] is State.Busy) it else it - port }

    /** The files [mod] has, by their path in it. */
    fun files(port: String, mod: String): List<String> = File(dir(port, mod), FILES).let { base ->
        base.walkTopDown().filter { it.isFile }.map { it.relativeTo(base).invariantSeparatorsPath }.sorted().toList()
    }

    private fun find(port: String, id: String) = _mods.value[port].orEmpty().first { it.id == id }

    private fun putIn(port: String, mod: Mod, folder: String) {
        if (mod.on) return
        // What an interrupted try left goes first.
        if (mod.files.isNotEmpty()) takeOut(port, mod)
        val place = folder.trim().trim('/').replace('\\', '/')
        if (place.isNotEmpty() && io.github.prayasj.portkraken.core.library.SaveBackupRules.safePath(place) == null) throw Trouble(Problem.UNSAFE)
        val writer = writer(port)
        val base = File(dir(port, mod.id), FILES)
        val kept = File(dir(port, mod.id), KEPT)
        kept.deleteRecursively()
        val sources = base.walkTopDown().filter { it.isFile }.associateBy { (if (place.isEmpty()) "" else "$place/") + it.relativeTo(base).invariantSeparatorsPath }
        ModRules.clashes(sources.keys, _mods.value[port].orEmpty().filter { it.id != mod.id }).firstOrNull()?.let { throw Trouble(Problem.CLASH, it.name) }
        val needed = sources.values.sumOf { it.length() }
        writer.freeBytes()?.takeIf { it > 0 }?.let { if (it < needed + MARGIN) throw Trouble(Problem.SPACE) }
        val half = File(dir(port, mod.id), HALF).apply { createNewFile() }
        // The game's own files are safe in the app before the first one is touched.
        val files = sources.map { (path, file) ->
            val there = writer.exists(path)
            if (there) writer.read(path).use { copy(it, File(kept, path)) }
            ModFile(path, file.inputStream().use { Sha256.hex(it) }, there)
        }
        var now = mod.copy(folder = place, files = files)
        change(port, now)
        try {
            sources.forEach { (path, file) -> file.inputStream().use { write(writer, path, it) } }
        } catch (e: Exception) {
            takeOut(port, now)
            throw e
        }
        now = now.copy(on = true)
        change(port, now)
        half.delete()
    }

    private fun takeOut(port: String, mod: Mod) {
        if (mod.files.isEmpty()) return
        val writer = writer(port)
        val kept = File(dir(port, mod.id), KEPT)
        // Stopped half way: a file that is neither the game's nor the mod's is a broken one of ours.
        val half = File(dir(port, mod.id), HALF)
        val mine = if (half.exists()) mod.files else mod.files.filter { file ->
            ModRules.undo(file, if (writer.exists(file.path)) writer.read(file.path).use { Sha256.hex(it) } else null) != ModRules.Undo.LEAVE
        }
        // From here on, stopping leaves the job marked as half done, with only what is left to undo.
        change(port, mod.copy(on = false, files = mine))
        half.createNewFile()
        mine.forEach { file ->
            if (!file.replaced) writer.delete(file.path) else File(kept, file.path).takeIf { it.exists() }?.inputStream()?.use { write(writer, file.path, it) }
        }
        change(port, mod.copy(on = false, files = emptyList()))
        kept.deleteRecursively()
        File(dir(port, mod.id), HALF).delete()
    }

    private fun writer(port: String) = SafWriter(context, (_folders.value[port] ?: throw Trouble(Problem.FOLDER)).toUri())

    private fun write(writer: SafWriter, path: String, input: InputStream) = writer.open(path).use { out ->
        val buffer = ByteArray(256 * 1024)
        var at = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            out.write(at, buffer, 0, n)
            at += n
        }
        out.truncate(at)
    }

    private fun unzip(uri: Uri, to: File) {
        val temp = File.createTempFile("mod", ".zip", context.cacheDir)
        try {
            (context.contentResolver.openInputStream(uri) ?: throw Trouble(Problem.FOLDER)).use { copy(it, temp) }
            val zip = try { ZipFile(temp) } catch (e: IOException) { throw Trouble(Problem.NOT_ZIP) }
            zip.use { z ->
                val entries = z.entries().asSequence().filter { !it.isDirectory }.toList()
                val layout = ModRules.layout(entries.map { it.name }, unwrap = true) ?: throw Trouble(if (entries.isEmpty()) Problem.NOT_ZIP else Problem.UNSAFE)
                entries.forEach { e -> layout[e.name]?.let { path -> z.getInputStream(e).use { copy(it, File(to, path)) } } }
            }
        } finally {
            temp.delete()
        }
    }

    /** Copies, and stops before the device is full: an archive may unpack to far more than it says. */
    private fun copy(input: InputStream, to: File) {
        to.parentFile?.mkdirs()
        to.outputStream().use { out ->
            val buffer = ByteArray(256 * 1024)
            var since = 0L
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                since += n
                if (since > CHECK) {
                    since = 0
                    if (root.parentFile!!.usableSpace.let { it in 1 until MARGIN }) throw Trouble(Problem.SPACE)
                }
            }
        }
    }

    private fun displayName(uri: Uri): String = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "mod"

    private fun newId() = UUID.randomUUID().toString().take(8)
    private fun dir(port: String, mod: String) = File(File(root, port), mod)
    private fun change(port: String, mod: Mod) = save(port, _mods.value[port].orEmpty().map { if (it.id == mod.id) mod else it })

    private fun save(port: String, mods: List<Mod>) {
        val d = File(root, port).apply { mkdirs() }
        // Written aside first: this list is what lets a mod be undone.
        val temp = File(d, "$LIST.new")
        temp.writeText(ModRules.encode(mods))
        if (!temp.renameTo(File(d, LIST))) throw IOException("cannot save")
        _mods.update { it + (port to mods) }
    }

    /** One thing at a time; while a port is busy, another request is dropped unless it can [wait]. */
    private fun work(port: String, wait: Boolean = false, block: () -> Unit) {
        if (!wait && _states.value[port] is State.Busy) return
        _states.update { it + (port to State.Busy) }
        scope.launch {
            val end = lock.withLock {
                try {
                    block()
                    null
                } catch (e: Trouble) {
                    State.Failed(e.problem, e.detail)
                } catch (e: Exception) {
                    State.Failed(Problem.FOLDER)
                }
            }
            _states.update { if (end == null) it - port else it + (port to end) }
        }
    }

    private companion object {
        const val LIST = "mods.json"
        const val FILES = "files"
        const val KEPT = "kept"
        const val HALF = "half"
        const val MARGIN = 200L shl 20
        const val CHECK = 32L shl 20
        val OTHER_ARCHIVES = listOf(".7z", ".rar", ".tar", ".gz", ".xz")
    }
}
