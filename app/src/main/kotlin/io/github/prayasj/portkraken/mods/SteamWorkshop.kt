package io.github.prayasj.portkraken.mods

import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.steam.SteamException
import io.github.prayasj.portkraken.steam.WorkshopItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

/**
 * Mods from a game's Steam Workshop, with the player's own account: the ones they subscribed to,
 * or one by its link. They come through the same queue as the game's files, then become a mod.
 */
class SteamWorkshop(private val app: PortKrakenApplication) {
    sealed interface Listing {
        data object Loading : Listing
        data class Ready(val items: List<WorkshopItem>) : Listing
        data class Failed(val reason: SteamException.Reason) : Listing
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _lists = MutableStateFlow<Map<Int, Listing>>(emptyMap())
    val lists: StateFlow<Map<Int, Listing>> = _lists.asStateFlow()

    /** Items that could not start, by id. */
    private val _problems = MutableStateFlow<Map<Long, SteamException.Reason>>(emptyMap())
    val problems: StateFlow<Map<Long, SteamException.Reason>> = _problems.asStateFlow()

    private val _asked = MutableStateFlow<Set<Long>>(emptySet())
    /** Items being looked up. */
    val asked: StateFlow<Set<Long>> = _asked.asStateFlow()
    private val taking = java.util.Collections.synchronizedSet(HashSet<Long>())

    private val prefs = app.getSharedPreferences("workshop", android.content.Context.MODE_PRIVATE)

    init {
        // A finished download becomes a mod of the port it was asked for.
        scope.launch {
            app.gameDownloads.items.collect { all ->
                all.values.filter { it.key.startsWith(PREFIX) && it.status == GameDownloads.Status.Done }.forEach { item ->
                    val id = item.key.removePrefix(PREFIX).toLongOrNull() ?: return@forEach
                    val port = prefs.getString("$id", null) ?: return@forEach
                    val dir = (item.target as? GameDownloads.Target.Dir)?.let { File(it.path) }?.takeIf { it.isDirectory } ?: return@forEach
                    if (taking.add(id)) app.mods.addWorkshop(port, id, item.label, dir) {
                        app.gameDownloads.clear(item.key)
                        taking -= id
                    }
                }
            }
        }
    }

    fun list(appId: Int, again: Boolean = false) {
        if (!again && _lists.value[appId].let { it is Listing.Ready || it is Listing.Loading }) return
        _lists.update { it + (appId to Listing.Loading) }
        scope.launch {
            val end = try { Listing.Ready(app.steam.withSession { it.workshopSubscriptions(appId) }) } catch (e: Exception) { Listing.Failed(reason(e)) }
            _lists.update { it + (appId to end) }
        }
    }

    /** Brings item [id] for [port]; [appId] is the game it has to be of. */
    fun bring(port: String, appId: Int, id: Long) {
        if (id in _asked.value) return
        _problems.update { it - id }
        _asked.update { it + id }
        scope.launch {
            try {
                val item = app.steam.withSession { it.workshopItem(id) }
                if (item == null || item.appId != appId) throw SteamException(SteamException.Reason.NO_DEPOTS)
                val plan = app.steamDownloads.planWorkshop(PREFIX + id, item)
                prefs.edit().putString("$id", port).apply()
                app.gameDownloads.start(plan, GameDownloads.Target.Dir(File(app.filesDir, "workshop/$id").path), spaceFactor = 2)
            } catch (e: Exception) {
                _problems.update { it + (id to reason(e)) }
            } finally {
                _asked.update { it - id }
            }
        }
    }

    private fun reason(e: Exception) = (e as? SteamException)?.reason ?: SteamException.Reason.FAILED

    companion object { const val PREFIX = "workshop/" }
}
