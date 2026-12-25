package io.github.prayasj.portkraken.sources

import android.content.Context
import android.content.Intent
import android.os.Build
import android.app.Activity
import app.amphora.sdk.AmphoraSdk
import app.amphora.sdk.engine.InstallPhase
import app.amphora.sdk.engine.RuntimeState
import app.amphora.sdk.engine.Support
import app.amphora.sdk.library.AddResult
import app.amphora.sdk.session.LaunchResult
import app.amphora.sdk.session.LaunchTarget
import com.winlator.WindowsEngine
import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.download.DownloadPlan
import io.github.prayasj.portkraken.core.download.PlannedFile
import io.github.prayasj.portkraken.core.library.WindowsPrograms
import io.github.prayasj.portkraken.core.sources.FileSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * The player's Windows games, installed whole from their Steam, GOG or Epic account and run by the
 * engine inside PortKraken. The games go through [GameDownloads] like any other file.
 *
 * There are two engines. Wine built for Android ([AmphoraSdk]) starts and runs games fastest, on
 * devices with a recent Adreno. The others get the translated one ([WindowsEngine]), which also stays
 * as the second try for a game the first can't run. Either is fetched with the first game.
 */
class WindowsGames(private val app: PortKrakenApplication) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val prefs = app.getSharedPreferences("windows_games", Context.MODE_PRIVATE)

    /** An installed (or downloading) game: its folder and the program the player chose or the store named. */
    data class Installed(val dir: File, val told: String, val chosen: String?)

    private val _games = MutableStateFlow(prefs.all.mapNotNull { (key, v) -> (v as? String)?.let(::read)?.let { key to it } }.toMap())
    val games: StateFlow<Map<String, Installed>> = _games.asStateFlow()

    sealed interface Plan {
        data object Asking : Plan
        data class Ready(val bytes: Long, internal val plan: DownloadPlan, internal val dir: File, internal val told: String, internal val record: () -> Unit) : Plan
        data class Error(val message: Int) : Plan
    }

    private val _plans = MutableStateFlow<Map<String, Plan>>(emptyMap())
    /** What the store said about a game's files, by [PcGame.key]. */
    val plans: StateFlow<Map<String, Plan>> = _plans.asStateFlow()

    enum class Engine { MISSING, GETTING, UNPACKING, READY, FAILED }

    /** Wine for Android, where this device can run it; asked once, as the graphics chip has to be looked at. */
    private val _native = MutableStateFlow(if (prefs.getBoolean(NATIVE, false)) sdk() else null)
    val native: Boolean get() = _native.value != null

    private fun sdk(): AmphoraSdk? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) AmphoraSdk.get(app) else null

    private val _old = MutableStateFlow(if (WindowsEngine.isInstalled(app)) Engine.READY else Engine.MISSING)

    /** True when a game may be tried with the translated engine instead. */
    val hasOther: Boolean get() = native && _old.value == Engine.READY

    /** Windows is set up, or couldn't be ahead of time: then the first game does it. */
    private val _warm = MutableStateFlow(false)

    @OptIn(ExperimentalCoroutinesApi::class)
    val engine: StateFlow<Engine> = _native.flatMapLatest { sdk ->
        sdk?.runtime?.state?.combine(_warm) { state, warm ->
            when (state) {
                is RuntimeState.Ready -> if (warm) Engine.READY else Engine.UNPACKING
                is RuntimeState.Working -> if (state.phase == InstallPhase.Downloading) Engine.GETTING else Engine.UNPACKING
                is RuntimeState.Failed -> Engine.FAILED
                else -> Engine.MISSING
            }
        } ?: _old
    }.stateIn(scope, SharingStarted.Eagerly, _old.value)

    /** How much of the engine is here while it is [Engine.GETTING] or [Engine.UNPACKING], from 0 to 1. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val enginePart: StateFlow<Float> = _native.flatMapLatest { sdk ->
        sdk?.runtime?.state?.map { (it as? RuntimeState.Working)?.fraction ?: 0f } ?: flowOf(0f)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), 0f)

    val engineBytes: Long get() = _native.value?.runtime?.artifact?.size ?: BuildConfig.WINDOWS_PACK_BYTES

    init {
        if (!prefs.contains(NATIVE)) scope.launch {
            val sdk = sdk()
            val fits = sdk != null && runCatching { sdk.device().support !is Support.Unsupported }.getOrDefault(false)
            prefs.edit().putBoolean(NATIVE, fits).apply()
            if (fits) _native.value = sdk
        }
        scope.launch {
            _native.filterNotNull().first().let { sdk ->
                sdk.runtime.state.collect { state ->
                    if (state !is RuntimeState.Ready) return@collect
                    try {
                        sdk.prefixes.warm(state.runtime)
                    } catch (e: java.io.IOException) {
                        android.util.Log.w("WindowsGames", "Windows was not set up ahead", e)
                    }
                    _warm.value = true
                }
            }
        }
        // The pack arrived, now or while PortKraken was closed.
        scope.launch {
            app.gameDownloads.items.collect { items ->
                if (items[ENGINE_KEY]?.status == GameDownloads.Status.Done && _old.value != Engine.UNPACKING) unpack()
            }
        }
    }

    fun jobKey(game: PcGame) = "$PREFIX${game.key}"

    /** Asks the store for a game's files, to show its size before installing it. */
    fun ask(game: PcGame) {
        val now = _plans.value[game.key]
        if (now is Plan.Asking || now is Plan.Ready) return
        _plans.update { it + (game.key to Plan.Asking) }
        scope.launch {
            val answer = runCatching { plan(game) }.getOrElse { Plan.Error(app.storePlans.message(it)) }
            if (answer is Plan.Ready) app.gameInfos.sized(game, answer.bytes)
            _plans.update { it + (game.key to answer) }
        }
    }

    private suspend fun plan(game: PcGame): Plan.Ready {
        val key = jobKey(game)
        return when (game.source) {
            FileSource.STEAM -> app.steamDownloads.planGame(key, game.title, game.id.toInt(), "en")
                .let { ready(it.plan, it.installdir, it.launchExe) }
            FileSource.GOG -> app.gogDownloads.planGame(key, game.title, game.id, "en")
                .let { ready(it.plan, it.installDirectory, "") }
            else -> app.epicDownloads.planGame(key, game.id, "en").let { p ->
                ready(p.plan, p.folderName, p.launchExe) { app.epicDownloads.keep(p, app.gameDownloads.items.value.values.map { it.plan }) }
            }
        }
    }

    private fun ready(plan: DownloadPlan, folder: String, told: String, record: () -> Unit = {}): Plan.Ready {
        // The store chose the folder's name: one plain name, whatever it says. The id keeps two games apart.
        val name = io.github.prayasj.portkraken.core.epic.EpicContent.folderName(folder.replace("..", " ")).ifEmpty { "game" }.take(60)
        val dir = File(root(), "$name (${plan.key.substringAfterLast(':').filter { it.isLetterOrDigit() }.take(12)})")
        return Plan.Ready(plan.totalBytes ?: 0, plan, dir, told, record)
    }

    /**
     * In the app's own storage: the same disk, without Android's shared storage in between. That one
     * is slower, and its service can crash under what Windows does, closing every app that uses it.
     */
    private fun root() = File(app.filesDir, "windows-games")

    /** Installs a game [ask]ed for, and the engine when it isn't here yet. */
    fun install(game: PcGame) {
        val ready = _plans.value[game.key] as? Plan.Ready ?: return
        save(game.key, Installed(ready.dir, ready.told, null))
        ready.record()
        app.gameDownloads.start(ready.plan, GameDownloads.Target.Dir(ready.dir.path))
        getEngine()
    }

    fun delete(game: PcGame) {
        val dir = _games.value[game.key]?.dir
        app.gameDownloads.cancel(jobKey(game))
        _games.update { it - game.key }
        prefs.edit().remove(game.key).apply()
        if (dir != null && dir.parentFile == root()) scope.launch { dir.deleteRecursively() }
    }

    val canGetEngine: Boolean get() = native || BuildConfig.WINDOWS_PACK_URL.isNotEmpty()

    fun getEngine() {
        _native.value?.let { sdk ->
            if (sdk.runtime.current == null) sdk.runtime.install()
            return
        }
        if (_old.value == Engine.READY || _old.value == Engine.UNPACKING || !canGetEngine) return
        val status = app.gameDownloads.items.value[ENGINE_KEY]?.status
        if (status is GameDownloads.Status.Running || status == GameDownloads.Status.Queued) return
        _old.value = Engine.MISSING
        val file = PlannedFile(PACK, BuildConfig.WINDOWS_PACK_BYTES, BuildConfig.WINDOWS_PACK_SHA1, BuildConfig.WINDOWS_PACK_URL)
        val plan = DownloadPlan(ENGINE_KEY, ENGINE_SOURCE, app.getString(io.github.prayasj.portkraken.R.string.pc_engine), listOf(file))
        // Room for the pack, its files and the Windows system made from them.
        app.gameDownloads.start(plan, GameDownloads.Target.Dir(app.cacheDir.path), spaceFactor = 5)
    }

    private fun unpack() {
        _old.value = Engine.UNPACKING
        val pack = File(app.cacheDir, PACK)
        val ok = runCatching { WindowsEngine.unpack(app, pack) && WindowsEngine.install(app) }.getOrDefault(false)
        pack.delete()
        app.gameDownloads.clear(ENGINE_KEY)
        _old.value = if (ok) Engine.READY else Engine.FAILED
    }

    /** The programs that may start an installed game, the likeliest first. */
    suspend fun programs(game: PcGame): List<String> = withContext(Dispatchers.IO) {
        val here = _games.value[game.key] ?: return@withContext emptyList()
        val files = here.dir.walkTopDown().maxDepth(8).filter { it.isFile && it.name.endsWith(".exe", ignoreCase = true) }
            .associate { it.relativeTo(here.dir).path to it.length() }
        // What it really takes up, once all of it is here.
        val download = app.gameDownloads.items.value[jobKey(game)]?.status
        if (download == null || download == GameDownloads.Status.Done) {
            app.gameInfos.sized(game, here.dir.walkTopDown().filter { it.isFile }.sumOf { it.length() })
        }
        val info = here.dir.listFiles { f -> f.name.startsWith("goggame-") && f.name.endsWith(".info") }.orEmpty().firstOrNull()
        val told = here.told.ifEmpty { info?.let { WindowsPrograms.fromGogInfo(it.readText()) }.orEmpty() }
        val found = WindowsPrograms.candidates(files, game.title, told)
        listOfNotNull(here.chosen?.takeIf { it in files }).plus(found).distinct()
    }

    fun choose(game: PcGame, program: String) {
        _games.value[game.key]?.let { save(game.key, it.copy(chosen = program)) }
    }

    /** Opens the game with Wine for Android, or the translated engine where that isn't there or [other] is asked for. */
    suspend fun play(activity: Activity, game: PcGame, program: String, other: Boolean = false): Boolean {
        val dir = _games.value[game.key]?.dir ?: return false
        val sdk = _native.value?.takeIf { !other } ?: return playTranslated(activity, game, program)
        val exe = File(dir, program)
        val entry = when (val added = sdk.library.add(exe, dir)) {
            is AddResult.Added -> added.game.also { sdk.library.rename(it.id, game.title) }.copy(title = game.title)
            is AddResult.AlreadyAdded -> added.game
            else -> return false
        }
        return when (sdk.sessions.launch(LaunchTarget.Play(entry), hostActivity = activity, launchStartedAt = System.currentTimeMillis())) {
            is LaunchResult.Started, is LaunchResult.Busy -> true
            else -> false
        }
    }

    private suspend fun playTranslated(context: Context, game: PcGame, program: String): Boolean = withContext(Dispatchers.IO) {
        val dir = _games.value[game.key]?.dir ?: return@withContext false
        val intent: Intent = runCatching { WindowsEngine.launchIntent(app, game.title, dir, File(dir, program)) }.getOrNull() ?: return@withContext false
        withContext(Dispatchers.Main) { runCatching { context.startActivity(intent) }.isSuccess }
    }

    private fun save(key: String, game: Installed) {
        _games.update { it + (key to game) }
        prefs.edit().putString(key, JSONObject().put("dir", game.dir.path).put("told", game.told).put("chosen", game.chosen).toString()).apply()
    }

    private fun read(text: String?): Installed? = runCatching {
        val o = JSONObject(text!!)
        Installed(File(o.getString("dir")), o.optString("told"), o.optString("chosen").ifEmpty { null })
    }.getOrNull()

    companion object {
        private const val PREFIX = "windows/"
        private const val NATIVE = "native"
        private const val PACK = "windows-engine.tar"
        const val ENGINE_KEY = "windows-engine/pack"
        const val ENGINE_SOURCE = "engine"
    }
}
