package io.github.prayasj.portkraken.sources

import android.content.Context
import androidx.core.content.edit
import io.github.prayasj.portkraken.core.epic.EpicPlaytime
import io.github.prayasj.portkraken.core.gog.GogPlaytime
import io.github.prayasj.portkraken.epic.EpicAccount
import io.github.prayasj.portkraken.epic.EpicException
import io.github.prayasj.portkraken.gog.GogAccount
import io.github.prayasj.portkraken.gog.GogException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONException
import org.json.JSONObject
import java.util.UUID

/** A store that counts the time played. */
interface PlayedStore {
    val signedIn: Boolean

    /** False when the store doesn't want it; [Later] when it can't be told now. */
    suspend fun tell(id: String, from: Long, to: Long, machine: String): Boolean

    /** Minutes by game, at least of [id]. */
    suspend fun minutes(id: String): Map<String, Int>

    class Later : Exception()
}

class EpicPlayed(private val epic: EpicAccount) : PlayedStore {
    override val signedIn get() = epic.login.value?.expired == false
    override suspend fun tell(id: String, from: Long, to: Long, machine: String) = asked { epic.tellPlaytime(EpicPlaytime.session(id, from, to, machine)) } != null
    override suspend fun minutes(id: String) = asked { EpicPlaytime.read(epic.playtimes()) }.orEmpty()

    private suspend fun <T> asked(block: suspend () -> T): T? = try { block() } catch (e: EpicException) {
        if (e.reason == EpicException.Reason.UNREACHABLE || e.reason == EpicException.Reason.SIGNED_OUT) throw PlayedStore.Later()
        null
    }
}

class GogPlayed(private val gog: GogAccount) : PlayedStore {
    override val signedIn get() = gog.login.value?.expired == false
    override suspend fun tell(id: String, from: Long, to: Long, machine: String) = asked { gog.tellPlayed(id, GogPlaytime.session(from, to)) } != null
    override suspend fun minutes(id: String) = asked { mapOf(id to GogPlaytime.read(gog.played(id))) }.orEmpty()

    private suspend fun <T> asked(block: suspend () -> T): T? = try { block() } catch (e: GogException) {
        if (e.reason == GogException.Reason.UNREACHABLE || e.reason == GogException.Reason.SIGNED_OUT) throw PlayedStore.Later()
        null
    }
}

/** The time the player spent in a [store]'s games: its own count, and what is played here told to it. */
class PlayedTime(context: Context, name: String, private val store: PlayedStore) {
    private val prefs = context.getSharedPreferences("${name}_played", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    private val _minutes = MutableStateFlow<Map<String, Int>>(emptyMap())
    /** By the store's id of a game, once it answered. */
    val minutes: StateFlow<Map<String, Int>> = _minutes.asStateFlow()

    private val _tells = MutableStateFlow(prefs.getBoolean(TELLS, true))
    /** Whether the store is told what is played. */
    val tells: StateFlow<Boolean> = _tells.asStateFlow()

    fun setTells(on: Boolean) {
        prefs.edit { putBoolean(TELLS, on) }
        _tells.value = on
    }

    /** The game [game] was started as the session [id]. */
    fun started(id: String, game: String) {
        if (_tells.value) prefs.edit { putString(RUNS + id, game) }
    }

    /** That session ended. Only one that was noted counts, and once. */
    fun ended(id: String, from: Long, to: Long) {
        val game = prefs.getString(RUNS + id, null) ?: return
        prefs.edit {
            remove(RUNS + id)
            if (to - from >= LEAST_MS && _tells.value) putString(TELL + id, JSONObject().put("app", game).put("from", from).put("to", to).toString())
        }
    }

    /** Tells what is still untold, then asks for the count of [game]. What can't be done now is tried the next time. */
    suspend fun refresh(game: String) = mutex.withLock {
        if (!store.signedIn) return@withLock
        try {
            for ((key, value) in prefs.all) {
                if (!key.startsWith(TELL) || value !is String) continue
                try {
                    val o = JSONObject(value)
                    store.tell(o.getString("app"), o.getLong("from"), o.getLong("to"), machine())
                } catch (_: JSONException) {
                }
                prefs.edit { remove(key) }
            }
            val now = store.minutes(game)
            _minutes.update { it + now }
        } catch (_: PlayedStore.Later) {
        } catch (_: IllegalArgumentException) {
        }
    }

    /** Another account may sign in next. */
    fun signOut() {
        prefs.edit { clear() }
        _minutes.value = emptyMap()
        _tells.value = true
    }

    /** Stores tell devices apart by a name; this one says nothing about the device. */
    private fun machine(): String = prefs.getString(MACHINE, null) ?: UUID.randomUUID().toString().also { prefs.edit { putString(MACHINE, it) } }

    private companion object {
        const val TELLS = "tells"
        const val RUNS = "runs:"
        const val TELL = "tell:"
        const val MACHINE = "machine"
        const val LEAST_MS = 60_000L
    }
}
