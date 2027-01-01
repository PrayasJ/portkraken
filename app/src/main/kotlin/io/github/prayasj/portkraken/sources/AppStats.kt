package io.github.prayasj.portkraken.sources

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.core.library.SharedPcSettings
import io.github.prayasj.portkraken.core.stats.Stats
import io.github.prayasj.portkraken.core.stats.StatsPing
import io.github.prayasj.portkraken.core.stats.StatsReport
import io.github.prayasj.portkraken.data.DeviceGpu
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

/**
 * What is counted and sent, see `stats/`. The install is only counted once the player agreed; a game's report is sent
 * only when they press the button for it.
 */
class AppStats(private val app: PortKrakenApplication) {
    private val stats = Stats(BuildConfig.STATS_URL, OkHttpClient())
    private val prefs = app.getSharedPreferences("stats", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Whether this build has somewhere to send to. */
    val there: Boolean get() = stats.there

    private val _counted = MutableStateFlow(if (prefs.contains(COUNTED)) prefs.getBoolean(COUNTED, false) else null)

    /** Whether the player lets the install be counted; null until they were asked. */
    val counted: StateFlow<Boolean?> = _counted.asStateFlow()

    fun count(yes: Boolean) {
        prefs.edit().putBoolean(COUNTED, yes).apply()
        _counted.value = yes
        ping()
    }

    /** Once for each version. */
    fun ping() {
        if (!there || _counted.value != true) return
        scope.launch {
            if (prefs.getString(PINGED, null) == BuildConfig.VERSION_NAME) return@launch
            val install = prefs.getString(INSTALL, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(INSTALL, it).apply() }
            if (stats.ping(StatsPing(install, BuildConfig.VERSION_NAME, device(), chip(), Build.VERSION.SDK_INT))) {
                prefs.edit().putString(PINGED, BuildConfig.VERSION_NAME).apply()
            }
        }
    }

    /** How [game] ran the last time that says something, or null while there is nothing to tell. */
    suspend fun report(game: PcGame): StatsReport? = withContext(Dispatchers.IO) {
        if (!there) return@withContext null
        val last = app.windowsGames.report(game).runs.firstOrNull { it.seconds >= LEAST && it.fps > 0 } ?: return@withContext null
        val id = app.sharedSettings.ids(game).firstOrNull { !it.startsWith("${FileSource.OWN.id}:") } ?: return@withContext null
        val choices = app.windowsGames.choices(game)
        val memory = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        StatsReport(
            BuildConfig.VERSION_NAME, device(), chip(), Build.VERSION.SDK_INT, (memory.totalMem / 1e9).roundToInt(),
            SharedPcSettings.chip(DeviceGpu.renderer(app)) ?: 0, id, game.title.take(120),
            last.size.substringAfter('x', "").toIntOrNull() ?: 0, choices.limit, choices.details, choices.sharp, choices.generate,
            last.fps, last.slowFps, last.heat, last.seconds,
        )
    }

    suspend fun send(report: StatsReport): Boolean = withContext(Dispatchers.IO) { stats.report(report) }

    private fun device() = "${Build.MANUFACTURER} ${Build.MODEL}"

    private fun chip() = DeviceGpu.renderer(app).orEmpty()

    private companion object {
        const val COUNTED = "counted"
        const val INSTALL = "install"
        const val PINGED = "pinged"
        /** Seconds played: enough to know how it runs. */
        const val LEAST = 600L
    }
}
