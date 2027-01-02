package io.github.prayasj.portkraken.sources

import java.io.File
import io.github.prayasj.portkraken.core.stats.SignedFixes
import io.github.prayasj.portkraken.core.stats.Redact
import io.github.prayasj.portkraken.core.stats.ChipGame
import io.github.prayasj.portkraken.core.stats.BugSent
import io.github.prayasj.portkraken.core.library.PlayRun
import app.amphora.sdk.AmphoraSdk
import android.net.Uri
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
import io.github.prayasj.portkraken.wand.WandTrainers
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

    private var games: Map<String, ChipGame>? = null
    private var asked = 0L

    /** What others with this chip found for [game]; asked for all games at once, so nobody learns which one is looked at. */
    suspend fun chipGame(game: PcGame): ChipGame? = withContext(Dispatchers.IO) {
        if (!there || chip().isEmpty()) return@withContext null
        if (games == null || System.currentTimeMillis() - asked > HOUR) {
            stats.read("chip?name=${Uri.encode(chip())}")?.let(Stats::chipGames)?.let { games = it; asked = System.currentTimeMillis() }
        }
        app.sharedSettings.ids(game).firstNotNullOfOrNull { games?.get(it) }
    }

    /** Whether others could know which game this is: by a store's number. */
    fun known(game: PcGame): Boolean = app.sharedSettings.ids(game).any { !it.startsWith("${FileSource.OWN.id}:") }

    fun saidFailed(game: PcGame): Boolean = prefs.getBoolean("$FAILED${game.key}", false)

    /** The player says [game] didn't work here. */
    suspend fun failed(game: PcGame): Boolean = withContext(Dispatchers.IO) {
        val report = reportOf(game, null) ?: return@withContext false
        stats.report(report).also { if (it) prefs.edit().putBoolean("$FAILED${game.key}", true).apply() }
    }

    /** What the player is called in the stores they are signed in to. */
    private fun names(): List<String> = app.run {
        listOfNotNull(steam.login.value?.accountName, gog.login.value?.name, epic.login.value?.name)
    }

    /** The end of the last game's log, with what could say who someone is taken out; empty when there is none. */
    suspend fun lastLog(): String = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@withContext ""
        val logs = AmphoraSdk.get(app).logs
        val last = logs.list().firstOrNull() ?: return@withContext ""
        // The trainer's own logs last, where the cut can't reach them.
        val trainer = WandTrainers.logs(app)
        Redact.of((logs.tail(last.id, 400) + trainer).joinToString("\n"), names()).takeLast(LOG_MOST).trim()
    }

    suspend fun problem(game: String, text: String, log: String): Boolean = withContext(Dispatchers.IO) {
        stats.bug(BugSent(BuildConfig.VERSION_NAME, device(), chip(), Build.VERSION.SDK_INT, game, Redact.of(text, names()), log))
    }

    /** Asks for new game fixes once a day; they are used from the next start on, and only when signed. */
    fun fetchFixes() {
        if (!there || BuildConfig.FIXES_KEY.isEmpty()) return
        scope.launch {
            val file = fixesFile(app)
            if (System.currentTimeMillis() - prefs.getLong(FIXES_ASKED, 0) < DAY) return@launch
            val answer = stats.read("fixes") ?: return@launch
            prefs.edit().putLong(FIXES_ASKED, System.currentTimeMillis()).apply()
            if (SignedFixes.read(answer, BuildConfig.FIXES_KEY) != null) file.writeText(answer)
        }
    }

    /** How [game] ran the last time that says something, or null while there is nothing to tell. */
    suspend fun report(game: PcGame): StatsReport? = withContext(Dispatchers.IO) {
        val last = app.windowsGames.report(game).runs.firstOrNull { it.seconds >= LEAST && it.fps > 0 }
        if (there && last != null) reportOf(game, last) else null
    }

    /** What is told of [game]: with [run], how it ran; without, that it didn't work. */
    private suspend fun reportOf(game: PcGame, run: PlayRun?): StatsReport? {
        val id = app.sharedSettings.ids(game).firstOrNull { !it.startsWith("${FileSource.OWN.id}:") } ?: return null
        val choices = app.windowsGames.choices(game)
        val memory = ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        return StatsReport(
            BuildConfig.VERSION_NAME, device(), chip(), Build.VERSION.SDK_INT, (memory.totalMem / 1e9).roundToInt(),
            SharedPcSettings.chip(DeviceGpu.renderer(app)) ?: 0, id, game.title.take(120),
            run?.size?.substringAfter('x', "")?.toIntOrNull() ?: 0, choices.limit, choices.details, choices.sharp, choices.generate,
            run?.fps ?: 0, run?.slowFps ?: 0, run?.heat ?: 0f, run?.seconds ?: 0, worked = run != null,
        )
    }

    suspend fun send(report: StatsReport): Boolean = withContext(Dispatchers.IO) { stats.report(report) }

    private fun device() = "${Build.MANUFACTURER} ${Build.MODEL}"

    private fun chip() = DeviceGpu.renderer(app).orEmpty()

    companion object {
        /** The server's signed fixes, as it sent them. */
        fun fixesFile(context: Context) = File(context.filesDir, "fixes.json")

        private const val FAILED = "failed:"
        private const val FIXES_ASKED = "fixes_asked"
        private const val HOUR = 60 * 60_000L
        private const val DAY = 24 * HOUR
        private const val LOG_MOST = 50_000
        private const val COUNTED = "counted"
        private const val INSTALL = "install"
        private const val PINGED = "pinged"
        /** Seconds played: enough to know how it runs. */
        private const val LEAST = 600L
    }
}
