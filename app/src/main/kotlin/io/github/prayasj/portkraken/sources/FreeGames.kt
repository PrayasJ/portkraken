package io.github.prayasj.portkraken.sources

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.sources.GameNativeLayout
import io.github.prayasj.portkraken.core.store.Giveaway
import io.github.prayasj.portkraken.core.store.Giveaways
import io.github.prayasj.portkraken.data.Http
import io.github.prayasj.portkraken.epic.EpicException
import io.github.prayasj.portkraken.gog.GogException
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * What Epic and GOG give away now, from their public pages. The player takes a game on the store's own page, where they
 * accept its terms themselves; the library is read again when they come back.
 */
class FreeGames(private val app: PortKrakenApplication) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = app.getSharedPreferences("free-games", Context.MODE_PRIVATE)
    private val _now = MutableStateFlow<List<Giveaway>>(emptyList())
    val now: StateFlow<List<Giveaway>> = _now.asStateFlow()
    private val _hidden = MutableStateFlow(prefs.getStringSet(HIDDEN, null).orEmpty())
    val hidden: StateFlow<Set<String>> = _hidden.asStateFlow()
    /** The one whose store page was opened last: its library is read when the player is back. */
    @Volatile private var taking: Giveaway? = null
    @Volatile private var asked = 0L

    /** Asks the stores, when that is some time ago. */
    fun look() {
        if (System.currentTimeMillis() - asked < AGAIN_MS && _now.value.none { it.until < System.currentTimeMillis() }) return
        asked = System.currentTimeMillis()
        scope.launch { fetch() }
    }

    /** Null when neither store answered. */
    suspend fun fetch(): List<Giveaway>? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val country = Locale.getDefault().country.takeIf { it.length == 2 } ?: "US"
        val epic = get(EPIC.toHttpUrl().newBuilder().addQueryParameter("locale", "en-US").addQueryParameter("country", country).addQueryParameter("allowCountries", country).build().toString())
            ?.let { Giveaways.epic(it, now) }
        val gog = get("$GOG?$GOG_ASK&country=$country")?.let { front ->
            Giveaways.gogSection(front)?.let { get("$GOG/sections/$it?$GOG_ASK&country=$country") }?.let { listOfNotNull(Giveaways.gog(it, now)) }.orEmpty()
        }
        if (epic == null && gog == null) return@withContext null
        // A store that didn't answer keeps what it said before.
        val before = _now.value.filter { it.until > now }
        (epic ?: before.filter { it.store == Giveaways.EPIC }) .plus(gog ?: before.filter { it.store == Giveaways.GOG }).also { _now.value = it }
    }

    fun owned(one: Giveaway): Boolean =
        if (one.store == Giveaways.EPIC) app.epic.library.value.any { !it.dlc && (it.namespace == one.namespace || GameNativeLayout.normalize(it.title) == GameNativeLayout.normalize(one.title)) } else one.id in app.gog.library.value

    fun hide(one: Giveaway) {
        // Those that are over are forgotten.
        val keep = _hidden.value.filterTo(HashSet()) { key -> _now.value.any { it.key == key } } + one.key
        prefs.edit { putStringSet(HIDDEN, keep) }
        _hidden.value = keep
    }

    fun opened(one: Giveaway) { taking = one }

    /** The player is back from the store: is the game in the library now? */
    fun back() {
        val one = taking ?: return
        taking = null
        scope.launch {
            try {
                if (one.store == Giveaways.EPIC && app.epic.login.value?.expired == false) app.epic.refreshLibrary()
                if (one.store == Giveaways.GOG && app.gog.login.value?.expired == false) app.gog.refreshLibrary()
                // Tells who looks at the list.
                _now.update { it.toList() }
            } catch (e: EpicException) {
                Log.i("FreeGames", "library not read: ${e.reason}")
            } catch (e: GogException) {
                Log.i("FreeGames", "library not read: ${e.reason}")
            }
        }
    }

    /** Those to tell of, for the stores the player uses; each only once. */
    suspend fun news(): List<Giveaway> {
        val stores = buildSet {
            if (app.epic.login.value != null) add(Giveaways.EPIC)
            if (app.gog.login.value != null) add(Giveaways.GOG)
        }
        if (stores.isEmpty()) return emptyList()
        val all = fetch() ?: return emptyList()
        return Giveaways.news(all.filter { it.store in stores }, prefs.getStringSet(TOLD, null).orEmpty(), ::owned)
    }

    fun told(all: List<Giveaway>) {
        val keep = prefs.getStringSet(TOLD, null).orEmpty().filterTo(HashSet()) { key -> _now.value.any { it.key == key } } + all.map { it.key }
        prefs.edit { putStringSet(TOLD, keep) }
    }

    private fun get(url: String): String? = try {
        Http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (r.isSuccessful) r.body.source().run { if (request(MOST + 1)) null else readUtf8() } else null
        }
    } catch (e: IOException) {
        null
    }

    private companion object {
        const val EPIC = "https://store-site-backend-static.ak.epicgames.com/freeGamesPromotions"
        const val GOG = "https://sections.gog.com/v1/pages/2f"
        const val GOG_ASK = "locale=en-US&currency=USD"
        const val HIDDEN = "hidden"
        const val TOLD = "told"
        const val AGAIN_MS = 60 * 60_000L
        const val MOST = 4L shl 20
    }
}
