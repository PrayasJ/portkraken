package io.github.prayasj.portkraken.mods

import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.ModArchive
import io.github.prayasj.portkraken.core.library.PcMod
import io.github.prayasj.portkraken.core.library.PcMods
import io.github.prayasj.portkraken.core.library.SaveBackupRules
import io.github.prayasj.portkraken.sources.PcGame
import java.io.File
import java.io.IOException
import java.util.UUID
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

/** The mods of the PC games, see [PcMods]: files in the game's folder, with the game's own kept. */
class PcModShelf(private val app: PortKrakenApplication) {
    enum class Problem { ARCHIVE, SPACE, RUNNING, FOLDER }

    /** [shared] are the files that several mods that are on change. */
    data class Shelf(val mods: List<PcMod> = emptyList(), val shared: Collection<String> = emptyList(), val busy: Boolean = false, val problem: Problem? = null)

    private val root = File(app.filesDir, "pc-mods")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val open = HashMap<String, PcMods>()
    private val _shelves = MutableStateFlow<Map<String, Shelf>>(emptyMap())

    /** By [PcGame.key], once [look]ed at. */
    val shelves: StateFlow<Map<String, Shelf>> = _shelves.asStateFlow()

    private fun store(key: String) = File(root, key.map { if (it.isLetterOrDigit() || it in "-_.") it else '_' }.joinToString(""))
    private fun dir(key: String): File? = app.windowsGames.games.value[key]?.dir
    private fun of(key: String): PcMods? = open[key] ?: dir(key)?.let { PcMods(it, store(key)) }?.also { open[key] = it }

    fun look(game: PcGame) = work(game.key, changes = false) {}

    /** Adds one archive, or loose files, as a mod that is off. */
    fun add(game: PcGame, uris: List<Uri>) = work(game.key, changes = false) { mods ->
        val names = uris.map(::nameOf)
        val id = UUID.randomUUID().toString().take(8)
        val files = mods.files(id)
        val room = { root.usableSpace > MARGIN }
        try {
            files.mkdirs()
            val archive = names.singleOrNull()?.substringAfterLast('.', "")?.lowercase() in ARCHIVES
            uris.forEachIndexed { n, uri ->
                val input = app.contentResolver.openInputStream(uri) ?: throw IOException("can't be read")
                if (archive) {
                    val temp = File.createTempFile("mod", null, app.cacheDir)
                    try {
                        input.use { ModArchive.copy(it, temp, room) }
                        ModArchive.unpack(temp, files, room)
                    } finally {
                        temp.delete()
                    }
                } else input.use { ModArchive.copy(it, File(files, SaveBackupRules.safePath(names[n]) ?: throw ModArchive.Unfit()), room) }
            }
            if (mods.paths(id).isEmpty()) throw ModArchive.Unfit()
            val place = PcMods.places(dir(game.key)!!, mods.paths(id)).first()
            mods.add(PcMod(id, if (archive || names.size == 1) names[0].substringBeforeLast('.').ifBlank { names[0] } else names[0], place))
        } catch (e: IOException) {
            files.parentFile?.deleteRecursively()
            throw e
        }
    }

    fun on(game: PcGame, id: String, folder: String?) = edit(game) { all -> all.map { if (it.id == id) it.copy(on = folder != null, folder = folder?.trim()?.trim('/') ?: it.folder) else it } }
    fun allOff(game: PcGame) = edit(game) { all -> all.map { it.copy(on = false) } }
    fun swap(game: PcGame, id: String, by: Int) = edit(game) { all ->
        val at = all.indexOfFirst { it.id == id }
        if (at < 0 || at + by !in all.indices) all else all.toMutableList().apply { add(at + by, removeAt(at)) }
    }
    fun remove(game: PcGame, id: String) = work(game.key) { it.remove(id) }

    private fun edit(game: PcGame, change: (List<PcMod>) -> List<PcMod>) = work(game.key) { it.set(change(it.mods)) }

    /** Where a mod could go, the likeliest first, and its files. */
    suspend fun places(game: PcGame, id: String): Pair<List<String>, List<String>> = withContext(Dispatchers.IO) {
        lock.withLock {
            val mods = of(game.key) ?: return@withLock emptyList<String>() to emptyList()
            val paths = mods.paths(id)
            PcMods.places(dir(game.key)!!, paths) to paths
        }
    }

    /**
     * Before the game starts: puts the mods back that an update of the game took out. Says which libraries of theirs
     * go before Windows' own.
     */
    suspend fun ready(game: PcGame): List<String> = withContext(Dispatchers.IO) {
        lock.withLock {
            val mods = of(game.key)?.takeIf { it.mods.isNotEmpty() } ?: return@withLock emptyList()
            try {
                if (!mods.fresh()) mods.apply()
            } catch (e: IOException) {
                Log.w("PcModShelf", "the mods aren't as they should be", e)
            }
            mods.standIns()
        }
    }

    /** The game is deleted, its mods with it. */
    fun forget(key: String) {
        _shelves.update { it - key }
        scope.launch { lock.withLock { open.remove(key); store(key).deleteRecursively() } }
    }

    private fun work(key: String, changes: Boolean = true, block: (PcMods) -> Unit) {
        if (_shelves.value[key]?.busy == true) return
        _shelves.update { it + (key to (it[key] ?: Shelf()).copy(busy = true, problem = null)) }
        scope.launch {
            lock.withLock {
                val mods = of(key)
                val problem = try {
                    if (mods == null) null else if (changes && app.windowsGames.running()) Problem.RUNNING else { block(mods); null }
                } catch (e: ModArchive.Unfit) {
                    Problem.ARCHIVE
                } catch (e: ModArchive.Full) {
                    Problem.SPACE
                } catch (e: IOException) {
                    Log.w("PcModShelf", "mods not changed", e)
                    if (root.usableSpace < MARGIN) Problem.SPACE else Problem.FOLDER
                } catch (e: IllegalArgumentException) {
                    Problem.FOLDER
                } catch (e: SecurityException) {
                    Problem.ARCHIVE
                }
                val shelf = Shelf(mods?.mods.orEmpty(), mods?.shared()?.values?.flatten()?.distinct().orEmpty(), problem = problem)
                _shelves.update { it + (key to shelf) }
            }
        }
    }

    private fun nameOf(uri: Uri): String = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "mod"

    private companion object {
        const val MARGIN = 200L shl 20
        val ARCHIVES = setOf("zip", "7z", "rar", "tar", "gz")
    }
}
