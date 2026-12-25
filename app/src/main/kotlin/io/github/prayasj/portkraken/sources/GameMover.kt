package io.github.prayasj.portkraken.sources

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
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

/**
 * Moves a downloaded game's folder to another one (an SD card), with all there is in it: the port
 * may keep saves there. The old folder goes only when every file is in the new one, whole.
 */
class GameMover(private val context: Context, private val downloads: GameDownloads) {
    sealed interface State {
        data class Moving(val bytes: Long, val total: Long) : State
        data object Done : State
        data class NoSpace(val missing: Long) : State
        /** There is already a folder with that name. */
        data object Taken : State
        data object Failed : State
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val _states = MutableStateFlow<Map<String, State>>(emptyMap())
    val states: StateFlow<Map<String, State>> = _states.asStateFlow()
    @Volatile private var stop: String? = null

    /** Only a game's own folder inside the games folder: a port's shared folder must stay where the port looks. */
    fun canMove(item: GameDownloads.Item): Boolean =
        item.status == GameDownloads.Status.Done && (item.target as? GameDownloads.Target.Tree)?.base?.isNotBlank() == true

    fun cancel(key: String) { stop = key }

    fun move(key: String, to: Uri) {
        val item = downloads.items.value[key]?.takeIf(::canMove) ?: return
        val from = item.target as GameDownloads.Target.Tree
        if (_states.value[key] is State.Moving || from.uri == to.toString()) return
        _states.update { it + (key to State.Moving(0, item.plan.totalBytes ?: 0)) }
        stop = null
        scope.launch {
            lock.withLock {
                // Outside the update: it runs again when the state changes meanwhile, and moving tells its progress there.
                val end = run(key, from, to)
                _states.update { it + (key to end) }
            }
        }
    }

    private fun run(key: String, from: GameDownloads.Target.Tree, to: Uri): State {
        val source = from.uri.toUri()
        val new = SafWriter(context, to, from.base)
        var ours = false
        try {
            val files = filesUnder(context, source, from.base)
            if (files.isEmpty()) return State.Failed
            if (filesUnder(context, to, from.base).isNotEmpty()) return State.Taken
            val total = files.sumOf { it.second }
            new.freeBytes()?.takeIf { it > 0 }?.let { free -> if (free < total + MARGIN) return State.NoSpace(total + MARGIN - free) }
            ours = true
            val old = SafWriter(context, source, from.base)
            val buffer = ByteArray(1 shl 20)
            var moved = 0L
            var told = 0L
            files.forEach { (path, size) ->
                var at = 0L
                old.read(path).use { input ->
                    new.open(path).use { out ->
                        while (true) {
                            if (stop == key) throw IOException("stopped")
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(at, buffer, 0, n)
                            at += n
                            val now = System.currentTimeMillis()
                            if (now - told > 250) {
                                told = now
                                _states.update { it + (key to State.Moving(moved + at, total)) }
                            }
                        }
                    }
                }
                if (at != size || new.size(path) != size) throw IOException("not whole")
                moved += size
            }
            downloads.retarget(key, GameDownloads.Target.Tree(to.toString(), from.base))
        } catch (e: Exception) {
            android.util.Log.w("GameMover", "The game was not moved", e)
            // The old folder was not touched: what was copied goes.
            if (ours) runCatching { SafWriter(context, to, "").delete(from.base) }
            return if (stop == key) State.Failed.also { stop = null } else State.Failed
        }
        runCatching { SafWriter(context, source, "").delete(from.base) }
        return State.Done
    }

    private companion object { const val MARGIN = 100L shl 20 }
}
