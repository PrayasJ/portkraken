package io.github.prayasj.portkraken.sources

import io.github.prayasj.portkraken.core.stats.Stats
import io.github.prayasj.portkraken.BuildConfig
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.PcChoices
import io.github.prayasj.portkraken.core.library.PcResolution
import io.github.prayasj.portkraken.core.library.SharedPcSetting
import io.github.prayasj.portkraken.core.library.SharedPcSettings
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.data.DeviceGpu
import io.github.prayasj.portkraken.data.Http
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * What players found to work, from the list in this app's repository. A game whose picture settings the player left alone
 * starts with those for this kind of device. Sending goes through a page on GitHub that the player sees and sends themselves.
 */
class SharedSettings(private val app: PortKrakenApplication) {
    private val file = File(app.filesDir, "pc-shared.json")
    private val prefs = app.getSharedPreferences("shared-settings", Context.MODE_PRIVATE)
    private val _all = MutableStateFlow<List<SharedPcSetting>>(emptyList())
    val all: StateFlow<List<SharedPcSetting>> = _all.asStateFlow()
    private val _off = MutableStateFlow(prefs.all.keys.toSet())

    /** The games, by [PcGame.key], that go without. */
    val off: StateFlow<Set<String>> = _off.asStateFlow()

    /** The list here and what players' reports say, each asked for again once a day. */
    suspend fun refresh() {
        refreshList()
        addReported()
    }

    private suspend fun refreshList() = withContext(Dispatchers.IO) {
        try {
            if (_all.value.isEmpty() && file.isFile) SharedPcSettings.read(file.readText())?.let { _all.value = it }
            if (System.currentTimeMillis() - file.lastModified() < DAY) return@withContext
            Http.client.newCall(Request.Builder().url(URL).build()).execute().use { r ->
                if (!r.isSuccessful) return@use
                val text = r.body.source().run { if (request(MOST + 1)) null else readUtf8() } ?: return@use
                SharedPcSettings.read(text)?.let { _all.value = it; file.writeText(text) }
            }
        } catch (_: IOException) {
            // The copy goes on.
        }
    }

    private val ours = File(app.filesDir, "pc-shared-server.json")

    /** What players' reports say, for the games and chips the list above says nothing of. */
    private suspend fun addReported() = withContext(Dispatchers.IO) {
        if (!app.stats.there) return@withContext
        if (System.currentTimeMillis() - ours.lastModified() >= DAY) {
            Stats(BuildConfig.STATS_URL, Http.client).read("shared.json")?.let { if (SharedPcSettings.read(it) != null) ours.writeText(it) }
        }
        val reported = if (ours.isFile) SharedPcSettings.read(ours.readText()).orEmpty() else emptyList()
        val listed = _all.value.mapTo(HashSet()) { it.id to it.gpu }
        _all.value = _all.value + reported.filter { (it.id to it.gpu) !in listed }
    }

    /** By its own store's number, and the one it has on Steam. */
    internal fun ids(game: PcGame): List<String> = listOfNotNull(game.key, app.gameInfos.infos.value[game.key]?.steam?.takeIf { it != 0 }?.let { "steam:$it" })

    suspend fun found(game: PcGame): SharedPcSetting? = withContext(Dispatchers.IO) {
        SharedPcSettings.chip(DeviceGpu.renderer(app))?.let { SharedPcSettings.best(_all.value, ids(game), it) }
    }

    fun use(game: PcGame, on: Boolean) {
        prefs.edit { if (on) remove(game.key) else putBoolean(game.key, false) }
        _off.value = if (on) _off.value - game.key else _off.value + game.key
    }

    /** What [game] starts with: the player's own choices, or others' where the player made none. */
    suspend fun over(game: PcGame, mine: PcChoices, sizes: List<PcResolution>): PcChoices {
        if (game.key in _off.value || !SharedPcSettings.untouched(mine)) return mine
        refresh()
        return found(game)?.over(mine, sizes) ?: mine
    }

    /** The page where the player sends how [game] runs here; null while there is too little to say, or for a game no one else has. */
    suspend fun page(game: PcGame): Uri? = withContext(Dispatchers.IO) {
        val last = app.windowsGames.report(game).runs.firstOrNull { it.seconds >= LEAST && it.fps > 0 } ?: return@withContext null
        val id = ids(game).firstOrNull { !it.startsWith("${FileSource.OWN.id}:") } ?: return@withContext null
        val chip = SharedPcSettings.chip(DeviceGpu.renderer(app)) ?: return@withContext null
        val one = SharedPcSettings.of(id, game.title, chip, app.windowsGames.choices(game), SharedPcSettings.PcRun(last.size, last.fps))
        if (!one.fits) return@withContext null
        Uri.parse("https://github.com/PrayasJ/portkraken/issues/new").buildUpon()
            .appendQueryParameter("title", "Settings: ${game.title}").appendQueryParameter("body", "```json\n${SharedPcSettings.write(one)}\n```").build()
    }

    private companion object {
        const val URL = "https://raw.githubusercontent.com/PrayasJ/portkraken/portkraken/pc-shared.json"
        const val DAY = 24 * 60 * 60_000L
        const val MOST = 4L shl 20
        /** Seconds played: enough to know that it works. */
        const val LEAST = 600L
    }
}
