package io.github.prayasj.portkraken.sources

import io.github.prayasj.portkraken.core.stats.SignedFixes
import io.github.prayasj.portkraken.BuildConfig
import android.content.pm.PackageManager
import android.app.GameManager
import io.github.prayasj.portkraken.core.library.PlayReport
import io.github.prayasj.portkraken.core.download.DownloadOptions
import io.github.prayasj.portkraken.core.download.DownloadPick
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.CancellationException
import io.github.prayasj.portkraken.epic.EpicException
import io.github.prayasj.portkraken.core.amazon.AmazonAnswers
import io.github.prayasj.portkraken.core.amazon.AmazonManifest
import io.github.prayasj.portkraken.core.epic.EpicStart
import kotlin.coroutines.coroutineContext
import io.github.prayasj.portkraken.wand.WandSession
import io.github.prayasj.portkraken.cheats.CheatSession
import io.github.prayasj.portkraken.wand.WandTrainers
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
import io.github.prayasj.portkraken.core.library.PcHelp
import io.github.prayasj.portkraken.core.library.PcHelpFacts
import io.github.prayasj.portkraken.core.library.PcKept
import io.github.prayasj.portkraken.core.library.PcStep
import io.github.prayasj.portkraken.core.library.Helpers
import io.github.prayasj.portkraken.core.library.PcMods
import io.github.prayasj.portkraken.core.library.OwnDotNet
import io.github.prayasj.portkraken.core.library.PcNeeds
import io.github.prayasj.portkraken.core.library.PcOutlook
import io.github.prayasj.portkraken.core.library.Installer
import io.github.prayasj.portkraken.core.library.PcAntiCheat
import io.github.prayasj.portkraken.core.library.RockstarLauncher
import io.github.prayasj.portkraken.core.library.UbisoftLauncher
import io.github.prayasj.portkraken.steam.SteamPlaying
import io.github.prayasj.portkraken.core.library.PcTrouble
import io.github.prayasj.portkraken.core.library.SteamCore
import io.github.prayasj.portkraken.core.library.SteamCoreList
import io.github.prayasj.portkraken.core.library.UnrealDetails
import io.github.prayasj.portkraken.core.library.PcRun
import io.github.prayasj.portkraken.core.library.PcChoices
import app.amphora.sdk.session.EndedSession
import app.amphora.sdk.session.SessionState
import app.amphora.sdk.session.SessionProgress
import app.amphora.sdk.session.SessionProblem
import java.io.IOException
import android.content.SharedPreferences
import android.content.Context
import android.os.Build
import android.app.Activity
import io.github.prayasj.portkraken.core.cloud.CloudPlan
import app.amphora.sdk.AmphoraSdk
import app.amphora.sdk.pad.PadProfile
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
import io.github.prayasj.portkraken.core.library.SteamInstallScript
import io.github.prayasj.portkraken.core.library.WindowsPrograms
import io.github.prayasj.portkraken.core.sources.FileSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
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
        data class Ready(val bytes: Long, internal val plan: DownloadPlan, internal val dir: File, internal val told: String, internal val record: () -> Unit, val options: DownloadOptions) : Plan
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

    /** The last session that ended, looked for while someone watches. */
    @OptIn(ExperimentalCoroutinesApi::class)
    val lastEnded: Flow<EndedSession?> = _native.flatMapLatest { sdk ->
        sdk?.sessions?.state?.map { (it as? SessionState.Idle)?.last } ?: flowOf(null)
    }

    val engineBytes: Long get() = _native.value?.runtime?.artifact?.size ?: 0

    init {
        scope.launch { syncAfterGames() }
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
        askAgain(game)
    }

    private fun askAgain(game: PcGame) {
        _plans.update { it + (game.key to Plan.Asking) }
        scope.launch {
            val answer = runCatching { plan(game) }.getOrElse { Plan.Error(app.storePlans.message(it)) }
            if (answer is Plan.Ready) app.gameInfos.sized(game, answer.bytes)
            _plans.update { it + (game.key to answer) }
        }
    }

    /** What the player wants of [game]'s files. */
    fun pick(game: PcGame): DownloadPick = DownloadPick.read(mine.getString("$PICK${game.key}", null))

    /** Changes that, while the game isn't here yet: its store is asked anew. */
    fun pick(game: PcGame, pick: DownloadPick) {
        if (_plans.value[game.key] is Plan.Asking) return
        mine.edit().apply { if (pick == DownloadPick()) remove("$PICK${game.key}") else putString("$PICK${game.key}", pick.write()) }.apply()
        askAgain(game)
    }

    private suspend fun plan(game: PcGame): Plan.Ready {
        val key = jobKey(game)
        val pick = pick(game)
        return when (game.source) {
            FileSource.STEAM -> app.steamDownloads.planGame(key, game.title, game.id.toInt(), pick)
                .let { ready(it.plan, it.installdir, it.launchExe, it.options) }
            FileSource.GOG -> app.gogDownloads.planGame(key, game.title, game.id, pick)
                .let { ready(it.plan, it.installDirectory, "", it.options) }
            FileSource.OWN -> throw java.io.IOException("nothing to download")
            FileSource.AMAZON -> app.amazonDownloads.plan(key, game.id).let { ready(it, game.title, "", DownloadOptions()) }
            else -> app.epicDownloads.planGame(key, game.id, pick).let { p ->
                ready(p.plan, p.folderName, p.launchExe, p.options) { app.epicDownloads.keep(p, app.gameDownloads.items.value.values.map { it.plan }) }
            }
        }
    }

    private fun ready(plan: DownloadPlan, folder: String, told: String, options: DownloadOptions, record: () -> Unit = {}): Plan.Ready {
        // The store chose the folder's name: one plain name, whatever it says. The id keeps two games apart.
        val name = io.github.prayasj.portkraken.core.epic.EpicContent.folderName(folder.replace("..", " ")).ifEmpty { "game" }.take(60)
        val id = plan.key.substringAfterLast(':').filter { it.isLetterOrDigit() }
        // Amazon's ids all begin alike: what tells two apart is at their end.
        val dir = File(root(), "$name (${if (plan.source == AmazonManifest.SOURCE) id.takeLast(12) else id.take(12)})")
        return Plan.Ready(plan.totalBytes ?: 0, plan, dir, told, record, options)
    }

    /**
     * In the app's own storage: the same disk, without Android's shared storage in between. That one
     * is slower, and its service can crash under what Windows does, closing every app that uses it.
     */
    internal fun root() = File(app.filesDir, "windows-games")

    /** Installs a game [ask]ed for, and the engine when it isn't here yet. */
    fun install(game: PcGame) {
        val ready = _plans.value[game.key] as? Plan.Ready ?: return
        save(game.key, Installed(ready.dir, ready.told, null))
        ready.record()
        app.gameDownloads.start(ready.plan, GameDownloads.Target.Dir(ready.dir.path))
        getEngine()
    }

    /** A game that is all here without a download. */
    internal fun put(game: PcGame, dir: File) {
        save(game.key, Installed(dir, "", null))
        getEngine()
    }

    /** Whether all of the game [key] is here, going by the [jobs] of the downloads. */
    fun whole(key: String, jobs: Map<String, GameDownloads.Item> = app.gameDownloads.items.value): Boolean =
        key in _games.value && (key.startsWith("${FileSource.OWN.id}:") || jobs["$PREFIX$key"]?.status == GameDownloads.Status.Done)

    fun delete(game: PcGame) {
        // Its saves are kept first; the game goes in any case.
        scope.launch {
            withTimeoutOrNull(LAST_COPY_MS) { app.pcSaves.last(game) }
            delete(jobKey(game))
        }
    }

    /** Deletes the game a download [job] belongs to, with everything in its folder. */
    fun delete(job: String) {
        val key = job.removePrefix(PREFIX)
        val dir = _games.value[key]?.dir
        app.gameDownloads.cancel(job)
        app.nearby.forget(job)
        app.pcMover.cancel(key)
        if (app.nearby.giving.value?.key == key) app.nearby.stop()
        _games.update { it - key }
        prefs.edit().remove(key).apply()
        mine.edit().remove(key).remove("$ENTRY$key").remove("$NEEDS$key").remove("$NET_ASKED$key").remove("$BESIDE$key").remove("$HELP$key").apply()
        _read.update { it - key }
        _troubles.update { it - key }
        app.pcMods.forget(key)
        app.ownCheats.forget(key)
        io.github.prayasj.portkraken.ui.disableShortcut(app, key)
        if (key.startsWith("${FileSource.OWN.id}:")) app.ownGames.forget(key.substringAfter(':'))
        scope.launch {
            if (dir != null && dir.parentFile == root()) app.pcMover.delete(dir)
            fetching.withLock { parts.tidy(_games.value.keys.flatMapTo(hashSetOf(SAREK)) { wanted(it, listed(it, app.gameInfos.infos.value[it]?.steam ?: 0), true) }) }
            if (_games.value.keys.none { it.startsWith("${FileSource.STEAM.id}:") }) fetching.withLock { app.steam.coreDir.deleteRecursively() }
        }
    }

    /** The folder of a game is elsewhere now. */
    internal suspend fun moved(from: File, to: File) { (_native.value ?: sdk())?.library?.moved(from, to) }

    /** Whether a game is open, whose files must stay as they are. */
    fun running(): Boolean = _native.value?.sessions?.state?.value.let { it != null && it !is SessionState.Idle }

    val canGetEngine: Boolean get() = _native.value != null

    fun getEngine() {
        _native.value?.let { sdk -> if (sdk.runtime.current == null) sdk.runtime.install() }
    }

    /** The programs that may start an installed game, the likeliest first; with [fix] as the known fix names them. */
    /** What an Amazon game's fuel.json says to start it with. */
    private fun amazonStart(dir: File) = File(dir, "fuel.json").takeIf { it.isFile && it.length() < 1 shl 20 }?.let { AmazonAnswers.fuel(it.readText()) }

    private fun amazonArgs(game: PcGame, dir: File, program: String): String {
        if (game.source != FileSource.AMAZON) return ""
        return amazonStart(dir)?.takeIf { it.program.equals(program.replace('\\', '/'), ignoreCase = true) }?.line().orEmpty()
    }

    suspend fun programs(game: PcGame, fix: Boolean = choices(game).fix): List<String> = withContext(Dispatchers.IO) {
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
            .ifEmpty { amazonStart(here.dir)?.program.orEmpty() }
        val found = WindowsPrograms.candidates(files, game.title, told)
        val better = found.firstOrNull()?.let { needs(game)?.takeIf { fix }?.instead(it, files.keys) }
        listOfNotNull(here.chosen?.takeIf { it in files }, better).plus(found).distinct()
    }

    fun choose(game: PcGame, program: String) {
        _games.value[game.key]?.let { save(game.key, it.copy(chosen = program)) }
    }

    private val known: PcSettings by lazy {
        listOf("pc-settings.json", "pc-settings-proton.json", "pc-settings-gamenative.json", "pc-settings-own.json").map { name ->
            runCatching { app.assets.open(name).bufferedReader().use { PcSettings.parse(it.readText()) } }.getOrDefault(PcSettings())
        }.reduce(PcSettings::plus) + signedFixes()
    }

    /** Fixes that came from the server since, signed by the maintainer. */
    private fun signedFixes(): PcSettings = runCatching {
        SignedFixes.read(AppStats.fixesFile(app).readText(), BuildConfig.FIXES_KEY)?.let(PcSettings::parse)
    }.getOrNull() ?: PcSettings()

    private fun savingBattery(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        app.getSystemService(GameManager::class.java)?.gameMode == GameManager.GAME_MODE_BATTERY

    private val mine = app.getSharedPreferences("pc-choices", Context.MODE_PRIVATE)

    /** With the controller's profile, when that was changed in the menu while the game ran. */
    private fun padOf(game: PcGame, kept: PcChoices): PcChoices {
        val file = File(app.filesDir, "pc-pad/${mine.getString("$ENTRY${game.key}", null) ?: return kept}")
        val note = try { file.takeIf(File::isFile)?.readText() } catch (_: IOException) { null } ?: return kept
        return kept.copy(pad = note).also { choose(game, it); file.delete() }
    }

    /** What the player set for [game]. */
    fun choices(game: PcGame): PcChoices {
        val kept = PcChoices.read(mine.getString(game.key, null)).let { padOf(game, it) }
        // Picked in the menu while it ran.
        val file = File(app.filesDir, "pc-picture/${mine.getString("$ENTRY${game.key}", null) ?: return kept}")
        val note = try { file.takeIf(File::isFile)?.readText() } catch (_: IOException) { null } ?: return kept
        // The menu notes all it shows, also what the helper turned off for that start only.
        val now = kept.with(note).let { if (help(game).trying?.change == PcStep.Change.GENERATE) it.copy(generate = kept.generate) else it }
        return now.also { choose(game, it); file.delete() }
    }

    /** Whether [game] is made with Unreal Engine 4 or 5, whose details can be turned down. */
    suspend fun unreal(game: PcGame): Boolean = withContext(Dispatchers.IO) { _games.value[game.key]?.dir?.let(UnrealDetails::project) != null }

    /** Has a game made with Unreal Engine draw as much as chosen, or as much as it managed the last time. */
    private suspend fun details(entry: Game, dir: File, chosen: Int, told: SharedPreferences, five: Boolean) = withContext(Dispatchers.IO) {
        val names = UnrealDetails.names(dir).ifEmpty { return@withContext }
        val before = told.getInt("$DETAILS${entry.id}", UnrealDetails.FULL)
        val level = if (chosen != UnrealDetails.AUTO) chosen else {
            val notes = File(app.filesDir, "pc-speed/${entry.id}")
            // Each run counts once: a game that was closed right away says nothing new.
            val noted = notes.lastModified()
            if (noted == 0L || noted == told.getLong("$TUNED${entry.id}", 0)) before else {
                val speeds = try { notes.readText() } catch (_: IOException) { null }
                val heat = try { File(app.filesDir, "pc-heat/${entry.id}").takeIf { it.isFile && it.lastModified() >= noted - HEAT_MS }?.readText()?.trim()?.toFloatOrNull() } catch (_: IOException) { null }
                val speed = PcResolution.parse(told.getString(entry.id, null))?.let { PcResolution.speeds(speeds)[it] }
                val known = UnrealDetails.known(told.getString("$KNOWN${entry.id}", null)) + listOfNotNull(speed?.let { before to it })
                told.edit().putLong("$TUNED${entry.id}", noted).putString("$KNOWN${entry.id}", UnrealDetails.written(known)).apply()
                UnrealDetails.next(before, speed, heat, known)
            }
        }
        try {
            UnrealDetails.apply(_native.value?.sessions?.windowsFolder(entry) ?: return@withContext, names, level, five)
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
            app.getSharedPreferences("pc-size", Context.MODE_PRIVATE).edit().remove(id).remove("bars:$id").remove("$DETAILS$id").remove("$TUNED$id").remove("$KNOWN$id").remove("$HEAT_SEEN$id").remove("$HOT_AT$id").remove("$HOT_SINCE$id").apply()
            File(app.filesDir, "pc-heat/$id").delete()
            File(app.filesDir, "pc-speed/$id").delete()
            File(app.filesDir, "pc-picture/$id").delete()
            File(app.filesDir, "pc-pad/$id").delete()
        }
        choose(game, PcChoices())
        mine.edit().remove("$HELP${game.key}").apply()
        _games.value[game.key]?.let { save(game.key, it.copy(chosen = null)) }
    }

    /** The picture sizes [game] can have on this screen, and the one its next start gets when the player chose none. */
    suspend fun sizes(activity: Activity, game: PcGame): Pair<List<PcResolution>, PcResolution> {
        val all = sizes(activity)
        val id = mine.getString("$ENTRY${game.key}", null) ?: return all to all.first()
        return all to withContext(Dispatchers.IO) { sizeFor(id, all, app.getSharedPreferences("pc-size", Context.MODE_PRIVATE)) }
    }

    /** How [game] ran here, each time it was played. */
    suspend fun report(game: PcGame): PlayReport = withContext(Dispatchers.IO) {
        val id = mine.getString("$ENTRY${game.key}", null) ?: return@withContext PlayReport(emptyList())
        try { PlayReport.read(File(app.filesDir, "pc-report/$id").takeIf(File::isFile)?.readText().orEmpty()) } catch (_: IOException) { PlayReport(emptyList()) }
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
            app.played(game.source)?.ended(ended.id, ended.startedAt, ended.endedAt)
            app.pcSaves.save(game, quiet = true)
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
            val installing = app.ownGames.of(game)?.installer?.isNotEmpty() == true
            if (game.source == FileSource.OWN && settle(game) || installing) return@collect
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

    /** Whether games here get the older DXVK: the usual one asks too much of the driver, and this one needs Vulkan 1.1. */
    suspend fun olderDxvk(): Boolean = withContext(Dispatchers.IO) {
        _native.value?.device()?.plainDirect3d == true &&
            app.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, VULKAN_1_1)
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
    private suspend fun beside(game: PcGame, first: List<Installer>): File? {
        val signIn = withContext(Dispatchers.IO) { app.steam.forGames() } ?: return null
        val number = game.id.toIntOrNull() ?: return null
        if (!withContext(Dispatchers.IO) { steam.ready } && !fetch(steam::get)) return null
        return withContext(Dispatchers.IO) {
            try {
                steam.leaveNote(app.helpers.get(Helpers.Program.STEAM).readBytes(), signIn, number, first)
            } catch (e: IOException) {
                Log.w("WindowsGames", "Steam isn't ready", e)
                steam.forgetNote()
                null
            }
        }
    }

    /** Whether [game] can be told who plays it, as Epic's launcher does. Never one with anti-cheat, whose servers may take us for something else. */
    fun canSignInToEpic(game: PcGame): Boolean = game.source == FileSource.EPIC && !guarded(game)

    /** The start options that sign [game] in with the player's Epic account; null when it starts without. */
    private suspend fun epicSignIn(game: PcGame, entry: Game): String? {
        if (!canSignInToEpic(game) || app.epic.login.value?.expired != false) return null
        val owned = app.epic.library.value.firstOrNull { it.appName == game.id } ?: return null
        return try {
            withTimeout(EPIC_MS) {
                val item = app.epicDownloads.item(game.id)
                val proof = if (!item.ownership) null else {
                    val bytes = app.epic.proof(owned)
                    val temp = _native.value?.sessions?.windowsFolder(entry)?.let { File(it, "drive_c/users/steamuser/Temp") } ?: return@withTimeout null
                    withContext(Dispatchers.IO) { temp.mkdirs(); File(temp, "epic.ovt").writeBytes(bytes) }
                    "C:\\users\\steamuser\\Temp\\epic.ovt"
                }
                // Last, as it is good for minutes only.
                EpicStart.options(item, owned, app.epic.login.value?.name.orEmpty(), app.epic.accountId(), app.epic.gameCode(), proof)
            }
        } catch (e: Exception) {
            if (e is CancellationException && e !is TimeoutCancellationException) throw e
            Log.w("WindowsGames", "starts without Epic: ${e.javaClass.simpleName} ${(e as? EpicException)?.reason ?: ""}")
            Toast.makeText(app, R.string.epic_start_without, Toast.LENGTH_LONG).show()
            null
        }
    }

    /** An installed game's own folder and the player's in its Windows folder; null while a game runs or it isn't whole. */
    suspend fun savePlaces(game: PcGame): Pair<File, File>? {
        val dir = _games.value[game.key]?.dir ?: return null
        val sdk = _native.value ?: return null
        val program = programs(game).firstOrNull() ?: return null
        val entry = when (val added = sdk.library.add(File(dir, program), dir, prefixOf(game))) {
            is AddResult.Added -> added.game.also { sdk.library.rename(it.id, game.title) }
            is AddResult.AlreadyAdded -> added.game
            else -> return null
        }
        return sdk.sessions.windowsFolder(entry)?.let { dir to File(it, "drive_c/users/steamuser") }
    }

    /** Brings the game's saves and its store's together. The game starts also when that doesn't work. */
    private suspend fun cloudSync(game: PcGame) {
        val signedIn = when (game.source) {
            FileSource.STEAM -> app.steam.login.value?.expired == false
            FileSource.EPIC -> app.epic.login.value?.expired == false
            FileSource.GOG -> app.gog.login.value?.expired == false
            else -> return
        }
        if (!signedIn) return
        val now = try {
            withTimeoutOrNull(SYNC_MOST) { app.cloudSaves.sync(game) }
        } catch (e: Exception) {
            // A request to the store that gave up by itself mustn't keep the game from starting.
            currentCoroutineContext().ensureActive()
            Log.w("WindowsGames", "the saves weren't synced", e)
            null
        }
        val told = when {
            now == null || now.trouble != null -> R.string.cloud_not_synced
            now.state == CloudPlan.State.BOTH -> R.string.cloud_pick
            else -> return
        }
        withContext(Dispatchers.Main) { Toast.makeText(app, app.getString(told, game.title), Toast.LENGTH_LONG).show() }
    }

    /** The games started since the app was, by their names in the engine. */
    private val started = java.util.concurrent.ConcurrentHashMap<String, PcGame>()

    /** Sends the saves when a game ends, whether or not its page is open. */
    private suspend fun syncAfterGames() {
        val sdk = _native.filterNotNull().first()
        // The one that ended before this began was seen to, or will be at its next start.
        var done = (sdk.sessions.state.value as? SessionState.Idle)?.last?.id
        sdk.sessions.state.collect { state ->
            val ended = (state as? SessionState.Idle)?.last ?: return@collect
            if (ended.id == done) return@collect
            done = ended.id
            val game = started[ended.gameId] ?: return@collect
            scope.launch { cloudSync(game) }
        }
    }

    /** The Windows folder a game shares with the installer that brought it. */
    private fun prefixOf(game: PcGame): String? = app.ownGames.of(game)?.prefix?.ifEmpty { null }

    /** After an own game's program ended: whether that was an installer, and the game it put there is found now. */
    private suspend fun settle(game: PcGame): Boolean {
        val own = app.ownGames.of(game) ?: return false
        val dir = _games.value[game.key]?.dir ?: return false
        // A single program may be an installer that doesn't look like one.
        val alone = withContext(Dispatchers.IO) { dir.walkTopDown().filter { it.isFile && it.name.endsWith(".exe", true) }.take(2).count() } == 1
        if (own.prefix.isNotEmpty() || own.installer.isEmpty() && !alone) return false
        val sdk = _native.value ?: return false
        val entry = mine.getString("$ENTRY${game.key}", null)?.let(sdk.library::find) ?: return false
        val windows = sdk.sessions.windowsFolder(entry) ?: return false
        return app.ownGames.settle(game, entry.prefixId, windows).also { if (it) forget(game) }
    }

    /** Whether [game] has an anti-cheat. */
    fun guarded(game: PcGame, steam: Int = steamNumber(game)): Boolean = guarded.of(steam, game.title).isNotEmpty()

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

    /** Shows the game that is running again, if one is. */
    fun backToGame() {
        scope.launch {
            val sessions = _native.filterNotNull().first().sessions
            sessions.refresh()
            sessions.resume()
        }
    }

    /** Whether [game] was ever started here, or ran. */
    fun tried(game: PcGame): Boolean = mine.getBoolean("$TRIED${game.key}", false) || mine.getBoolean("$RAN${game.key}", false)

    /** How far "Game won't start?" is with [game]. */
    fun help(game: PcGame): PcHelp = PcHelp.read(mine.getString("$HELP${game.key}", null))

    fun help(game: PcGame, now: PcHelp) {
        mine.edit().apply { if (now == PcHelp()) remove("$HELP${game.key}") else putString("$HELP${game.key}", now.write()) }.apply()
    }

    /** What the helper can change for [game]. */
    suspend fun helpFacts(activity: Activity, game: PcGame): PcHelpFacts {
        val choices = choices(game)
        val (all, auto) = sizes(activity, game)
        val height = (PcResolution.parse(choices.size) ?: PcResolution.parse(lastSize(game)) ?: auto).height
        return PcHelpFacts(
            smaller = all.firstOrNull { it.height < height }?.toString(),
            programs = programs(game).drop(1),
            fix = needs(game) != null,
            olderDxvk = olderDxvk(),
            steam = canHaveSteam(game) && !hasSteam(game, choices),
            guarded = guarded(game),
        )
    }

    /** Opens the game with [step] changed, for this start only. */
    suspend fun tryStep(activity: Activity, game: PcGame, step: PcStep): Boolean {
        val program = if (step.change == PcStep.Change.PROGRAM) step.value else programs(game, step.apply(choices(game)).fix).firstOrNull() ?: return false
        return play(activity, game, program, step)
    }

    /** The change of the last start worked: it is the player's from now on. */
    suspend fun keepStep(activity: Activity, game: PcGame) {
        val help = help(game)
        val step = help.trying ?: return
        val own = choices(game)
        // What ran may have had others' picture settings, and those end once the player has one of their own.
        val base = if (step.picture) app.sharedSettings.over(game, own, sizes(activity)) else own
        val program = _games.value[game.key]?.chosen.orEmpty()
        val after = step.apply(base)
        choose(game, after)
        if (step.change == PcStep.Change.PROGRAM) choose(game, step.value)
        help(game, help.keep(PcKept(step, own, after, program)))
    }

    /** Takes back what the helper's player kept. */
    fun undoHelp(game: PcGame) {
        val help = help(game)
        choose(game, help.kept.foldRight(choices(game)) { kept, now -> kept.undo(now) })
        help.kept.asReversed().forEach { kept ->
            val here = _games.value[game.key] ?: return@forEach
            if (kept.step.change == PcStep.Change.PROGRAM && here.chosen == kept.step.value) save(game.key, here.copy(chosen = kept.programBefore.ifEmpty { null }))
        }
        help(game, PcHelp())
    }

    /** Opens the game; [trial] is the helper's change for this start. */
    suspend fun play(activity: Activity, game: PcGame, program: String, trial: PcStep? = null): Boolean {
        val dir = _games.value[game.key]?.dir ?: return false
        if (app.pcMover.moving(game.key)) return false
        val sdk = _native.value ?: return false
        mine.edit().putBoolean("$TRIED${game.key}", true).apply()
        // One is still running, only its screen is gone: back to it, and nothing of its Windows folder is touched.
        if (sdk.sessions.resume()) return true
        // The store's saves come first: a new install starts with them.
        cloudSync(game)
        // The last one's time, when its page wasn't seen since.
        (sdk.sessions.state.value as? SessionState.Idle)?.last?.let { last -> listOf(app.epicPlayed, app.gogPlayed).forEach { it.ended(last.id, last.startedAt, last.endedAt) } }
        val exe = File(dir, program)
        val entry = when (val added = sdk.library.add(exe, dir, prefixOf(game))) {
            is AddResult.Added -> added.game.also { sdk.library.rename(it.id, game.title) }.copy(title = game.title)
            is AddResult.AlreadyAdded -> added.game
            else -> return false
        }
        forget(game)
        mine.edit().putString("$ENTRY${game.key}", entry.id).apply()
        started[entry.id] = game
        val choices = app.sharedSettings.over(game, choices(game), sizes(activity)).let { trial?.apply(it) ?: it }
        val needs = needs(game)?.takeIf { choices.fix }
        look(game)
        val older = olderDxvk() && !choices.plainD3d
        val wanted = wanted(game.key, needs, choices.fix) + listOfNotNull(SAREK.takeIf { older })
        if (!fetch(wanted)) Toast.makeText(app, R.string.pcp_missing, Toast.LENGTH_LONG).show()
        val here = withContext(Dispatchers.IO) {
            val scripted = if (choices.fix && game.key.startsWith("steam:")) SteamInstallScript.of(dir) else null
            val here = wanted.filter(parts::has)
            // Also without any: what an earlier start put in may have to go again.
            val linked = mine.getStringSet("$LINKED${entry.id}", null).orEmpty()
            if (needs?.writes != true && scripted == null && here.isEmpty() && linked.isEmpty()) return@withContext here
            try {
                val windows = sdk.sessions.windowsFolder(entry) ?: return@withContext emptyList()
                if (needs != null) WindowsFolder(windows, dir).apply(needs)
                // After ours: it only fills in what is missing.
                if (scripted != null) WindowsFolder(windows, dir).apply(scripted)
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
        val first = withContext(Dispatchers.IO) { RockstarLauncher.installers(dir) + UbisoftLauncher.installers(dir) }
        // The installers run in the helper, so a game that brings them gets Steam beside it unless the player says no.
        val helper = if (hasSteam(game, choices) || first.isNotEmpty() && canHaveSteam(game) && choices.steam != PcChoices.STEAM_OFF) beside(game, first) else null
        mine.edit().putBoolean("$BESIDE${game.key}", helper != null).apply()
        // Some games close by themselves without Steam, with nothing said.
        if (canHaveSteam(game) && app.steam.login.value?.expired == true) Toast.makeText(app, R.string.pcp_steam_expired, Toast.LENGTH_LONG).show()
        val trained = if (choices.cheats) app.wandTrainers.prepare(game, exe, helper) else null
        trained?.no?.let { no ->
            val why = when (no) {
                WandTrainers.No.SIGNED_OUT -> R.string.wand_start_signed_out
                WandTrainers.No.OFFLINE -> R.string.wand_start_offline
                WandTrainers.No.NONE -> R.string.wand_cheats_none
                WandTrainers.No.KIND -> R.string.wand_start_kind
                WandTrainers.No.FAILED -> R.string.wand_cheats_failed
            }
            Toast.makeText(app, why, Toast.LENGTH_LONG).show()
        }
        val own = app.ownCheats.prepare(game, exe, dir, helper, trained?.starter != null)
        if (own.missed) Toast.makeText(app, R.string.och_start_offline, Toast.LENGTH_LONG).show()
        val brought = withContext(Dispatchers.IO) { exe.parentFile?.let(PcMods::brought).orEmpty() }
        // A known fix comes after what the game brought, so that it can still ask for Wine's own.
        val dlls = PcSetting(dlls = brought.associateWith { "n,b" } + parts.orders(here) + needs?.dlls.orEmpty() + app.pcMods.ready(game).associateWith { "n,b" }).dllLine
        val dotNet = if (choices.fix) withContext(Dispatchers.IO) { OwnDotNet.of(dir) } else null
        // Unset leaves it to the engine's known fixes.
        sdk.settings.setGame(entry, "fex.smcChecks", if (choices.crashFix) "off" else null)
        sdk.settings.setGame(entry, "fex.tso", if (choices.fastCpu) "off" else null)
        sdk.settings.setGame(entry, "wine.sync", needs?.sync?.ifEmpty { null })
        sdk.settings.setGame(entry, SettingsCatalog.ENV, listOfNotNull(
            // Wand's plugin kills a thread as it loads unless FEX checks all code for changes, or none, and with none the
            // game misses what the cheats rewrite. The memory crash fix, where on, still decides it.
            if (trained?.starter != null) "FEX_SMCCHECKS=2" else null,
            // Rockstar's launcher takes its time between one window and the next.
            if (first.isNotEmpty()) "AMPHORA_WINDOW_WAIT_MS=90000" else null,
            // Its sign-in needs typing, and Windows doesn't say when.
            if (first.isNotEmpty()) "PORTKRAKEN_KEYBOARD_KEY=1" else null,
            dotNet?.envLines(Runtime.getRuntime().availableProcessors()),
            needs?.envLines(Runtime.getRuntime().availableProcessors())?.ifEmpty { null },
            // The engine would put its own bridge to a Steam for Linux in the place of Valve's files.
            if (helper != null) "PROTON_DISABLE_LSTEAMCLIENT=1" else null,
        ).joinToString("\n").ifEmpty { null })
        sdk.settings.setGame(entry, SettingsCatalog.DLL_OVERRIDES, dlls.ifEmpty { null })
        val told = app.getSharedPreferences("pc-size", Context.MODE_PRIVATE)
        learnHeat(entry.id, choices.details, told)
        val twelve = withContext(Dispatchers.IO) { UnrealDetails.bringsDirectX12(dir) }
        // The chip can do what these games use of level 12, but not all that belongs to it, and then says it has only 11.
        // A chip never changes, so a device that doesn't need this has nothing to take back.
        // Without the older DXVK, fetched or chosen, Wine translates Direct3D itself.
        if (sdk.device().plainDirect3d) listOf("d3d.d3d11", "d3d.d3d8").forEach { sdk.settings.setGame(entry, it, if (SAREK in here) null else "wined3d") }
        sdk.settings.setGame(entry, "d3d12.featureLevel", if (twelve) "12_1" else null)
        details(entry, dir, choices.details, told, twelve)
        // Only this start: the game's own choices stay as they are.
        val run = if (savingBattery()) choices.saving(sizes(activity)) else choices
        val size = PcResolution.parse(run.size) ?: withContext(Dispatchers.IO) { sizeFor(entry.id, sizes(activity), told) }
        sdk.settings.setGame(entry, SettingsCatalog.FRAME_RATE, run.limit.takeIf { it in PcChoices.LIMITS }?.toString())
        sdk.settings.setGame(entry, SettingsCatalog.SHARP, if (choices.sharp) "on" else null)
        sdk.settings.setGame(entry, SettingsCatalog.STEADY, if (run.limit == PcChoices.STEADY) "on" else null)
        withContext(Dispatchers.IO) { PadProfile.set(app, entry.id, PadProfile.read(choices.pad)) }
        sdk.settings.setGame(entry, SettingsCatalog.GENERATE, if (choices.generate) "on" else null)
        sdk.settings.setGame(entry, SettingsCatalog.RESOLUTION, "custom")
        sdk.settings.setGame(entry, SettingsCatalog.RESOLUTION_CUSTOM, size.toString())
        // Unity remembers the size of its first start. It is told a new one once, so that one picked in the game stays.
        val unity = withContext(Dispatchers.IO) { File(exe.parentFile, exe.nameWithoutExtension + "_Data").isDirectory }
        // Translated code kept from earlier starts saved Blasphemous no time, and Viewfinder only got stuck at its start with it (2 of 10, 0 of 13 without).
        sdk.settings.setGame(entry, "cache.fex", if (unity) "off" else null)
        val resize = if (unity && told.getString(entry.id, null) != size.toString()) "-screen-width ${size.width} -screen-height ${size.height}" else ""
        val options = listOf(steamArgs(game, program), amazonArgs(game, dir, program), needs?.args.orEmpty(), resize, choices.args).filter { it.isNotBlank() }.joinToString(" ")
        val signIn = if (choices.epic) epicSignIn(game, entry) else null
        sdk.settings.setGame(entry, SettingsCatalog.ARGS, listOfNotNull(signIn, options.ifEmpty { null }).joinToString(" ").ifEmpty { null })
        // With Steam beside it, Steam tells itself.
        val counted = if (helper == null && canHaveSteam(game) && app.steam.tellsPlaying.value && app.steam.login.value?.expired == false) game.id.toIntOrNull() else null
        withContext(Dispatchers.IO) { SteamPlaying.next(app, counted) }
        val companion = if (counted != null) SteamPlaying::class.java.name else null
        withContext(Dispatchers.IO) { WandTrainers.clearLogs(app) }
        val result = sdk.sessions.launch(LaunchTarget.Play(entry, trained?.starter ?: own.starter ?: helper), hostActivity = activity, launchStartedAt = System.currentTimeMillis(), companion = companion,
            page = if (own.page) CheatSession::class.java.name else if (trained?.starter != null) WandSession::class.java.name else null)
        // The sign-in was for this start only and isn't kept.
        if (signIn != null) sdk.settings.setGame(entry, SettingsCatalog.ARGS, options.ifEmpty { null })
        return when (result) {
            is LaunchResult.Started -> {
                help(game, help(game).started(trial))
                told.edit().putString(entry.id, size.toString()).apply()
                app.played(game.source)?.started(result.sessionId, game.id)
                app.playLog.opened(game.key)
                true
            }
            is LaunchResult.Busy -> { steam.forgetNote(); true }
            else -> { steam.forgetNote(); false }
        }
    }

    /**
     * What Steam's own client adds after [program]'s name when it starts it. Asked once for each game and kept;
     * without an answer the game starts without, and it is asked again the next time.
     */
    private suspend fun steamArgs(game: PcGame, program: String): String {
        if (game.source != FileSource.STEAM) return ""
        val appId = game.id.toIntOrNull() ?: return ""
        val kept = app.getSharedPreferences("pc-launch", Context.MODE_PRIVATE)
        val told = kept.getString(game.key, null) ?: try {
            withTimeoutOrNull(LAUNCH_ASKING_MS) { app.steam.withSession { it.appInfo(appId) } }
                ?.let { "${it.launchExe}\t${it.launchArgs}" }
                ?.also { kept.edit().putString(game.key, it).apply() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("WindowsGames", "Steam didn't say how it starts the game", e)
            null
        }
        val (exe, args) = told?.split('\t', limit = 2)?.takeIf { it.size == 2 } ?: return ""
        // Another program than the one Steam starts gets nothing of its own.
        return if (exe.equals(program.replace('\\', '/'), ignoreCase = true)) args else ""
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
        val cooler = PcResolution.cooler(sizes, hot(id, told))
        return PcResolution.pick(cooler.filter { it.toString() !in bars }.ifEmpty { cooler }, PcResolution.speeds(speeds))
    }

    /**
     * Notes the size at which the device got too hot in the last run of a game, each run once. An Unreal game whose
     * details may still get lighter ([chosen] leaves them to the app) does that first and keeps its size.
     */
    private suspend fun learnHeat(id: String, chosen: Int, told: SharedPreferences) = withContext(Dispatchers.IO) {
        val note = File(app.filesDir, "pc-heat/$id")
        val noted = note.lastModified()
        if (noted == 0L || noted == told.getLong("$HEAT_SEEN$id", 0)) return@withContext
        val heat = try { note.readText().trim().toFloatOrNull() } catch (_: IOException) { null }
        val lightest = chosen != UnrealDetails.AUTO || told.getInt("$DETAILS$id", UnrealDetails.FASTEST) == UnrealDetails.FASTEST
        val last = PcResolution.parse(told.getString(id, null))
        told.edit().apply {
            putLong("$HEAT_SEEN$id", noted)
            if (last != null && heat != null && heat >= UnrealDetails.HOT && lightest) putString("$HOT_AT$id", last.toString()).putLong("$HOT_SINCE$id", noted)
        }.apply()
    }

    /** That size, for some days: a hot room or a charger may have been to blame. */
    private fun hot(id: String, told: SharedPreferences): PcResolution? =
        PcResolution.parse(told.getString("$HOT_AT$id", null)).takeIf { System.currentTimeMillis() - told.getLong("$HOT_SINCE$id", 0) < HOT_DAYS_MS }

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
        const val SAREK = "dxvk-sarek"
        const val VULKAN_1_1 = 0x401000

        private const val SYNC_MOST = 60_000L
        const val PREFIX = "windows/"
        private const val ENTRY = "entry:"
        private const val PICK = "pick:"
        private const val BESIDE = "beside:"
        private const val LAUNCH_ASKING_MS = 15_000L
        private const val DETAILS = "details:"
        private const val TUNED = "tuned:"
        private const val KNOWN = "known:"
        private const val HEAT_SEEN = "heat:"
        private const val HOT_AT = "hot:"
        private const val HOT_SINCE = "since:"
        private const val LAST_COPY_MS = 60_000L
        private const val EPIC_MS = 25_000L
        private const val HOT_DAYS_MS = 3 * 24 * 60 * 60_000L
        private const val HEAT_MS = 5 * 60_000L
        private const val RAN = "ran:"
        private const val TRIED = "tried:"
        private const val LINKED = "linked:"
        private const val NEEDS = "needs:"
        private const val NET_ASKED = "net:"
        private const val HELP = "help:"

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
