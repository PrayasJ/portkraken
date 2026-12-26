package io.github.prayasj.portkraken.sources

import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import okhttp3.OkHttpClient
import android.widget.Toast
import android.util.Log
import android.net.ConnectivityManager
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.library.PcPartList
import io.github.prayasj.portkraken.core.library.PcParts
import io.github.prayasj.portkraken.core.library.PcNeeds
import io.github.prayasj.portkraken.core.library.PcOutlook
import io.github.prayasj.portkraken.core.library.PcAntiCheat
import io.github.prayasj.portkraken.core.library.PcTrouble
import io.github.prayasj.portkraken.core.library.SteamCore
import io.github.prayasj.portkraken.core.library.SteamCoreList
import io.github.prayasj.portkraken.core.library.UnrealDetails
import io.github.prayasj.portkraken.core.library.PcRun
import io.github.prayasj.portkraken.core.library.PcChoices
import app.amphora.sdk.session.SessionState
import app.amphora.sdk.session.SessionProgress
import app.amphora.sdk.session.SessionProblem
import java.io.IOException
import android.content.SharedPreferences
import android.content.Context
import android.os.Build
import android.app.Activity
import app.amphora.sdk.AmphoraSdk
import app.amphora.sdk.engine.InstallPhase
import app.amphora.sdk.engine.RuntimeState
import app.amphora.sdk.engine.Support as ChipSupport
import app.amphora.sdk.library.AddResult
import app.amphora.sdk.library.Game
import app.amphora.sdk.session.LaunchResult
import app.amphora.sdk.session.LaunchTarget
import app.amphora.sdk.settings.SettingsCatalog
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.PcResolution
import io.github.prayasj.portkraken.core.download.DownloadPlan
import io.github.prayasj.portkraken.core.library.PcSetting
import io.github.prayasj.portkraken.core.library.WindowsFolder
import io.github.prayasj.portkraken.core.library.PcSettings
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
 * The engine is Wine built for Android ([AmphoraSdk]), fetched with the first game. It needs Android 12
 * and a recent Adreno; elsewhere [support] says so before anything is downloaded.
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

    /** Whether this device can run Windows games. [UNKNOWN] until its graphics chip was looked at, once. */
    enum class Support { UNKNOWN, YES, OLD_ANDROID, OTHER_CHIP }

    /** Wine for Android, where this device can run it. */
    private val _native = MutableStateFlow(if (prefs.getBoolean(NATIVE, false)) sdk() else null)
    private val _support = MutableStateFlow(
        when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.S -> Support.OLD_ANDROID
            _native.value != null -> Support.YES
            else -> Support.UNKNOWN
        },
    )
    val support: StateFlow<Support> = _support.asStateFlow()

    private fun sdk(): AmphoraSdk? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) AmphoraSdk.get(app) else null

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
        } ?: flowOf(Engine.MISSING)
    }.stateIn(scope, SharingStarted.Eagerly, Engine.MISSING)

    /** How much of the engine is here while it is [Engine.GETTING] or [Engine.UNPACKING], from 0 to 1. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val enginePart: StateFlow<Float> = _native.flatMapLatest { sdk ->
        sdk?.runtime?.state?.map { (it as? RuntimeState.Working)?.fraction ?: 0f } ?: flowOf(0f)
    }.stateIn(scope, SharingStarted.WhileSubscribed(5000), 0f)

    val engineBytes: Long get() = _native.value?.runtime?.artifact?.size ?: 0

    init {
        // Asked again at each start while the answer is no: an Android update may bring what is missing.
        if (_support.value == Support.UNKNOWN) scope.launch {
            val sdk = sdk()
            val fits = sdk != null && runCatching { sdk.device().support !is ChipSupport.Unsupported }.getOrDefault(false)
            prefs.edit().putBoolean(NATIVE, fits).apply()
            if (fits) _native.value = sdk
            _support.value = if (fits) Support.YES else Support.OTHER_CHIP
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

    fun delete(game: PcGame) = delete(jobKey(game))

    /** Deletes the game a download [job] belongs to, with everything in its folder. */
    fun delete(job: String) {
        val key = job.removePrefix(PREFIX)
        val dir = _games.value[key]?.dir
        app.gameDownloads.cancel(job)
        _games.update { it - key }
        prefs.edit().remove(key).apply()
        mine.edit().remove(key).remove("$ENTRY$key").remove("$NEEDS$key").remove("$NET_ASKED$key").remove("$BESIDE$key").apply()
        _read.update { it - key }
        _troubles.update { it - key }
        scope.launch {
            if (dir != null && dir.parentFile == root()) dir.deleteRecursively()
            fetching.withLock { parts.tidy(_games.value.keys.flatMapTo(HashSet()) { wanted(it, listed(it, app.gameInfos.infos.value[it]?.steam ?: 0), true) }) }
            if (_games.value.keys.none { it.startsWith("${FileSource.STEAM.id}:") }) fetching.withLock { app.steam.coreDir.deleteRecursively() }
        }
    }

    val canGetEngine: Boolean get() = _native.value != null

    fun getEngine() {
        _native.value?.let { sdk -> if (sdk.runtime.current == null) sdk.runtime.install() }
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
        val better = found.firstOrNull()?.let { needs(game)?.takeIf { choices(game).fix }?.instead(it, files.keys) }
        listOfNotNull(here.chosen?.takeIf { it in files }, better).plus(found).distinct()
    }

    fun choose(game: PcGame, program: String) {
        _games.value[game.key]?.let { save(game.key, it.copy(chosen = program)) }
    }

    private val known: PcSettings by lazy {
        listOf("pc-settings.json", "pc-settings-gamenative.json", "pc-settings-own.json").map { name ->
            runCatching { app.assets.open(name).bufferedReader().use { PcSettings.parse(it.readText()) } }.getOrDefault(PcSettings())
        }.reduce(PcSettings::plus)
    }

    private val mine = app.getSharedPreferences("pc-choices", Context.MODE_PRIVATE)

    /** What the player set for [game]. */
    fun choices(game: PcGame): PcChoices {
        val kept = PcChoices.read(mine.getString(game.key, null))
        // Picked in the menu while it ran.
        val file = File(app.filesDir, "pc-picture/${mine.getString("$ENTRY${game.key}", null) ?: return kept}")
        val note = try { file.takeIf(File::isFile)?.readText() } catch (_: IOException) { null } ?: return kept
        return kept.with(note).also { choose(game, it); file.delete() }
    }

    /** Whether [game] is made with Unreal Engine 4 or 5, whose details can be turned down. */
    suspend fun unreal(game: PcGame): Boolean = withContext(Dispatchers.IO) { _games.value[game.key]?.dir?.let(UnrealDetails::project) != null }

    /** Has a game made with Unreal Engine draw as much as chosen, or as much as it managed the last time. */
    private suspend fun details(entry: Game, dir: File, chosen: Int, told: SharedPreferences) = withContext(Dispatchers.IO) {
        val project = UnrealDetails.project(dir) ?: return@withContext
        val before = told.getInt("$DETAILS${entry.id}", UnrealDetails.FULL)
        val level = if (chosen != UnrealDetails.AUTO) chosen else {
            val speeds = try { File(app.filesDir, "pc-speed/${entry.id}").takeIf(File::isFile)?.readText() } catch (_: IOException) { null }
            UnrealDetails.next(before, PcResolution.parse(told.getString(entry.id, null))?.let { PcResolution.speeds(speeds)[it] })
        }
        try {
            UnrealDetails.apply(_native.value?.sessions?.windowsFolder(entry) ?: return@withContext, project, level)
            told.edit().putInt("$DETAILS${entry.id}", level).apply()
        } catch (e: IOException) {
            Log.w("WindowsGames", "the game's details stay as they were", e)
        }
    }

    fun choose(game: PcGame, choices: PcChoices) {
        mine.edit().apply { if (choices == PcChoices()) remove(game.key) else putString(game.key, choices.write()) }.apply()
    }

    /** Back to what the app would choose, the program included, and nothing learned from earlier starts. */
    fun reset(game: PcGame) {
        mine.getString("$ENTRY${game.key}", null)?.let { id ->
            app.getSharedPreferences("pc-size", Context.MODE_PRIVATE).edit().remove(id).remove("bars:$id").remove("$DETAILS$id").apply()
            File(app.filesDir, "pc-speed/$id").delete()
            File(app.filesDir, "pc-picture/$id").delete()
        }
        choose(game, PcChoices())
        _games.value[game.key]?.let { save(game.key, it.copy(chosen = null)) }
    }

    /** The picture sizes [game] can have on this screen, and the one its next start gets when the player chose none. */
    suspend fun sizes(activity: Activity, game: PcGame): Pair<List<PcResolution>, PcResolution> {
        val all = sizes(activity)
        val id = mine.getString("$ENTRY${game.key}", null) ?: return all to all.first()
        return all to withContext(Dispatchers.IO) { sizeFor(id, all, app.getSharedPreferences("pc-size", Context.MODE_PRIVATE)) }
    }

    /** The size [game] last started at. */
    fun lastSize(game: PcGame): String? =
        mine.getString("$ENTRY${game.key}", null)?.let { app.getSharedPreferences("pc-size", Context.MODE_PRIVATE).getString(it, null) }

    private val _troubles = MutableStateFlow<Map<String, PcTrouble>>(emptyMap())

    /** What went wrong with the last start of a game, by [PcGame.key], until it is started again. */
    val troubles: StateFlow<Map<String, PcTrouble>> = _troubles.asStateFlow()
    private var judged: String? = null

    fun forget(game: PcGame) = _troubles.update { it - game.key }

    /** Looks at how [game] ended, while its page is open. */
    suspend fun watch(game: PcGame) {
        val sdk = _native.value ?: return
        sdk.sessions.state.collect { state ->
            val ended = (state as? SessionState.Idle)?.last ?: return@collect
            if (ended.id == judged || ended.gameId == null || ended.gameId != mine.getString("$ENTRY${game.key}", null)) return@collect
            judged = ended.id
            val beside = if (mine.getBoolean("$BESIDE${game.key}", false)) withContext(Dispatchers.IO) { steam.forgetNote(); steam.said() } else null
            // Long enough to be more than a title screen.
            if (ended.progress == SessionProgress.Picture && ended.seconds >= 180) mine.edit().putBoolean("$RAN${game.key}", true).apply()
            val trouble = PcTrouble.of(
                PcRun(
                    window = ended.progress != SessionProgress.Starting,
                    picture = ended.progress == SessionProgress.Picture || ended.progress == SessionProgress.Frozen,
                    frozen = ended.progress == SessionProgress.Frozen,
                    byPlayer = ended.byPlayer,
                    seconds = ended.seconds,
                    steam = ended.progress != SessionProgress.Picture && !ended.byPlayer && asksForSteam(game),
                    beside = beside,
                    cause = when (ended.problem) {
                        SessionProblem.OutOfMemory -> PcRun.Cause.MEMORY
                        SessionProblem.VulkanFailed -> PcRun.Cause.GRAPHICS
                        SessionProblem.NativeCrash, SessionProblem.Anr, SessionProblem.AppCrash -> PcRun.Cause.CRASH
                        SessionProblem.MissingDll -> PcRun.Cause.LIBRARY
                        SessionProblem.MissingMono -> PcRun.Cause.NET
                        null -> null
                    },
                ),
            )
            // Something it started is made for .NET: it is there at the next start.
            if (trouble == PcTrouble.NET) mine.edit().putBoolean("$NET_ASKED${game.key}", true).apply()
            if (trouble != null) _troubles.update { it + (game.key to trouble) }
        }
    }

    private suspend fun asksForSteam(game: PcGame): Boolean {
        val dir = _games.value[game.key]?.dir ?: return false
        val programs = programs(game)
        val program = programs.firstOrNull() ?: return false
        return withContext(Dispatchers.IO) {
            try {
                (listOf(program) + WindowsPrograms.behind(program, programs)).any { File(dir, it).inputStream().use(WindowsPrograms::asksForSteam) }
            } catch (_: IOException) {
                false
            }
        }
    }

    /** What [game] is known to need: by its number in its own store, else by the one it has on Steam. */
    fun needs(game: PcGame): PcSetting? = listed(game)?.takeIf { it.helps }

    private fun listed(game: PcGame): PcSetting? {
        return listed(game.key, steamNumber(game))
    }

    private fun listed(key: String, steam: Int): PcSetting? = known.of(listOfNotNull(key, if (steam != 0) "steam:$steam" else null))

    private fun steamNumber(game: PcGame): Int =
        if (game.source == FileSource.STEAM) game.id.toIntOrNull() ?: 0 else app.gameInfos.infos.value[game.key]?.steam ?: 0

    private val _read = MutableStateFlow<Map<String, PcNeeds>>(emptyMap())

    /** What the installed games need of Windows, read from their files, by [PcGame.key]. */
    val read: StateFlow<Map<String, PcNeeds>> = _read.asStateFlow()

    /** Reads what an installed [game] needs, from the program that starts it. */
    private suspend fun look(game: PcGame): PcNeeds? {
        val dir = _games.value[game.key]?.dir ?: return null
        val download = app.gameDownloads.items.value[jobKey(game)]?.status
        if (download != null && download != GameDownloads.Status.Done) return null
        val programs = programs(game)
        val first = programs.firstOrNull() ?: return null
        return withContext(Dispatchers.IO) {
            // Unreal's program at the top only starts the real one.
            val real = programs.filter { it != first && it.endsWith("-Shipping.exe", ignoreCase = true) }
            val windows = _native.value?.runtime?.current?.dir?.let { File(it, "lib/wine") }?.listFiles().orEmpty().filter { it.isDirectory }
                .flatMapTo(HashSet()) { folder -> folder.walkTopDown().filter { it.name.endsWith(".dll") }.map { it.nameWithoutExtension.lowercase() } }
            val found = PcNeeds.of(dir, (listOf(first) + real).map { File(dir, it) }, parts.names, windows)
            _read.update { it + (game.key to found) }
            mine.edit().putStringSet("$NEEDS${game.key}", found.parts).apply()
            found
        }
    }

    /** The parts to get for a game: what is [known] of it, and with [all] what its files say. .NET always counts, as nothing starts without it. */
    private fun wanted(key: String, known: PcSetting?, all: Boolean): List<String> {
        val read = mine.getStringSet("$NEEDS$key", null).orEmpty()
        val listed = known?.install.orEmpty()
        val more = if (all) read.filter { it.substringBeforeLast('_') !in listed } else read.filter { it == PcNeeds.NET }
        val asked = if (mine.getBoolean("$NET_ASKED$key", false)) listOf(PcNeeds.NET) else emptyList()
        return (listed + more + asked).distinct()
    }

    /** Libraries that aren't Wine's, fetched from their makers when the first game needs them. */
    private val parts: PcParts by lazy {
        val list = runCatching { app.assets.open("pc-parts.json").bufferedReader().use { PcPartList.parse(it.readText()) } }.getOrDefault(PcPartList())
        PcParts(list, File(app.filesDir, "pc-parts"), File(app.cacheDir, "pc-parts"), OkHttpClient())
    }
    private val fetching = Mutex()
    private val _fetched = MutableStateFlow<Float?>(null)

    /** How far the libraries for the game that is starting are, from 0 to 1. */
    val fetched: StateFlow<Float?> = _fetched.asStateFlow()

    /** Gets the libraries that are [wanted]. False when some are missing; it is started anyway then. */
    private suspend fun fetch(wanted: List<String>): Boolean {
        if (withContext(Dispatchers.IO) { parts.bytes(wanted) } == 0L) return true
        return fetch { progress, stop -> parts.get(wanted, progress, stop) }
    }

    private suspend fun fetch(get: ((Float) -> Unit, () -> Boolean) -> Unit): Boolean {
        val network = app.getSystemService(ConnectivityManager::class.java)
        if (app.downloadGate.rules.value.wifiOnly && network?.isActiveNetworkMetered != false) return false
        return fetching.withLock {
            _fetched.value = 0f
            try {
                withContext(Dispatchers.IO) {
                    val job = coroutineContext.job
                    get({ _fetched.value = it }, { !job.isActive })
                }
                true
            } catch (e: IOException) {
                currentCoroutineContext().ensureActive()
                Log.w("WindowsGames", "libraries not fetched", e)
                false
            } finally {
                _fetched.value = null
            }
        }
    }

    /** The files of Steam that some games only start beside, from Valve when the first of them needs them. */
    private val steam: SteamCore by lazy {
        val list = runCatching { app.assets.open("pc-steam.json").bufferedReader().use { SteamCoreList.parse(it.readText()) } }.getOrDefault(SteamCoreList())
        SteamCore(list, app.steam.coreDir, OkHttpClient())
    }

    /** Whether Steam can run beside [game]: one from the player's own Steam account. */
    fun canHaveSteam(game: PcGame): Boolean = game.source == FileSource.STEAM

    /** Whether it does at the next start. Never by itself for a game with anti-cheat, whose servers may take us for something else. */
    suspend fun hasSteam(game: PcGame, choices: PcChoices = choices(game)): Boolean = canHaveSteam(game) && when (choices.steam) {
        PcChoices.STEAM_ON -> true
        PcChoices.STEAM_OFF -> false
        else -> guarded.of(steamNumber(game), game.title).isEmpty() && asksForSteam(game)
    }

    /** Gets Steam ready to run beside [game]: the program that starts it then, or null when it has to start alone. */
    private suspend fun beside(game: PcGame): File? {
        val signIn = withContext(Dispatchers.IO) { app.steam.forGames() } ?: return null
        val number = game.id.toIntOrNull() ?: return null
        if (!withContext(Dispatchers.IO) { steam.ready } && !fetch(steam::get)) return null
        return withContext(Dispatchers.IO) {
            try {
                steam.leaveNote(app.assets.open("steam/helper.exe").use { it.readBytes() }, signIn, number)
            } catch (e: IOException) {
                Log.w("WindowsGames", "Steam isn't ready", e)
                steam.forgetNote()
                null
            }
        }
    }

    private val guarded: PcAntiCheat by lazy {
        runCatching { app.assets.open("pc-anticheat.json").bufferedReader().use { PcAntiCheat.parse(it.readText()) } }.getOrDefault(PcAntiCheat())
    }

    /** What can be said ahead about [game] running here; null when nothing is known. */
    suspend fun outlook(game: PcGame): PcOutlook? = withContext(Dispatchers.IO) {
        val known = listed(game)
        val read = look(game)
        PcOutlook.of(mine.getBoolean("$RAN${game.key}", false), guarded.of(steamNumber(game), game.title), known, parts.bytes(wanted(game.key, known, choices(game).fix)), read)
    }

    /** Has the engine do ahead what a game's start would wait for, while its page is open. */
    suspend fun getReady() { _native.value?.sessions?.getReady() }

    /** The page was left without starting the game. */
    fun standDown() { _native.value?.sessions?.standDown() }

    /** Opens the game. */
    suspend fun play(activity: Activity, game: PcGame, program: String): Boolean {
        val dir = _games.value[game.key]?.dir ?: return false
        val sdk = _native.value ?: return false
        // One is still running, only its screen is gone: back to it, and nothing of its Windows folder is touched.
        if (sdk.sessions.resume()) return true
        val exe = File(dir, program)
        val entry = when (val added = sdk.library.add(exe, dir)) {
            is AddResult.Added -> added.game.also { sdk.library.rename(it.id, game.title) }.copy(title = game.title)
            is AddResult.AlreadyAdded -> added.game
            else -> return false
        }
        forget(game)
        mine.edit().putString("$ENTRY${game.key}", entry.id).apply()
        val choices = choices(game)
        val needs = needs(game)?.takeIf { choices.fix }
        look(game)
        val wanted = wanted(game.key, needs, choices.fix)
        if (!fetch(wanted)) Toast.makeText(app, R.string.pcp_missing, Toast.LENGTH_LONG).show()
        val here = withContext(Dispatchers.IO) {
            val here = wanted.filter(parts::has)
            // Also without any: what an earlier start put in may have to go again.
            val linked = mine.getStringSet("$LINKED${entry.id}", null).orEmpty()
            if (needs?.writes != true && here.isEmpty() && linked.isEmpty()) return@withContext here
            try {
                val windows = sdk.sessions.windowsFolder(entry) ?: return@withContext emptyList()
                if (needs != null) WindowsFolder(windows, dir).apply(needs)
                if (PcNeeds.NET in here) WindowsFolder(windows, dir).apply(NET_THERE)
                if (PcNeeds.PHYSX in here) WindowsFolder(windows, dir).apply(PHYSX_THERE)
                parts.link(windows, here)
                mine.edit().putStringSet("$LINKED${entry.id}", here.toSet()).apply()
                here
            } catch (e: IOException) {
                // The game may still run without.
                Log.w("WindowsGames", "the Windows folder isn't as wanted", e)
                emptyList()
            }
        }
        val helper = if (hasSteam(game, choices)) beside(game) else null
        mine.edit().putBoolean("$BESIDE${game.key}", helper != null).apply()
        val dlls = PcSetting(dlls = parts.orders(here) + needs?.dlls.orEmpty()).dllLine
        sdk.settings.setGame(entry, "wine.sync", needs?.sync?.ifEmpty { null })
        sdk.settings.setGame(entry, SettingsCatalog.ENV, listOfNotNull(
            needs?.envLines(Runtime.getRuntime().availableProcessors())?.ifEmpty { null },
            // The engine would put its own bridge to a Steam for Linux in the place of Valve's files.
            if (helper != null) "PROTON_DISABLE_LSTEAMCLIENT=1" else null,
        ).joinToString("\n").ifEmpty { null })
        sdk.settings.setGame(entry, SettingsCatalog.DLL_OVERRIDES, dlls.ifEmpty { null })
        val told = app.getSharedPreferences("pc-size", Context.MODE_PRIVATE)
        details(entry, dir, choices.details, told)
        val size = PcResolution.parse(choices.size) ?: withContext(Dispatchers.IO) { sizeFor(entry.id, sizes(activity), told) }
        sdk.settings.setGame(entry, SettingsCatalog.FRAME_RATE, choices.limit.takeIf { it in PcChoices.LIMITS }?.toString())
        sdk.settings.setGame(entry, SettingsCatalog.SHARP, if (choices.sharp) "on" else null)
        sdk.settings.setGame(entry, SettingsCatalog.STEADY, if (choices.limit == PcChoices.STEADY) "on" else null)
        sdk.settings.setGame(entry, SettingsCatalog.GENERATE, if (choices.generate) "on" else null)
        sdk.settings.setGame(entry, SettingsCatalog.RESOLUTION, "custom")
        sdk.settings.setGame(entry, SettingsCatalog.RESOLUTION_CUSTOM, size.toString())
        // Unity remembers the size of its first start. It is told a new one once, so that one picked in the game stays.
        val unity = withContext(Dispatchers.IO) { File(exe.parentFile, exe.nameWithoutExtension + "_Data").isDirectory }
        val resize = if (unity && told.getString(entry.id, null) != size.toString()) "-screen-width ${size.width} -screen-height ${size.height}" else ""
        sdk.settings.setGame(entry, SettingsCatalog.ARGS, "${needs?.args.orEmpty()} $resize ${choices.args}".trim().ifEmpty { null })
        return when (sdk.sessions.launch(LaunchTarget.Play(entry, helper), hostActivity = activity, launchStartedAt = System.currentTimeMillis())) {
            is LaunchResult.Started -> {
                told.edit().putString(entry.id, size.toString()).apply()
                true
            }
            is LaunchResult.Busy -> { steam.forgetNote(); true }
            else -> { steam.forgetNote(); false }
        }
    }

    /** The size for the next start of a game: as big as it stays smooth, and without the bars some games draw at the biggest. */
    private fun sizeFor(id: String, sizes: List<PcResolution>, told: SharedPreferences): PcResolution {
        val bars = told.getStringSet("bars:$id", null).orEmpty().toMutableSet()
        val last = PcResolution.parse(told.getString(id, null))
        val took = try {
            File(app.filesDir, "amphora/prefixes/$id/user.reg").takeIf(File::isFile)?.useLines(block = PcResolution::ofUnity)
        } catch (_: IOException) { null }
        if (last != null && took != null && took.leavesBarsOn(last) && bars.add(last.toString())) told.edit().putStringSet("bars:$id", bars).apply()
        val speeds = try { File(app.filesDir, "pc-speed/$id").takeIf(File::isFile)?.readText() } catch (_: IOException) { null }
        return PcResolution.pick(sizes.filter { it.toString() !in bars }.ifEmpty { sizes }, PcResolution.speeds(speeds))
    }

    /** The picture sizes for this screen, its own first. */
    private fun sizes(activity: Activity): List<PcResolution> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return PcResolution.sizes(0, 0)
        val screen = activity.windowManager.maximumWindowMetrics.bounds
        return PcResolution.sizes(screen.width(), screen.height())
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
        const val PREFIX = "windows/"
        private const val ENTRY = "entry:"
        private const val BESIDE = "beside:"
        private const val DETAILS = "details:"
        private const val RAN = "ran:"
        private const val LINKED = "linked:"
        private const val NEEDS = "needs:"
        private const val NET_ASKED = "net:"

        /** What games look at to see whether .NET and XNA are installed. */
        private val NET_THERE = PcSetting(registry = buildMap {
            for (soft in listOf("HKLM\\Software", "HKLM\\Software\\Wow6432Node")) {
                val on = "dword:00000001"
                val full = mapOf("Install" to on, "Release" to "dword:00080ff8", "Version" to "4.8.04084", "TargetVersion" to "4.0.0")
                val setup = "$soft\\Microsoft\\NET Framework Setup\\NDP"
                put("$setup\\v2.0.50727", mapOf("Install" to on, "SP" to "dword:00000002", "Version" to "2.0.50727.4927"))
                put("$setup\\v3.0", mapOf("Install" to on, "SP" to "dword:00000002", "Version" to "3.0.30729.4926"))
                put("$setup\\v3.5", mapOf("Install" to on, "SP" to "dword:00000001", "Version" to "3.5.30729.4926"))
                put("$setup\\v4\\Full", full)
                put("$setup\\v4\\Client", full)
                put("$soft\\Microsoft\\XNA\\Framework\\v4.0", mapOf("Installed" to on, "Version" to "4.0.20823.0"))
            }
        })
        /** What PhysX's installer writes, for the loaders that games bring. */
        private val PHYSX_THERE = PcSetting(registry = buildMap {
            val at = "C:\\Program Files (x86)\\NVIDIA Corporation\\PhysX\\Engine"
            val versions = mapOf("2.7.1" to 43, "2.7.3" to 53, "2.7.4" to 33, "2.7.5" to 40, "2.7.6" to 33, "2.8.0" to 42, "2.8.1" to 54, "2.8.3" to 43)
            for (soft in listOf("HKLM\\Software", "HKLM\\Software\\Wow6432Node")) {
                put("$soft\\AGEIA Technologies", mapOf("PhysXCore Path" to at, "PhysX Version" to "dword:008cdaab"))
                put("$soft\\AGEIA Technologies\\PhysX_A32_Engines", versions.mapValues { "dword:%08x".format(it.value) })
                put("$soft\\AGEIA Technologies\\PhysX_A64_Engines", mapOf("2.8.3" to "dword:0000002c"))
                put("$soft\\NVIDIA Corporation\\PhysX_SystemSoftware", mapOf("PhysXCore Path" to at))
                for (id in listOf(
                    "1F0D3CC8-ADDF-49b3-87B3-F232A762B0C8",
                    "26097F37-C68B-4fc0-AA37-6FE164B5308A",
                    "3F527913-C421-4c9b-BDBA-C22346819C37",
                    "5A9F1682-9FE0-4c7f-A50E-5182B3C9EFEC",
                    "62849F71-B304-487f-BA78-82D8704BAB07",
                    "B1BD90FB-BC49-428a-8FF1-549B931E903E",
                    "B7525822-D374-43c2-8843-B1E4CC1EB042",
                )) put("$soft\\NVIDIA Corporation\\PhysXUpdateLoader\\DllTable\\$id", mapOf("dll_path" to "$at\\${id.takeLast(12)}\\PhysXCore.dll"))
            }
        })
        private const val NATIVE = "native"
    }
}
