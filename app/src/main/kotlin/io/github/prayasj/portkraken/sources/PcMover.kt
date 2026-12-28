package io.github.prayasj.portkraken.sources

import android.os.Environment
import android.util.Log
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.FolderMove
import java.io.File
import java.io.IOException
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

/** Moves PC games to the SD card and back. They go into PortKraken's own folder there, which needs no permission. */
class PcMover(private val app: PortKrakenApplication) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val folders = FolderMove(app.windowsGames.root())
    private val _states = MutableStateFlow<Map<String, GameMover.State>>(emptyMap())

    /** By [PcGame.key]. */
    val states: StateFlow<Map<String, GameMover.State>> = _states.asStateFlow()
    @Volatile private var stop: String? = null

    /** PortKraken's folder on the card, when there is one. */
    fun card(): File? = app.getExternalFilesDirs(null).drop(1).firstOrNull { it != null && Environment.getExternalStorageState(it) == Environment.MEDIA_MOUNTED }?.let { File(it, "windows-games") }

    fun onCard(dir: File): Boolean = folders.away(dir.name) != null
    /** On a card that isn't in the device. */
    fun gone(dir: File): Boolean = onCard(dir) && !dir.exists()
    fun delete(dir: File) = folders.delete(dir.name)
    fun tidy() = folders.tidy()
    fun moving(key: String) = _states.value[key] is GameMover.State.Moving
    fun cancel(key: String) { stop = key }

    fun move(key: String) {
        val dir = app.windowsGames.games.value[key]?.dir ?: return
        if (moving(key) || app.windowsGames.running() || !app.windowsGames.whole(key)) return
        _states.update { it + (key to GameMover.State.Moving(0, 0)) }
        stop = null
        scope.launch { lock.withLock { val end = run(key, dir); _states.update { it + (key to end) } } }
    }

    private suspend fun run(key: String, dir: File): GameMover.State {
        val back = onCard(dir)
        val to = if (back) app.windowsGames.root() else card() ?: return GameMover.State.Failed
        return try {
            to.mkdirs()
            val total = dir.walkTopDown().filter(File::isFile).sumOf(File::length)
            val missing = total + MARGIN - to.usableSpace
            if (missing > 0) return GameMover.State.NoSpace(missing)
            var told = 0L
            val from = dir.canonicalFile
            val say = { bytes: Long ->
                val now = System.currentTimeMillis()
                if (now - told > 250) { told = now; _states.update { it + (key to GameMover.State.Moving(bytes, total)) } }
                stop != key
            }
            if (back) folders.back(dir.name, say) else folders.out(dir.name, to, say)
            app.windowsGames.moved(from, dir.canonicalFile)
            GameMover.State.Done
        } catch (e: IOException) {
            Log.w("PcMover", "The game was not moved", e)
            GameMover.State.Failed
        }
    }

    private companion object { const val MARGIN = 200L shl 20 }
}
