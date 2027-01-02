package app.amphora.sdk.session

import app.amphora.sdk.engine.DeviceProbe
import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.os.Build
import app.amphora.sdk.R
import app.amphora.sdk.container.PrefixStore
import app.amphora.sdk.engine.Recipe
import app.amphora.sdk.engine.RuntimeManager
import app.amphora.sdk.internal.AmphoraJson
import app.amphora.sdk.internal.AmphoraLog
import app.amphora.sdk.internal.AmphoraPaths
import app.amphora.sdk.internal.container.PrepareStep
import app.amphora.sdk.internal.engine.EngineDriver
import app.amphora.sdk.internal.engine.EngineRepair
import app.amphora.sdk.internal.engine.TextureLayer
import app.amphora.sdk.internal.sdkString
import app.amphora.sdk.internal.session.ChildWatch
import app.amphora.sdk.internal.session.FossilizeReplayer
import app.amphora.sdk.internal.session.Plan
import app.amphora.sdk.internal.session.SessionActivity
import app.amphora.sdk.internal.session.SessionLock
import app.amphora.sdk.internal.session.SessionLog
import app.amphora.sdk.internal.session.SessionNetwork
import app.amphora.sdk.internal.session.SessionPlanner
import app.amphora.sdk.internal.session.SessionProblemDetector
import app.amphora.sdk.internal.session.SessionRecord
import app.amphora.sdk.internal.session.SessionRecords
import app.amphora.sdk.internal.session.SessionSpec
import app.amphora.sdk.internal.session.SessionWarmup
import app.amphora.sdk.internal.session.WineProcesses
import app.amphora.sdk.internal.session.WineServer
import app.amphora.sdk.library.Game
import app.amphora.sdk.library.GameLibrary
import app.amphora.sdk.logs.LogStore
import java.io.File
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Starts, watches and ends sessions from the app process. A session runs in
 * the `:wine` process ([SessionActivity]); this side only plans it, hands it
 * over, and reads `sessions/current.json` to follow it. The session process
 * can die at any moment (Wine's driver `_exit`s when the desktop goes away),
 * so ending is detected, never announced: whoever looks next finalizes it.
 */
public class SessionController internal constructor(
    private val context: Context?,
    private val paths: AmphoraPaths,
    private val runtime: RuntimeManager,
    private val planner: SessionPlanner,
    private val prefixes: PrefixStore,
    private val library: GameLibrary,
    private val logs: LogStore,
    private val scope: CoroutineScope,
    private val io: CoroutineContext,
    private val recipe: Recipe? = null,
    private val isAlive: () -> Boolean = SessionLock(paths.sessionLock)::heldByOther,
    private val startSession: ((SessionSpec) -> Unit)? = null,
    private val resumeSession: () -> Unit = {
        val ctx = requireNotNull(context)
        val options =
            ActivityOptions.makeCustomAnimation(
                ctx,
                R.anim.amphora_session_enter,
                R.anim.amphora_session_hold,
            )
        ctx.startActivity(
            SessionActivity.resumeIntent(ctx).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            options.toBundle(),
        )
    },
    private val killServer: (SessionSpec) -> Unit = WineServer::kill,
    private val killServerForce: (SessionSpec) -> Unit = { spec ->
        WineServer.kill(spec, timeoutSeconds = FORCE_KILL_SERVER_TIMEOUT_S, force = true)
    },
    private val killPid: (Int) -> Unit = android.os.Process::killProcess,
    private val sweepProcesses: suspend (Long, ((String) -> Unit)?) -> Unit = { drainGraceMs, log ->
        if (drainGraceMs > 0) {
            WineProcesses.waitThenSweep(
                context = context,
                prefixRoot = paths.prefixes,
                runtimeRoot = paths.runtimes,
                drainGraceMs = drainGraceMs,
                log = log,
            )
        } else {
            WineProcesses.sweep(
                context = context,
                prefixRoot = paths.prefixes,
                runtimeRoot = paths.runtimes,
                log = log,
            )
        }
    },
    private val clearSessionTask: (() -> Unit)? = null,
    private val detectProblem: (Int, File, ((String) -> Unit)?) -> SessionProblem? = { pid, logFile, log ->
        SessionProblemDetector.detect(context, pid, logFile, log)
    },
    private val detectChildKill: (SessionRecord) -> ChildKill? = { record ->
        ChildWatch.detect(context, record.spec.recordFile, record.spec.id, record.pid)
    },
    private val reportTimeoutMs: Long = REPORT_TIMEOUT_MS,
    private val endGraceMs: Long = END_GRACE_MS,
    private val killGraceMs: Long = KILL_GRACE_MS,
    private val finalizeDrainMs: Long = FINALIZE_DRAIN_MS,
) {
    private val records = SessionRecords(paths.currentSession)
    private val lock = Mutex()
    private val launching = MutableStateFlow<SessionState.Launching?>(null)
    private val ending = MutableStateFlow(false)
    private val last = MutableStateFlow<EndedSession?>(null)
    private val live = MutableStateFlow<LiveSession?>(null)

    private val ticker =
        flow {
            emit(Unit)
            while (currentCoroutineContext().isActive) {
                observe()
                delay(if (live.value != null) POLL_LIVE_MS else POLL_IDLE_MS)
            }
        }

    /** Polls only while someone is watching. */
    public val state: StateFlow<SessionState> =
        combine(live, launching, ending, last, ticker) { session, starting, isEnding, ended, _ ->
            when {
                session != null ->
                    SessionState.Live(if (isEnding) session.copy(phase = SessionPhase.Ending) else session)
                starting != null -> starting
                else -> SessionState.Idle(ended)
            }
        }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), SessionState.Idle(null))

    /** True while a session is starting, running, or ending. */
    internal suspend fun isBusy(): Boolean = launching.value != null || ending.value || observe() != null

    /** What [launch] would run for [target]; null until the runtime is installed. */
    public suspend fun preview(target: LaunchTarget): LaunchPreview? {
        val installed = runtime.current ?: return null
        val plan = planner.plan(target, installed)
        return LaunchPreview(plan.config, plan.spec.argv(), plan.spec.workingDir, plan.warnings)
    }

    public suspend fun launch(
        target: LaunchTarget,
        floodColor: Int? = null,
        hostActivity: Activity? = null,
        awaitReadyToPresent: (suspend () -> Unit)? = null,
        /** When the user asked for the launch (wall clock); the session's timer counts from it. */
        launchStartedAt: Long? = null,
        /** The class name of a service of the app to hold on to while the game is on the screen. */
        companion: String? = null,
        /** The class name of a [SessionPage] for the menu. */
        page: String? = null,
    ): LaunchResult {
        val installed = runtime.current ?: return LaunchResult.RuntimeNotReady
        observe()?.let { return LaunchResult.Busy(it) }
        val displayTitle =
            when (target) {
                is LaunchTarget.Play -> target.game.title
                is LaunchTarget.Tool -> context.sdkString(target.tool.titleRes, target.tool.title)
            }
        if (!launching.compareAndSet(null, SessionState.Launching(displayTitle))) {
            return LaunchResult.Failed(
                context.sdkString(R.string.amphora_err_session_already_starting, "Another session is already starting"),
            )
        }
        return try {
            // Pre-launch hygiene: sweep any orphaned Wine processes or multi-thread zombie ghosts
            // left by a prior crash/OOM before preparing the prefix or starting the new session.
            lock.withLock {
                if (!isAlive()) {
                    withContext(io) { sweepProcesses(0L, null) }
                }
            }
            // Start the session process now, beside prepare(), so it is warm when the activity starts.
            if (startSession == null) context?.let(SessionWarmup::bind)
            withContext(io) {
                try {
                    EngineRepair.apply(installed.dir)
                } catch (e: IOException) {
                    AmphoraLog.w("the engine stays as it is", e)
                }
                try {
                    context?.let { app -> EngineDriver.ready(paths.driver) { app.assets.open(EngineDriver.ASSET) } }
                } catch (e: IOException) {
                    AmphoraLog.w("the engine's own graphics driver is used", e)
                }
                try {
                    context?.let { app -> TextureLayer.ready(paths.layer) { app.assets.open(TextureLayer.ASSET) } }
                } catch (e: IOException) {
                    AmphoraLog.w("PC textures aren't unpacked", e)
                }
            }
            val plan = planner.plan(target, installed)
            logs.prune(LogStore.KEEP - 1)
            val finalSpec = prepare(plan, target).copy(companion = companion, page = page)
            step(LaunchStep.Starting)
            awaitReadyToPresent?.invoke()
            start(finalSpec, floodColor, hostActivity, launchStartedAt)
            AmphoraLog.i("session ${finalSpec.id}: ${finalSpec.told()}")
            // Stay "launching" until the session process reports in, so the UI does not flash idle.
            awaitRecord(finalSpec.id)
            LaunchResult.Started(finalSpec.id, plan.warnings)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AmphoraLog.e("launch failed", e)
            LaunchResult.Failed(e.message ?: e.javaClass.simpleName)
        } finally {
            if (startSession == null) context?.let(SessionWarmup::unbind)
            launching.value = null
        }
    }

    /**
     * Does ahead what the next [launch] would wait for: the session's process, the prefix, and the
     * engine's most used files in memory. [standDown] lets go of it.
     */
    public suspend fun getReady() {
        val installed = runtime.current ?: return
        if (isBusy()) return
        context?.let(SessionWarmup::bind)
        try {
            prefixes.prepare(id = Game.DEFAULT_PREFIX, runtime = installed)
            withContext(io) { readAhead(installed.dir) }
        } catch (e: IOException) {
            AmphoraLog.w("not ready ahead", e)
        }
    }

    /** The Windows folder of [game], made if it isn't there yet; null while something runs or without an engine. */
    public suspend fun windowsFolder(game: Game): File? {
        val installed = runtime.current ?: return null
        if (isBusy()) return null
        return prefixes.prepare(id = game.prefixId, runtime = installed)
    }

    public fun standDown() {
        if (launching.value == null) context?.let(SessionWarmup::unbind)
    }

    private suspend fun readAhead(dir: File) {
        val buffer = ByteArray(1 shl 18)
        var left = READ_AHEAD_BYTES
        for (file in dir.walkTopDown().filter { it.isFile && it.nameWithoutExtension.lowercase() in STARTS_WITH }) {
            file.inputStream().use { input ->
                while (left > 0) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    left -= n
                }
            }
            if (left <= 0) return
        }
    }

    /** Brings the running session to the front. */
    public fun resume(): Boolean {
        if (live.value == null) return false
        resumeSession()
        return true
    }

    /**
     * Ends the running session: `wineserver -k` first, so Windows programs
     * see a normal termination and the registry is saved; the session process
     * is killed only if it is still there afterwards.
     */
    public suspend fun end() {
        val record = withContext(io) { records.read() } ?: return
        if (!ending.compareAndSet(false, true)) return
        try {
            withContext(io) {
                val sessionLog = SessionLog(File(record.spec.logFile))
                sessionLog.line("end requested from the app")
                killServer(record.spec)
                if (!waitForExit(endGraceMs)) {
                    sessionLog.line("session still alive after wineserver -k; forcing wineserver -k9 and sweep")
                    killServerForce(record.spec)
                    sweepProcesses(0L, sessionLog::line)
                    if (isAlive()) {
                        sessionLog.line("session process still alive, killing pid ${record.pid}")
                        killPid(record.pid)
                        waitForExit(killGraceMs)
                    }
                }
            }
            observe()
        } finally {
            ending.value = false
        }
    }

    /** Immediately re-checks whether the session process is still alive (used on host return). */
    public suspend fun refresh() {
        observe()
    }

    /** Reads the record, and finalizes it if its process is gone. */
    private suspend fun observe(): LiveSession? = lock.withLock {
        val session =
            withContext(io) {
                val record = records.read() ?: return@withContext null
                if (isAlive()) return@withContext record.toLive()
                finalize(record)
                null
            }
        live.value = session
        session
    }

    private suspend fun finalize(record: SessionRecord) {
        val spec = record.spec
        val logFile = File(spec.logFile)
        val seconds = ((record.lastSeen - record.startedAt) / 1000).coerceAtLeast(0)
        val sessionLog = SessionLog(logFile)
        sessionLog.line("session ended after ${seconds}s (pid ${record.pid} gone)")
        // Allow normal wineserver registry flush to finish, then sweep any hung children or zombie ghosts.
        sweepProcesses(finalizeDrainMs, sessionLog::line)
        val problem = detectProblem(record.pid, logFile, sessionLog::line)
        val ended =
            EndedSession(
                id = spec.id,
                title = spec.title,
                gameId = spec.gameId,
                startedAt = record.startedAt,
                endedAt = record.lastSeen,
                reachedDesktop = record.desktop != null,
                logFile = logFile,
                problem = problem,
                progress = record.progress,
                byPlayer = record.phase == SessionPhase.Ending || ending.value,
                childKill = detectChildKill(record),
            )
        if (spec.gameId != null && ended.reachedDesktop) {
            library.recordPlay(spec.gameId, ended.startedAt, ended.seconds)
        }
        records.delete()
        removeSessionTask()
        last.value = ended
    }

    /**
     * The session process dies without finishing its activity, so its task
     * stays in recents showing a session that is gone. Remove it.
     */
    private fun removeSessionTask() {
        clearSessionTask?.let {
            it()
            return
        }
        try {
            context?.getSystemService(ActivityManager::class.java)
                ?.appTasks
                ?.filter(SessionActivity::owns)
                ?.forEach { it.finishAndRemoveTask() }
        } catch (e: RuntimeException) {
            AmphoraLog.w("cannot remove the session task", e)
        }
    }

    /** Gets the prefix and the session's files ready. The first launch on a runtime builds the template here. */
    private suspend fun prepare(plan: Plan, target: LaunchTarget): SessionSpec {
        val spec = plan.spec
        val game = (target as? LaunchTarget.Play)?.game
        val installed =
            runtime.current
                ?: throw IOException(context.sdkString(R.string.amphora_err_runtime_removed, "Runtime was removed"))
        prefixes.prepare(
            id = game?.prefixId ?: Game.DEFAULT_PREFIX,
            runtime = installed,
            drives = plan.drives,
            windowsVersion = plan.config.windowsVersion,
        ) {
            step(
                when (it) {
                    PrepareStep.Template -> LaunchStep.Template
                    PrepareStep.Prefix -> LaunchStep.Prefix
                },
            )
        }
        return withContext(io) {
            paths.home.mkdirs()
            paths.tmp.mkdirs()
            paths.sessions.mkdirs()
            planner.prepareCacheDir(plan, game?.prefixId ?: Game.DEFAULT_PREFIX)
            var finalSpec = spec
            var replayOutcome: FossilizeReplayer.ReplayOutcome? = null
            if (game != null) {
                val readOnly = FossilizeReplayer.readOnlyPoolPaths(plan.cacheDir)
                if (readOnly.isNotEmpty() && spec.env.containsKey("FOSSILIZE_DUMP_PATH")) {
                    val updatedEnv = LinkedHashMap(spec.env)
                    updatedEnv["FOSSILIZE_DUMP_PATH_READ_ONLY"] = readOnly.joinToString(":")
                    finalSpec = spec.copy(env = updatedEnv)
                }
                replayOutcome =
                    FossilizeReplayer.prepareIfNeeded(
                        runtime = installed,
                        cacheDir = plan.cacheDir,
                        sessionEnv = finalSpec.env,
                        onStart = { step(LaunchStep.Shaders) },
                    )
            }
            SessionNetwork.writeSnapshot(context, SessionNetwork.resolvFile(File(finalSpec.prefixDir)))
            planner.cleanStaleDxvkConfig(plan)
            val log = SessionLog(File(finalSpec.logFile))
            log.start()
            log.header(finalSpec, plan.config, plan.warnings)
            context?.let { runCatching { DeviceProbe.probe(it, paths.root).logLine() }.getOrNull() }?.let { log.line("device $it") }
            replayOutcome?.let { r ->
                if (r.ran) {
                    log.line(
                        "fossilize-replay: files=${r.replayedFiles} exit=${r.exitCode} " +
                            "progress=${r.completed}/${r.total} ${r.durationMs}ms",
                    )
                } else {
                    log.line("fossilize-replay: skipped (${r.reason})")
                }
            }
            finalSpec
        }
    }

    private fun step(step: LaunchStep) {
        launching.update { it?.copy(step = step) }
    }

    private fun start(spec: SessionSpec, floodColor: Int?, hostActivity: Activity?, launchStartedAt: Long?) {
        startSession?.let {
            it(spec)
            return
        }
        val ctx = hostActivity ?: requireNotNull(context)
        val inHostTask = hostActivity != null
        val intent =
            SessionActivity.launchIntent(
                context = ctx,
                specJson = AmphoraJson.encodeToString(SessionSpec.serializer(), spec),
                floodColor = floodColor,
                launchStartedAt = launchStartedAt,
                inHostTask = inHostTask,
            )
        if (floodColor != null) {
            val options =
                ActivityOptions.makeCustomAnimation(
                    ctx,
                    R.anim.amphora_no_anim,
                    R.anim.amphora_no_anim,
                )
            ctx.startActivity(intent, options.toBundle())
            if (hostActivity != null && Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                @Suppress("DEPRECATION")
                hostActivity.overridePendingTransition(R.anim.amphora_no_anim, R.anim.amphora_no_anim)
            }
        } else {
            val options =
                ActivityOptions.makeCustomAnimation(
                    ctx,
                    R.anim.amphora_session_enter,
                    R.anim.amphora_session_hold,
                )
            ctx.startActivity(intent, options.toBundle())
        }
    }

    private suspend fun awaitRecord(id: String) {
        val deadline = System.currentTimeMillis() + reportTimeoutMs
        while (System.currentTimeMillis() < deadline) {
            val session = observe()
            if (session != null && session.id == id) return
            delay(50)
        }
        AmphoraLog.w("session $id did not report within ${reportTimeoutMs}ms")
    }

    private suspend fun waitForExit(timeoutMs: Long): Boolean {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (!isAlive()) return true
            delay(100)
        }
        return !isAlive()
    }

    private fun SessionRecord.toLive(): LiveSession = LiveSession(
        id = spec.id,
        title = spec.title,
        gameId = spec.gameId,
        pid = pid,
        startedAt = startedAt,
        phase = phase,
        desktop = desktop,
        logFile = File(spec.logFile),
    )

    /** Finalizes a session that ended while the app was not running, and sweeps leftover orphans. */
    internal suspend fun housekeeping() {
        logs.prune()
        if (observe() == null) {
            lock.withLock {
                if (launching.value == null && !ending.value && !isAlive()) {
                    withContext(io) { sweepProcesses(0L, null) }
                }
            }
        }
    }

    private companion object {
        const val POLL_LIVE_MS = 1_000L
        const val POLL_IDLE_MS = 2_500L
        const val REPORT_TIMEOUT_MS = 8_000L
        const val END_GRACE_MS = 6_000L
        const val KILL_GRACE_MS = 2_000L
        const val FORCE_KILL_SERVER_TIMEOUT_S = 2L
        const val FINALIZE_DRAIN_MS = 2_000L

        /** What every start reads: Wine's core, the x86 translator and the graphics layers. */
        const val READ_AHEAD_BYTES = 160L shl 20
        val STARTS_WITH = setOf(
            "ntdll", "win32u", "wineandroid", "wineserver", "wine", "wine64", "kernel32", "kernelbase", "user32", "gdi32", "advapi32",
            "ucrtbase", "msvcrt", "sechost", "rpcrt4", "ole32", "combase", "shell32", "shlwapi", "setupapi", "explorer", "services",
            "winevulkan", "vulkan-1", "dxgi", "d3d11", "d3d9", "libarm64ecfex", "libwow64fex", "wow64", "wow64win", "libvulkan_freedreno",
        )
    }
}
