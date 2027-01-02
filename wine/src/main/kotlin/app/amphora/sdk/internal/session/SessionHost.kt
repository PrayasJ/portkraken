package app.amphora.sdk.internal.session

import android.os.Build
import android.os.PowerManager
import android.os.PerformanceHintManager
import android.app.ActivityManager
import android.annotation.SuppressLint
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Process
import android.system.ErrnoException
import android.system.Os
import android.view.Display
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import androidx.annotation.MainThread
import androidx.annotation.StringRes
import androidx.core.content.edit
import app.amphora.sdk.internal.container.blackDesktop
import app.amphora.sdk.internal.io.writeTextAtomically
import app.amphora.sdk.R
import app.amphora.sdk.internal.AmphoraLog
import app.amphora.sdk.internal.LocaleWrap
import app.amphora.sdk.internal.driver.PictureChoice
import app.amphora.sdk.internal.driver.PictureFilter
import app.amphora.sdk.internal.driver.WineDriver
import app.amphora.sdk.internal.window.DriverPort
import app.amphora.sdk.internal.window.PresentMetrics
import app.amphora.sdk.internal.window.ScaleMode
import app.amphora.sdk.internal.window.SurfaceHost
import app.amphora.sdk.internal.window.TopView
import app.amphora.sdk.internal.window.TouchMode
import app.amphora.sdk.internal.window.TrackpadCursorState
import app.amphora.sdk.internal.window.WindowTree
import app.amphora.sdk.session.SessionPage
import app.amphora.sdk.session.SessionPhase
import app.amphora.sdk.session.SessionProgress
import app.amphora.sdk.pad.PadBook
import app.amphora.sdk.pad.PadProfile
import app.amphora.sdk.pad.PadTheme
import app.amphora.sdk.settings.Resolution
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Where a session is, as the session process sees it. */
internal enum class Stage(@get:StringRes val labelRes: Int) {
    Driver(R.string.amphora_stage_driver),
    Launch(R.string.amphora_stage_launch),
    Desktop(R.string.amphora_stage_desktop),
    GameWindow(R.string.amphora_stage_game),
    Running(R.string.amphora_stage_running),
    Ending(R.string.amphora_stage_ending),
    Failed(R.string.amphora_stage_failed),
    ;

    val booting: Boolean get() = this == Driver || this == Launch || this == Desktop || this == GameWindow
}

/** In-session performance HUD level ("display.hud"). */
internal enum class HudMode(val key: String) {
    Off("off"),
    Mini("mini"),
    Fps("fps"),
    Detail("detail"),
    ;

    /** Cycles through the visible HUD tiers when the user taps the HUD directly. */
    fun nextActive(): HudMode = when (this) {
        Off -> Mini
        Mini -> Fps
        Fps -> Detail
        Detail -> Mini
    }

    companion object {
        fun of(key: String): HudMode = entries.firstOrNull { it.key == key } ?: Off
    }
}

/** Corner where the performance HUD snaps when chosen from the session menu. */
internal enum class HudCorner {
    TopLeft,
    TopRight,
    BottomLeft,
    BottomRight,
}

/** Performance HUD background opacity preset. */
internal enum class HudOpacity(val key: String, val bgAlpha: Float, val borderAlpha: Float, val label: String) {
    Ghost("ghost", 0.30f, 0.35f, "30%"),
    Balanced("balanced", 0.58f, 0.72f, "60%"),
    Solid("solid", 0.84f, 1.0f, "85%"),
    ;

    companion object {
        fun of(key: String?): HudOpacity = entries.firstOrNull { it.key == key } ?: Balanced
    }
}

/** On-screen virtual gamepad sizing multiplier. */
internal enum class GamepadScale(val factor: Float) {
    Compact(0.85f),
    Standard(1.0f),
    Large(1.15f),
}

/** On-screen virtual gamepad surface opacity preset. */
internal enum class GamepadOpacity(val strength: Float, val label: String) {
    Subtle(0.5f, "50%"),
    Balanced(0.75f, "75%"),
    Bold(1f, "100%"),
}

internal data class SessionUi(
    val title: String,
    /** The game stops while it isn't on the screen. */
    val pauseAway: Boolean = true,
    /** The frame rate goes down before a hot device throttles. */
    val coolDown: Boolean = true,
    val gameId: String? = null,
    val iconPath: String? = null,
    val exePath: String? = null,
    val isGame: Boolean = true,
    val stage: Stage,
    val startedAt: Long,
    /** When the user tapped launch, so the boot timer runs on from the tap; [startedAt] when unknown. */
    val launchedAt: Long = startedAt,
    val desktop: Resolution,
    val scale: ScaleMode,
    val hud: HudMode = HudMode.Off,
    val hudCorner: HudCorner = HudCorner.TopRight,
    val hudOpacity: HudOpacity = HudOpacity.Balanced,
    val hudLocked: Boolean = false,
    val picture: PictureChoice = PictureChoice(),
    /** Whether finished pictures can be worked on at all, and whether the graphics driver can make some up. */
    val pictureFilter: Boolean = false,
    val canGenerate: Boolean = false,
    val touchMode: TouchMode = TouchMode.Direct,
    val virtualGamepad: Boolean = false,
    /** A controller moves the mouse, and the game shows a pointer. */
    val padPointer: Boolean = false,
    /** How controllers work in this game. */
    val padProfile: PadProfile = PadProfile(),
    val gamepadScale: GamepadScale = GamepadScale.Standard,
    val gamepadOpacity: GamepadOpacity = GamepadOpacity.Balanced,
    val padLayout: PadLayout = PadLayout(),
    val padTheme: PadTheme = PadTheme.Kraken,
    /** The on-screen buttons are being moved around; the game gets no touches meanwhile. */
    val padEditing: Boolean = false,
    val padPicked: PadPart? = null,
    val physicalGamepads: Int = 0,
    /** Everyone who plays, player 1 first. */
    val pads: List<PadSeat> = emptyList(),
    val dpi: Int,
    val runtime: String,
    val graphicsStack: String = "Turnip UBWC · SurfaceControl",
    val syncAudioStack: String = "Android fsync · AAudio",
    val logFile: File,
    val runningSince: Long? = null,
    val failure: String? = null,
    val menuOpen: Boolean = false,
    val menuHandleVisible: Boolean = true,
    /** A key for the keyboard floats over a game that starts through a launcher, until put away. */
    val keyboardKey: Boolean = false,
    val trackpadGuideVisible: Boolean = false,
) {
    val overlayVisible: Boolean get() = stage != Stage.Running || menuOpen || trackpadGuideVisible
    val virtualGamepadVisible: Boolean
        get() = stage == Stage.Running && !menuOpen && !trackpadGuideVisible && virtualGamepad
}

/**
 * The session, inside the `:wine` process: loads the driver, starts Wine,
 * builds the window tree and keeps `sessions/current.json` up to date. One
 * per process, outliving activity instances; the activity only lends it a
 * [SurfaceHost] to show the desktop in.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal object SessionHost : WindowTree.Events {
    /** Set to 1 in a game's environment for [SessionUi.keyboardKey]. */
    const val KEYBOARD_KEY = "PORTKRAKEN_KEYBOARD_KEY"

    private val scope = MainScope()

    /** Record writes, in order and off the main thread. */
    private val writer = Dispatchers.IO.limitedParallelism(1)

    private val _ui = MutableStateFlow<SessionUi?>(null)
    val ui: StateFlow<SessionUi?> = _ui.asStateFlow()

    private val _pointerCapture = MutableStateFlow(false)
    val pointerCapture: StateFlow<Boolean> = _pointerCapture.asStateFlow()
    private var captureAsked = false

    private val _textInput = MutableStateFlow(false)
    /** Whether a text box is in use, where the engine can tell. */
    val textInput: StateFlow<Boolean> = _textInput.asStateFlow()
    private var mouseHidden = false

    private val _trackpadCursor = MutableStateFlow(TrackpadCursorState(0f, 0f))
    val trackpadCursor: StateFlow<TrackpadCursorState> = _trackpadCursor.asStateFlow()

    var spec: SessionSpec? = null
        private set

    @SuppressLint("StaticFieldLeak")
    private var appContext: Context? = null

    // Built on the application context: the views outlive activity instances.
    @SuppressLint("StaticFieldLeak")
    private var tree: WindowTree? = null
    private var wine: java.lang.Process? = null

    // Read by writeRecord() and kept @Volatile so R8 cannot eliminate it in release builds.
    @Volatile
    private var sessionLock: SessionLock? = null
    private var records: SessionRecords? = null
    private var log: SessionLog? = null

    @SuppressLint("StaticFieldLeak")
    private var audio: SessionAudio? = null

    @SuppressLint("StaticFieldLeak")
    private var network: SessionNetwork? = null

    @SuppressLint("StaticFieldLeak")
    private var gamepad: SessionGamepad? = null

    // Lent by the activity between attach() and detach().
    @SuppressLint("StaticFieldLeak")
    private var surface: SurfaceHost? = null
    private var onExit: (() -> Unit)? = null
    private var phase = SessionPhase.Starting
    private var desktopSize: String? = null
    private var appContentReady = false
    private var contentFrameSeen = false
    private var bootRevealJob: Job? = null
    private var contentSettleJob: Job? = null
    private var contentLostJob: Job? = null
    private var startedAt = 0L
    private var heartbeat: Job? = null
    private var speed: Job? = null
    private var progress = SessionProgress.Starting
    private var endVeil: CompletableDeferred<Unit>? = null
    private var exitStopped: CompletableDeferred<Unit>? = null
    private var activityStarted = false

    /** Whether the game shares the screen with other apps. */
    @Volatile
    var windowed = false
    private val presentDrainBuf = LongArray(128)

    val active: Boolean get() = spec != null

    /** The view keys and the soft keyboard go to. */
    val focusTarget: View? get() = tree?.focusTarget

    /** The player is done typing into the launcher: its keyboard key goes away for this session. */
    fun hideKeyboardKey() = _ui.update { it?.copy(keyboardKey = false) }

    /** Turns the desktop into a text editor for the soft keyboard, or back. Returns the view to restart input on. */
    @MainThread
    fun softKeyboard(on: Boolean): View? {
        val tree = tree ?: return null
        tree.softKeyboard = on
        return tree.focusTarget
    }

    @MainThread
    fun attach(surface: SurfaceHost, onExit: () -> Unit) {
        this.surface = surface
        this.onExit = onExit
        surface.mode = _ui.value?.scale ?: ScaleMode.Fit
        surface.letterboxTouchHandler = { event -> tree?.handleLetterboxTouch(event) ?: false }
        tree?.top?.let(surface::show)
        audio?.onForeground()
    }

    @MainThread
    fun presentMetrics(): PresentMetrics {
        val host = surface ?: return PresentMetrics.Idle
        val drained = WineDriver.drainPresents(presentDrainBuf)
        for (i in 0 until drained) host.recordPresent(presentDrainBuf[i])
        return host.presentMetrics()
    }

    /**
     * Notes in [file] how fast the game runs at this picture size, for the app to choose the size of its next start.
     * The slower quarter counts: menus and pauses between scenes would make a slow game look smooth.
     */
    private fun measure(file: File, desktop: Resolution) {
        speed?.cancel()
        speed = scope.launch {
            val seen = ArrayList<Float>()
            var still = 0
            val notes = PlayNotes(startedAt, SPEED_EVERY_MS)
            val report = appContext?.let { File(it.filesDir, "$REPORT_DIR/${file.name}") }
            while (isActive) {
                delay(SPEED_EVERY_MS)
                val ui = _ui.value ?: continue
                val since = ui.runningSince ?: continue
                if (ui.stage != Stage.Running || ui.menuOpen || ui.padEditing || !activityStarted) continue
                val fps = presentMetrics().fps
                if (fps >= 1f && progress != SessionProgress.Picture) reached(SessionProgress.Picture)
                // Loading and the first shaders say nothing about the game.
                if (System.currentTimeMillis() - since < SPEED_AFTER_MS) continue
                appContext?.let { context ->
                    val now = withContext(Dispatchers.IO) { readBatteryTelemetry(context) }
                    notes.look(fps, now.tempC, now.percent, now.onAc, now.powerWatts)
                }
                if (report != null && notes.seconds >= REPORT_LEAST && notes.seconds % REPORT_EVERY < SPEED_EVERY_MS / 1000) keep(report, notes.line("$desktop"))
                if (fps < 1f) {
                    // No picture for this long: the graphics driver gave up, which big pictures make more likely.
                    // Old games that draw without 3D never have frames to count, and are fine.
                    if (++still == STILL_LIMIT && (progress == SessionProgress.Picture || driverFailed())) {
                        reached(SessionProgress.Frozen)
                        note(file, desktop, 1f)
                    }
                    continue
                }
                still = 0
                // A game held back by a low limit says nothing about what a smaller picture would gain.
                // At 60 or more it still shows whether the game is smooth.
                if (heatLimit > 0 || (spec?.frameRate?.toIntOrNull() ?: 60) < 60) continue
                seen += fps
                if (seen.size >= SPEED_LEAST && seen.size % 10 == 0) {
                    note(file, desktop, seen.sorted()[seen.size / 4])
                    appContext?.let { context ->
                        withContext(Dispatchers.IO) {
                            try {
                                // As it is now: a device takes minutes to get warm.
                                readBatteryTempC(context)?.let { heat -> File(context.filesDir, HEAT_DIR).mkdirs(); File(context.filesDir, "$HEAT_DIR/${file.name}").writeText("$heat") }
                            } catch (_: IOException) {
                                // The next start goes by speed alone.
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun keep(report: File, line: String) = withContext(Dispatchers.IO) {
        try {
            report.parentFile?.mkdirs()
            writeTextAtomically(report, PlayNotes.into(if (report.exists()) report.readLines() else emptyList(), line).joinToString("\n"))
        } catch (e: IOException) {
            AmphoraLog.w("play report not kept", e)
        }
    }

    private suspend fun driverFailed(): Boolean {
        val log = spec?.logFile ?: return false
        return withContext(Dispatchers.IO) {
            try {
                File(log).useLines { lines -> lines.any { ":err:vulkan:" in it } }
            } catch (_: IOException) {
                false
            }
        }
    }

    private fun reached(now: SessionProgress) {
        progress = now
        writeRecord()
    }

    private suspend fun note(file: File, desktop: Resolution, fps: Float) = withContext(Dispatchers.IO) {
        try {
            file.parentFile?.mkdirs()
            val others = if (file.exists()) file.readLines().filter { it.isNotBlank() && !it.startsWith("$desktop ") } else emptyList()
            file.writeText((others + String.format(java.util.Locale.ROOT, "%s %.1f", desktop, fps)).joinToString("\n"))
        } catch (e: IOException) {
            AmphoraLog.w("speed not noted", e)
        }
    }

    @MainThread
    fun onForeground() {
        audio?.onForeground()
    }

    @MainThread
    fun onActivityStarted() {
        activityStarted = true
        resume()
        restPads()
    }

    @MainThread
    fun onActivityStopped() {
        activityStarted = false
        restPads()
        exitStopped?.complete(Unit)
        pauseSoon()
    }

    private var pausing: Job? = null
    private var paused: List<Int> = emptyList()

    /** Stops the game's processes once it has been away a moment: a dialog or a turn of the screen is no reason. */
    private fun pauseSoon() {
        pausing?.cancel()
        val spec = spec ?: return
        pausing = scope.launch {
            delay(PAUSE_AFTER_MS)
            val ui = _ui.value ?: return@launch
            if (activityStarted || !ui.pauseAway || ui.stage != Stage.Running) return@launch
            val pids = withContext(Dispatchers.IO) { gamePids(spec) }
            // It may have come back, or ended, while they were looked for.
            if (activityStarted || _ui.value?.stage != Stage.Running) return@launch
            GameProcesses.signal(pids, GameProcesses.SIGSTOP)
            paused = pids
            log?.line("paused ${pids.size} processes: the game is not on the screen")
        }
    }

    private fun resume() {
        pausing?.cancel()
        pausing = null
        if (paused.isEmpty()) return
        GameProcesses.signal(paused, GameProcesses.SIGCONT)
        log?.line("resumed ${paused.size} processes")
        paused = emptyList()
    }

    private fun gamePids(spec: SessionSpec): List<Int> {
        val own = appContext?.getSystemService(ActivityManager::class.java)?.runningAppProcesses.orEmpty().map { it.pid }
        return WineProcesses.find(protectedPids = own.toSet() + Process.myPid(), prefixRoot = File(spec.prefixDir)).map { it.pid }
    }

    @MainThread
    fun setPauseAway(on: Boolean) {
        keep { putBoolean(KEY_PAUSE + _ui.value?.gameId, on) }
        _ui.update { it?.copy(pauseAway = on) }
    }

    @MainThread
    fun setCoolDown(on: Boolean) {
        keep { putBoolean(KEY_COOL + _ui.value?.gameId, on) }
        _ui.update { it?.copy(coolDown = on) }
        if (!on) holdTo(0)
    }

    /** The limit that heat asks for now, 0 for none. */
    private var heatLimit = 0
    private var care: Job? = null

    private fun holdTo(limit: Int) {
        if (limit == heatLimit) return
        heatLimit = limit
        log?.line(if (limit == 0) "heat: no limit any more" else "heat: held to at most $limit a second")
        applyPicture()
    }

    /** While the game runs: follows the device's heat, and tells Android how hard the game works. */
    private fun takeCare(context: Context, spec: SessionSpec) {
        care?.cancel()
        val power = context.getSystemService(PowerManager::class.java)
        val hints = FrameHints(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(PerformanceHintManager::class.java) else null,
        ) { log?.line(it) }
        val heat = HeatSteps()
        care = scope.launch {
            try {
                var turn = 0
                var pids = emptyList<Int>()
                while (isActive) {
                    delay(HINT_EVERY_MS)
                    val ui = _ui.value ?: continue
                    if (ui.stage != Stage.Running || !activityStarted) continue
                    // Android answers about headroom at most about once a second.
                    if (turn % HEAT_TURNS == 0 && ui.coolDown && power != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        holdTo(heat.look(power.currentThermalStatus, power.getThermalHeadroom(HEADROOM_AHEAD_S), screenRate() ?: 60f))
                    }
                    val fps = presentMetrics().fps
                    val rate = listOfNotNull(spec.frameRate.toIntOrNull()?.toFloat(), heatLimit.takeIf { it > 0 }?.toFloat(), screenRate()).minOrNull() ?: 0f
                    val ticks = withContext(Dispatchers.IO) {
                        if (turn % HEAT_TURNS == 0) pids = gamePids(spec)
                        GameProcesses.threadTicks(pids)
                    }
                    hints.look(ticks, fps, rate)
                    turn++
                }
            } finally {
                hints.close()
            }
        }
    }

    private fun screenRate(): Float? = appContext?.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)?.mode?.refreshRate

    @MainThread
    fun detach(surface: SurfaceHost) {
        if (this.surface !== surface) return
        surface.letterboxTouchHandler = null
        surface.clear()
        this.surface = null
        onExit = null
    }

    /** The app's own page of the menu. */
    var page: SessionPage? = null
        private set

    private fun makePage(context: Context, name: String, log: SessionLog): SessionPage? = try {
        (Class.forName(name).getConstructor(Context::class.java).newInstance(context) as SessionPage).also { it.begin(log::line) }
    } catch (e: ReflectiveOperationException) {
        AmphoraLog.w("no page $name", e)
        null
    }

    /** Starts the session described by [spec]. Once per process. */
    @MainThread
    fun begin(context: Context, spec: SessionSpec, screenWidth: Int, screenHeight: Int, launchedAt: Long? = null) {
        check(this.spec == null) { "session already running in this process" }
        val app = context.applicationContext
        val strings = LocaleWrap.wrap(app)
        this.appContext = app
        this.spec = spec
        _textInput.value = false
        appContentReady = false
        progress = SessionProgress.Starting
        contentFrameSeen = false
        bootRevealJob?.cancel()
        bootRevealJob = null
        contentSettleJob?.cancel()
        contentSettleJob = null
        contentLostJob?.cancel()
        contentLostJob = null
        startedAt = System.currentTimeMillis()
        val log = SessionLog(File(spec.logFile)).also { this.log = it }
        page = spec.page?.let { makePage(app, it, log) }
        SessionService.start(app)
        audio = SessionAudio(app, log::line) { windowed }.also { it.acquire() }
        network = SessionNetwork(app, SessionNetwork.resolvFile(File(spec.prefixDir)), log::line).also { it.start() }
        val desktop = spec.desktop
        val kept = app.getSharedPreferences(UX_PREFS, Context.MODE_PRIVATE)
        val scale = ScaleMode.of(kept.getString(KEY_SCALE + spec.gameId, null) ?: spec.scale)
        val hud = HudMode.of(kept.getString(KEY_HUD, null) ?: spec.hud)
        val touchMode = TouchMode.of(spec.touchMode)
        _trackpadCursor.value = TrackpadCursorState(desktop.width / 2f, desktop.height / 2f)
        val tuDebug = spec.env["TU_DEBUG"].orEmpty()
        val graphicsStack =
            if (tuDebug.contains("noubwc", ignoreCase = true)) {
                "Turnip · SurfaceControl"
            } else {
                "Turnip UBWC · SurfaceControl"
            }
        val syncStack = if (spec.env["WINEFSYNC"] == "0") "wineserver" else "Android fsync"
        val syncAudioStack = "$syncStack · AAudio"
        val uxPrefs = app.getSharedPreferences(UX_PREFS, Context.MODE_PRIVATE)
        val menuHandleVisible = uxPrefs.getBoolean(KEY_MENU_HANDLE_VISIBLE, true)
        val hudOpacity = HudOpacity.of(uxPrefs.getString(KEY_HUD_OPACITY, null))
        val hudLocked = uxPrefs.getBoolean(KEY_HUD_LOCKED, false)
        _ui.value =
            SessionUi(
                title = spec.title,
                gameId = spec.gameId,
                iconPath = spec.iconPath,
                exePath = spec.exePath,
                isGame = spec.gameId != null,
                stage = Stage.Driver,
                startedAt = startedAt,
                launchedAt = launchedAt?.takeIf { it in (startedAt - MAX_LAUNCH_LEAD_MS)..startedAt } ?: startedAt,
                desktop = desktop,
                scale = scale,
                hud = hud,
                hudOpacity = hudOpacity,
                hudLocked = hudLocked,
                picture = PictureChoice(spec.sharp, spec.steady, spec.generate),
                touchMode = touchMode,
                dpi = spec.dpi,
                runtime = spec.runtimeName,
                graphicsStack = graphicsStack,
                syncAudioStack = syncAudioStack,
                logFile = File(spec.logFile),
                menuHandleVisible = menuHandleVisible,
                keyboardKey = spec.env[KEYBOARD_KEY] == "1",
                // A game with Steam beside it would lose its connection while stopped.
                pauseAway = kept.getBoolean(KEY_PAUSE + spec.gameId, spec.env["PROTON_DISABLE_LSTEAMCLIENT"] != "1"),
                coolDown = kept.getBoolean(KEY_COOL + spec.gameId, true),
                hudCorner = HudCorner.entries.firstOrNull { it.name == kept.getString(KEY_HUD_CORNER, null) } ?: HudCorner.TopRight,
                gamepadScale = GamepadScale.entries.firstOrNull { it.name == kept.getString(KEY_PAD_SCALE, null) } ?: GamepadScale.Standard,
                gamepadOpacity = GamepadOpacity.entries.firstOrNull { it.name == kept.getString(KEY_PAD_OPACITY, null) } ?: GamepadOpacity.Balanced,
                // A game nobody arranged the buttons in starts with the last arrangement made.
                padTheme = PadTheme.chosen(app),
                padLayout = PadLayout.decode(kept.getString(KEY_PAD_LAYOUT + spec.gameId, null) ?: kept.getString(KEY_PAD_LAYOUT, null)),
            )
        surface?.mode = scale
        log.line("session process pid ${Process.myPid()}, screen ${screenWidth}x$screenHeight, desktop $desktop")

        scope.launch {
            val lock = SessionLock(File(spec.lockFile))
            try {
                withContext(Dispatchers.IO) { lock.hold() }
            } catch (e: IOException) {
                return@launch fail(strings.getString(R.string.amphora_err_lock_session, e.message ?: ""), e)
            }
            sessionLock = lock
            records = SessionRecords(File(spec.recordFile))
            writeRecord()
            heartbeat =
                scope.launch {
                    while (isActive) {
                        delay(HEARTBEAT_MS)
                        writeRecord()
                        applyPicture()
                    }
                }

            spec.gameId?.let { measure(File(context.filesDir, "$SPEED_DIR/$it"), desktop) }
            takeCare(app, spec)

            try {
                withContext(Dispatchers.IO) { WineDriver.load(File(spec.unixLibDir)) }
            } catch (e: UnsatisfiedLinkError) {
                return@launch fail(strings.getString(R.string.amphora_err_load_driver, e.message ?: ""), e)
            } catch (e: SecurityException) {
                return@launch fail(strings.getString(R.string.amphora_err_load_driver, e.message ?: ""), e)
            }
            if (PictureFilter.ready) {
                applyPicture()
                val generates = withContext(Dispatchers.IO) { PictureFilter.generates }
                _ui.update { it?.copy(pictureFilter = true, canGenerate = generates) }
            }
            val tree =
                WindowTree(
                    context.applicationContext,
                    DriverPort.Native,
                    desktop.width,
                    desktop.height,
                    this@SessionHost,
                    spec.frameRate.toIntOrNull(),
                )
            this@SessionHost.tree = tree
            tree.touchMode = _ui.value?.touchMode ?: touchMode
            val ipcSocket =
                "amphora-wine-${context.packageName}-${Process.myPid()}".takeIf { name ->
                    try {
                        Os.setenv(IPC_SOCKET_ENV, name, true)
                        true
                    } catch (e: ErrnoException) {
                        AmphoraLog.w("failed to set $IPC_SOCKET_ENV", e)
                        false
                    }
                }
            WineDriver.start(tree)
            gamepad =
                SessionGamepad(
                    context = app,
                    log = log::line,
                    book = { PadBook.read(app) },
                    keepBook = { PadBook.write(app, it) },
                    watchBook = { changed -> PadBook.watch(app, changed) },
                    onSeatsChanged = { pads -> _ui.update { it?.copy(pads = pads) } },
                    onPhysicalCountChanged = { count ->
                        val before = _ui.value?.physicalGamepads ?: 0
                        _ui.update { it?.copy(physicalGamepads = count) }
                        if ((before == 0) != (count == 0)) followControllers()
                    },
                    profile = (spec.gameId?.let { PadProfile.of(app, it) } ?: PadProfile()).also { profile -> _ui.update { it?.copy(padProfile = profile) } },
                    deskPort = padDesk,
                ).also { it.start() }
            // Before the game starts: many only look for controllers then.
            padFollows = true
            followControllers()
            stage(Stage.Launch)

            // Before Wine, so that it is the oldest of the session's child processes.
            withContext(Dispatchers.IO) {
                ChildWatch.start(spec.recordFile, spec.id, log::line) { _ui.value?.stage == Stage.Ending }
            }

            val process =
                try {
                    withContext(Dispatchers.IO) { startWine(spec, ipcSocket) }
                } catch (e: IOException) {
                    return@launch fail(strings.getString(R.string.amphora_err_start_wine, e.message ?: ""), e)
                }
            wine = process
            log.line("wine started")
            if (_ui.value?.stage == Stage.Launch) stage(Stage.Desktop)
            val code = withContext(Dispatchers.IO) { process.waitFor() }
            onWineExited(code)
        }
    }

    private fun startWine(spec: SessionSpec, ipcSocket: String?): java.lang.Process = ProcessBuilder(spec.argv())
        .also { blackDesktop(File(spec.prefixDir, "user.reg")) }
        .directory(File(spec.workingDir))
        .redirectErrorStream(true)
        .redirectOutput(ProcessBuilder.Redirect.appendTo(File(spec.logFile)))
        .apply {
            environment().putAll(spec.env)
            environment()[WineProcesses.SESSION_ID_ENV] = spec.id
            if (ipcSocket != null) environment()[IPC_SOCKET_ENV] = ipcSocket
        }.start()

    private suspend fun onWineExited(code: Int) {
        log?.line("wine exited with code $code")
        val stage = _ui.value?.stage
        if (stage != null && stage.booting) {
            val message =
                appContext?.let { LocaleWrap.wrap(it).getString(R.string.amphora_err_wine_exited_early, code) }
                    ?: "Wine exited (code $code) before showing a desktop. Check the log for details."
            fail(message, null)
            return
        }
        // The driver exits the process when the desktop disconnects; this is the fallback.
        delay(EXIT_GRACE_MS)
        log?.line("still running ${EXIT_GRACE_MS}ms after wine exited; cleaning up and exiting")
        spec?.let { s ->
            withContext(Dispatchers.IO) {
                WineProcesses.sweep(
                    context = appContext,
                    prefixRoot = File(s.prefixDir),
                    runtimeRoot = runtimeRootOf(s),
                    log = log?.let { l -> { msg -> l.line(msg) } },
                )
            }
        }
        exit()
    }

    // WindowTree.Events

    override fun onDesktop(view: TopView) {
        surface?.show(view)
        spec?.let { WineDriver.wine_config_changed(it.dpi) }
    }

    override fun onDesktopSized(width: Int, height: Int) {
        desktopSize = "${width}x$height"
        if (phase == SessionPhase.Starting) phase = SessionPhase.Running
        log?.line("desktop ${width}x$height")
        val waitForGame = spec?.gameId != null && !appContentReady
        _ui.update {
            if (it == null) return@update null
            val nextStage =
                when {
                    !it.stage.booting -> it.stage
                    waitForGame -> Stage.GameWindow
                    else -> Stage.Running
                }
            it.copy(
                stage = nextStage,
                desktop = Resolution(width, height),
                runningSince =
                if (nextStage == Stage.Running) it.runningSince ?: System.currentTimeMillis() else it.runningSince,
            )
        }
        if (waitForGame && bootRevealJob == null) {
            bootRevealJob =
                scope.launch {
                    delay(APP_CONTENT_TIMEOUT_MS)
                    if (!appContentReady) {
                        log?.line("app window timeout; revealing desktop")
                        revealRunning()
                    }
                }
        }
        writeRecord()
    }

    override fun onAppContentLost() {
        if (contentLostJob != null) return
        log?.line("app window gone; waiting to see if another opens")
        contentLostJob =
            scope.launch {
                // A store's launcher closes a window long before the next one opens; its game says how long to wait.
                delay(spec?.env?.get(WINDOW_WAIT)?.toLongOrNull() ?: APP_CONTENT_LOST_TIMEOUT_MS)
                val strings = appContext?.let(LocaleWrap::wrap) ?: return@launch
                log?.line("no window came back; ending the session")
                fail(strings.getString(R.string.amphora_err_app_window_lost), null)
            }
    }

    override fun onAppContentRestored() {
        contentLostJob?.cancel()
        contentLostJob = null
        log?.line("app window back")
    }

    override fun onAppContentReady() {
        if (appContentReady) return
        appContentReady = true
        bootRevealJob?.cancel()
        bootRevealJob = null
        log?.line("app window ready")
        if (progress == SessionProgress.Starting) reached(SessionProgress.Window)
        if (desktopSize != null) {
            // When wineandroid.so reports the first 3D frame directly, wait for it (with a safe
            // fallback cap) so BootScreen opens onto a real rendered frame instead of a dark swapchain.
            val settleMs =
                when {
                    contentFrameSeen -> CONTENT_SETTLE_GDI_MS
                    WineDriver.supportsNativePresents() -> CONTENT_SETTLE_3D_NATIVE_MS
                    else -> CONTENT_SETTLE_3D_MS
                }
            scheduleContentReveal(settleMs)
        }
    }

    private fun scheduleContentReveal(delayMs: Long) {
        contentSettleJob?.cancel()
        contentSettleJob =
            scope.launch {
                delay(delayMs)
                revealRunning()
            }
    }

    private fun revealRunning() {
        _ui.update {
            if (it == null || !it.stage.booting) return@update it
            it.copy(
                stage = Stage.Running,
                runningSince = it.runningSince ?: System.currentTimeMillis(),
            )
        }
    }

    override fun onPointerCapture(capture: Boolean) {
        log?.line("pointer capture=$capture")
        captureAsked = capture
        _pointerCapture.value = captureAsked || mouseHidden
    }

    override fun onMouseHidden(hidden: Boolean) {
        if (mouseHidden == hidden) return
        log?.line("mouse without a pointer=$hidden")
        mouseHidden = hidden
        _pointerCapture.value = captureAsked || mouseHidden
    }

    override fun onTextInput(on: Boolean) {
        log?.line("text box=$on")
        _textInput.value = on
    }

    override fun onGamepadRumble(id: Int, lowFreq: Int, highFreq: Int, durationMs: Int) {
        gamepad?.onRumble(id, lowFreq, highFreq, durationMs)
    }

    override fun onFramePresented() {
        if (!WineDriver.supportsNativePresents()) surface?.recordPresent()
        if (!contentFrameSeen) {
            contentFrameSeen = true
            if (appContentReady && desktopSize != null && _ui.value?.stage?.booting == true) {
                scheduleContentReveal(CONTENT_SETTLE_GDI_MS)
            }
        }
    }

    override fun onPresentMetricsReset() {
        WineDriver.drainPresents(presentDrainBuf)
        surface?.resetPresentMetrics()
    }

    override fun onTrackpadCursor(state: TrackpadCursorState) {
        _trackpadCursor.value = state
    }

    /** The keys and the mouse that a controller's profile turns it into. */
    private val padDesk = object : DeskPort {
        override fun key(code: Int, down: Boolean) {
            val tree = tree ?: return
            val now = System.currentTimeMillis()
            tree.key(tree.desktop?.hwnd ?: return, KeyEvent(now, now, if (down) KeyEvent.ACTION_DOWN else KeyEvent.ACTION_UP, code, 0))
        }

        override fun move(dx: Int, dy: Int, buttons: Int) = mouse(dx, dy, MotionEvent.ACTION_HOVER_MOVE, buttons, 0)
        override fun press(buttons: Int, down: Boolean) = mouse(0, 0, if (down) MotionEvent.ACTION_BUTTON_PRESS else MotionEvent.ACTION_BUTTON_RELEASE, buttons, 0)
        override fun wheel(steps: Int, buttons: Int) = mouse(0, 0, MotionEvent.ACTION_SCROLL, buttons, steps)

        private fun mouse(dx: Int, dy: Int, action: Int, buttons: Int, steps: Int) {
            val hidden = tree?.padMouse(dx, dy, action, buttons, steps) ?: return
            if (_ui.value?.padPointer == hidden) _ui.update { it?.copy(padPointer = !hidden) }
        }
    }

    /** With the menu open or the game out of sight, controllers hold nothing. */
    private fun restPads() {
        gamepad?.rest(!activityStarted || _ui.value?.menuOpen == true)
    }

    // Physical gamepad forwarding from SessionActivity

    fun dispatchGamepadKey(event: KeyEvent): Boolean = gamepad?.dispatchKeyEvent(event) ?: false

    fun dispatchGamepadMotion(event: MotionEvent): Boolean = gamepad?.dispatchGenericMotionEvent(event) ?: false

    @MainThread
    fun movePadUp(seat: Int) {
        gamepad?.moveUp(seat)
    }

    // Virtual / deterministic test input helpers (used by debug builds and future virtual pad)

    fun connectVirtualGamepad(id: Int, name: String, hasRumble: Boolean): Boolean =
        gamepad?.connectVirtual(id, name, hasRumble) ?: false

    @Suppress("LongParameterList")
    fun updateVirtualGamepad(
        id: Int,
        buttons: Int,
        lx: Int,
        ly: Int,
        rx: Int,
        ry: Int,
        lt: Int,
        rt: Int,
        hatX: Int,
        hatY: Int,
    ): Boolean = gamepad?.updateVirtual(id, buttons, lx, ly, rx, ry, lt, rt, hatX, hatY) ?: false

    fun disconnectVirtualGamepad(id: Int) {
        gamepad?.disconnectVirtual(id)
    }

    fun injectRelativeMouse(dx: Int, dy: Int, buttons: Int, action: Int, vscroll: Int): Boolean {
        val targetHwnd = tree?.desktop?.hwnd ?: 0
        return tree?.relativeMotion(targetHwnd, action, dx, dy, buttons, vscroll) ?: false
    }

    // Menu & Live Controls

    /** Remembers a choice from the menu for the next session. */
    private fun keep(change: android.content.SharedPreferences.Editor.() -> Unit) {
        appContext?.getSharedPreferences(UX_PREFS, Context.MODE_PRIVATE)?.edit(action = change)
    }

    /** Whether the on-screen buttons come and go with the controllers; not before the session is up or while it ends. */
    private var padFollows = false

    /** The on-screen buttons show while no controller is connected, unless the player turned them off in this game. */
    private fun followControllers() {
        if (!padFollows) return
        val prefs = appContext?.getSharedPreferences(UX_PREFS, Context.MODE_PRIVATE) ?: return
        val ui = _ui.value ?: return
        showVirtualGamepad(ui.physicalGamepads == 0 && prefs.getBoolean(KEY_PAD + ui.gameId, true))
    }

    @MainThread
    fun setScale(mode: ScaleMode) {
        surface?.mode = mode
        keep { putString(KEY_SCALE + _ui.value?.gameId, mode.key) }
        _ui.update { it?.copy(scale = mode) }
    }

    /** Changes what is done with the pictures, at once, and has the app remember it for this game. */
    @MainThread
    fun setPicture(choice: PictureChoice) {
        _ui.update { it?.copy(picture = choice) }
        applyPicture()
        val app = appContext ?: return
        val id = spec?.gameId ?: return
        scope.launch(Dispatchers.IO) { PictureFilter.note(File(app.filesDir, "$PICTURE_DIR/$id"), choice) }
    }

    /** Changes how controllers work, at once, and has the app remember it for this game. */
    @MainThread
    fun setPadProfile(profile: PadProfile) {
        _ui.update { it?.copy(padProfile = profile) }
        gamepad?.change(profile)
        val app = appContext ?: return
        val id = spec?.gameId ?: return
        scope.launch(padNotes) {
            try {
                File(app.filesDir, PAD_DIR).mkdirs()
                File(app.filesDir, "$PAD_DIR/$id").writeText(profile.write())
            } catch (e: IOException) {
                AmphoraLog.w("the controller's profile isn't kept", e)
            }
        }
    }

    /** The screen's size and rate may have changed since the last time. */
    @MainThread
    fun applyPicture() {
        val choice = _ui.value?.picture ?: return
        val display = appContext?.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY) ?: return
        // Not the display's own refreshRate: that is what Android wants this app to draw at, 40 on a screen at 120.
        val mode = display.mode
        PictureFilter.set(choice, maxOf(mode.physicalWidth, mode.physicalHeight), minOf(mode.physicalWidth, mode.physicalHeight), mode.refreshRate, heatLimit)
    }

    @MainThread
    fun setHud(mode: HudMode) {
        keep { putString(KEY_HUD, mode.key) }
        _ui.update { it?.copy(hud = mode) }
    }

    @MainThread
    fun cycleHudMode() {
        _ui.value?.let { setHud(it.hud.nextActive()) }
    }

    @MainThread
    fun setHudCorner(corner: HudCorner) {
        keep { putString(KEY_HUD_CORNER, corner.name) }
        _ui.update { it?.copy(hudCorner = corner) }
    }

    @MainThread
    fun setHudOpacity(opacity: HudOpacity) {
        appContext?.getSharedPreferences(UX_PREFS, Context.MODE_PRIVATE)?.edit {
            putString(KEY_HUD_OPACITY, opacity.key)
        }
        _ui.update { it?.copy(hudOpacity = opacity) }
    }

    @MainThread
    fun setHudLocked(locked: Boolean) {
        appContext?.getSharedPreferences(UX_PREFS, Context.MODE_PRIVATE)?.edit {
            putBoolean(KEY_HUD_LOCKED, locked)
        }
        _ui.update { it?.copy(hudLocked = locked) }
    }

    @MainThread
    fun setMenuHandleVisible(visible: Boolean) {
        appContext?.getSharedPreferences(UX_PREFS, Context.MODE_PRIVATE)?.edit {
            putBoolean(KEY_MENU_HANDLE_VISIBLE, visible)
        }
        _ui.update { it?.copy(menuHandleVisible = visible) }
    }

    @MainThread
    fun setTouchMode(mode: TouchMode) {
        val previous = _ui.value?.touchMode
        tree?.touchMode = mode
        var showGuide = false
        if (mode == TouchMode.Trackpad && previous != TouchMode.Trackpad) {
            val prefs = appContext?.getSharedPreferences(UX_PREFS, Context.MODE_PRIVATE)
            if (prefs != null && !prefs.getBoolean(KEY_TRACKPAD_GUIDE_SHOWN, false)) {
                prefs.edit { putBoolean(KEY_TRACKPAD_GUIDE_SHOWN, true) }
                showGuide = true
            }
        }
        _ui.update { ui ->
            ui?.copy(
                touchMode = mode,
                trackpadGuideVisible = ui.trackpadGuideVisible || showGuide,
            )
        }
    }

    @MainThread
    fun dismissTrackpadGuide() {
        _ui.update { it?.copy(trackpadGuideVisible = false) }
    }

    @MainThread
    fun setVirtualGamepad(enabled: Boolean) {
        val current = _ui.value?.virtualGamepad ?: false
        if (enabled == current) return
        // With a controller connected, turning them on or off is for now and not for the next time.
        if (_ui.value?.physicalGamepads == 0) keep { putBoolean(KEY_PAD + _ui.value?.gameId, enabled) }
        showVirtualGamepad(enabled)
    }

    @MainThread
    private fun showVirtualGamepad(enabled: Boolean) {
        if (enabled == (_ui.value?.virtualGamepad ?: false)) return
        if (enabled) {
            if (connectVirtualGamepad(OVERLAY_GAMEPAD_ID, OVERLAY_GAMEPAD_NAME, hasRumble = false)) {
                _ui.update { it?.copy(virtualGamepad = true) }
            }
        } else {
            disconnectVirtualGamepad(OVERLAY_GAMEPAD_ID)
            _ui.update { it?.copy(virtualGamepad = false, padEditing = false, padPicked = null) }
        }
    }

    /** Starts or ends moving the on-screen buttons around. */
    @MainThread
    fun editPad(on: Boolean) {
        _ui.update { it?.copy(padEditing = on && it.virtualGamepad, padPicked = null, menuOpen = false) }
        restPads()
    }

    @MainThread
    fun pickPad(part: PadPart?) {
        _ui.update { it?.copy(padPicked = part) }
    }

    @MainThread
    fun changePad(layout: PadLayout) {
        keep {
            putString(KEY_PAD_LAYOUT + _ui.value?.gameId, layout.encode())
            putString(KEY_PAD_LAYOUT, layout.encode())
        }
        _ui.update { it?.copy(padLayout = layout) }
    }

    @MainThread
    fun setPadTheme(theme: PadTheme) {
        appContext?.let { PadTheme.choose(it, theme) }
        _ui.update { it?.copy(padTheme = theme) }
    }

    @MainThread
    fun resizePad(part: PadPart, by: Float) {
        val layout = _ui.value?.padLayout ?: return
        val change = layout.of(part)
        val size = Math.round((change.size + by) * 10) / 10f
        changePad(layout.with(part, change.copy(size = size.coerceIn(PadLayout.SMALLEST, PadLayout.BIGGEST))))
    }

    @MainThread
    fun setGamepadScale(scale: GamepadScale) {
        keep { putString(KEY_PAD_SCALE, scale.name) }
        _ui.update { it?.copy(gamepadScale = scale) }
    }

    @MainThread
    fun setGamepadOpacity(opacity: GamepadOpacity) {
        keep { putString(KEY_PAD_OPACITY, opacity.name) }
        _ui.update { it?.copy(gamepadOpacity = opacity) }
    }

    /** Sends a synthetic PC shortcut keypress (press + brief hold + release) to the Wine desktop. */
    @MainThread
    fun sendShortcutKey(keyCode: Int, metaState: Int = 0) {
        val tree = tree ?: return
        val hwnd = tree.desktop?.hwnd ?: return
        val altHeld = (metaState and KeyEvent.META_ALT_ON) != 0
        val now = System.currentTimeMillis()
        if (altHeld) {
            tree.key(hwnd, KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ALT_LEFT, 0, metaState))
        }
        tree.key(hwnd, KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, metaState))
        scope.launch {
            delay(SHORTCUT_RELEASE_MS)
            val currentTree = this@SessionHost.tree ?: return@launch
            val upTime = System.currentTimeMillis()
            currentTree.key(hwnd, KeyEvent(now, upTime, KeyEvent.ACTION_UP, keyCode, 0, metaState))
            if (altHeld) {
                currentTree.key(hwnd, KeyEvent(now, upTime, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ALT_LEFT, 0, 0))
            }
        }
    }

    fun updateOverlayGamepad(pad: PadReport) {
        fun stick(v: Float, up: Boolean = false) = SessionGamepad.scaleStick(v, 0f, invert = up)
        updateVirtualGamepad(
            OVERLAY_GAMEPAD_ID, pad.buttons, stick(pad.lx), stick(pad.ly, up = true), stick(pad.rx), stick(pad.ry, up = true),
            if (pad.lt) TRIGGER_FULL else 0, if (pad.rt) TRIGGER_FULL else 0, pad.hatX, pad.hatY,
        )
    }

    fun toggleMenu() {
        _ui.update { ui ->
            when {
                ui == null -> null
                ui.padEditing -> ui.copy(padEditing = false, padPicked = null)
                ui.stage == Stage.Running -> ui.copy(menuOpen = !ui.menuOpen)
                else -> ui
            }
        }
        restPads()
    }

    fun closeMenu() {
        _ui.update { it?.copy(menuOpen = false) }
        restPads()
    }

    /** Ends the session: `wineserver -k`, and the driver takes the process down when the desktop goes. */
    fun end() {
        val spec = spec ?: return exit()
        val current = _ui.value ?: return exit()
        // A stopped process can't close by itself.
        resume()
        care?.cancel()
        if (current.stage == Stage.Ending) return
        if (current.stage == Stage.Failed) return exit()
        if (current.virtualGamepad) {
            disconnectVirtualGamepad(OVERLAY_GAMEPAD_ID)
            _ui.update { it?.copy(virtualGamepad = false) }
        }
        val veil = CompletableDeferred<Unit>().also { endVeil = it }
        stage(Stage.Ending)
        phase = SessionPhase.Ending
        val recordJob = writeRecord()
        log?.line("end requested in the session")
        page?.end()
        scope.launch {
            // Wine's driver `_exit`s the process as soon as the desktop goes. Cover the game
            // first, then let SessionActivity finish cleanly while :wine is still alive so
            // MainActivity takes the screen with zero black window-death gap; kill Wine right after.
            withTimeoutOrNull(END_VEIL_TIMEOUT_MS) { veil.await() }
            recordJob?.join()
            val closeActivity = onExit
            if (closeActivity != null) {
                val stopped = if (activityStarted) CompletableDeferred<Unit>().also { exitStopped = it } else null
                closeActivity()
                if (stopped != null) {
                    withTimeoutOrNull(EXIT_HANDOFF_TIMEOUT_MS) { stopped.await() }
                    exitStopped = null
                }
            }
            withContext(Dispatchers.IO) { WineServer.kill(spec) }
            delay(EXIT_GRACE_MS)
            log?.line("still running ${EXIT_GRACE_MS}ms after wineserver -k; forcing cleanup")
            withContext(Dispatchers.IO) {
                WineServer.kill(spec, timeoutSeconds = FORCE_KILL_SERVER_TIMEOUT_S, force = true)
                WineProcesses.sweep(
                    context = appContext,
                    prefixRoot = File(spec.prefixDir),
                    runtimeRoot = runtimeRootOf(spec),
                    log = log?.let { l -> { msg -> l.line(msg) } },
                )
            }
            exit()
        }
    }

    /** The ending screen has covered the game in the flood color. */
    @MainThread
    fun onEndVeilCovered() {
        endVeil?.complete(Unit)
    }

    private fun runtimeRootOf(spec: SessionSpec): File? = File(spec.unixLibDir).parentFile?.parentFile?.parentFile

    /** Appends a non-fatal warning to the session log (e.g. foreground promotion degraded). */
    fun logWarning(message: String) {
        log?.line("warn: $message")
    }

    /** Leaves for good: the driver cannot be started again in this process. */
    fun exit() {
        bootRevealJob?.cancel()
        bootRevealJob = null
        contentSettleJob?.cancel()
        contentSettleJob = null
        contentLostJob?.cancel()
        contentLostJob = null
        heartbeat?.cancel()
        heartbeat = null
        speed?.cancel()
        speed = null
        padFollows = false
        gamepad?.stop()
        gamepad = null
        network?.stop()
        network = null
        audio?.release()
        audio = null
        sessionLock?.close()
        sessionLock = null
        // Stop SessionService synchronously BEFORE finishAndRemoveTask() / killProcess() so
        // AMS clears the service record and does not re-queue onTaskRemoved or restart :wine.
        appContext?.let(SessionService::stop)
        onExit?.invoke()
        // One beat for the task's close transition to take the window before the process goes.
        scope.launch {
            delay(EXIT_KILL_DELAY_MS)
            Process.killProcess(Process.myPid())
        }
    }

    private fun fail(message: String, error: Throwable?) {
        AmphoraLog.e(message, error)
        log?.line("failed: $message")
        bootRevealJob?.cancel()
        bootRevealJob = null
        contentSettleJob?.cancel()
        contentSettleJob = null
        contentLostJob?.cancel()
        contentLostJob = null
        heartbeat?.cancel()
        heartbeat = null
        speed?.cancel()
        speed = null
        padFollows = false
        gamepad?.stop()
        gamepad = null
        network?.stop()
        network = null
        audio?.release()
        audio = null
        // Keep sessionLock held while Stage.Failed is shown: :wine is still alive and
        // SessionHost.active remains true until exit() terminates the process.
        appContext?.let(SessionService::stop)
        _ui.update { it?.copy(stage = Stage.Failed, failure = message, menuOpen = false) }
    }

    private fun stage(stage: Stage) {
        _ui.update { it?.copy(stage = stage) }
    }

    private fun writeRecord(): Job? {
        if (sessionLock?.isHeld != true) return null
        val spec = spec ?: return null
        val records = records ?: return null
        val record = SessionRecord(spec, Process.myPid(), startedAt, System.currentTimeMillis(), phase, desktopSize, progress)
        return scope.launch(writer) { records.write(record) }
    }

    private const val IPC_SOCKET_ENV = "WINE_ANDROID_SOCKET"
    private const val HEARTBEAT_MS = 5_000L
    /** Signing in to Steam beside the game alone takes about ten seconds. */
    private const val APP_CONTENT_TIMEOUT_MS = 45_000L

    /** How long to wait, after the game's window is gone mid-session, for another one before giving up. */
    private const val APP_CONTENT_LOST_TIMEOUT_MS = 8_000L
    private const val WINDOW_WAIT = "AMPHORA_WINDOW_WAIT_MS"
    private const val CONTENT_SETTLE_GDI_MS = 120L
    private const val CONTENT_SETTLE_3D_MS = 420L
    private const val CONTENT_SETTLE_3D_NATIVE_MS = 3_500L
    /** Read by the app, see WindowsGames. */
    private const val SPEED_DIR = "pc-speed"
    private const val HEAT_DIR = "pc-heat"
    private const val REPORT_DIR = "pc-report"
    /** Seconds played. */
    private const val REPORT_LEAST = 60L
    private const val REPORT_EVERY = 30L
    private const val PICTURE_DIR = "pc-picture"
    private const val PAD_DIR = "pc-pad"

    /** One after the other, so that the last choice is the one that stays. */
    private val padNotes = Dispatchers.IO.limitedParallelism(1)
    private const val SPEED_EVERY_MS = 2_000L
    private const val SPEED_AFTER_MS = 30_000L
    private const val SPEED_LEAST = 10
    private const val STILL_LIMIT = 8
    private const val UX_PREFS = "amphora_session_ux"
    private const val KEY_TRACKPAD_GUIDE_SHOWN = "trackpad_guide_shown"
    private const val KEY_MENU_HANDLE_VISIBLE = "menu_handle_visible"
    private const val KEY_HUD_OPACITY = "hud_opacity"
    private const val KEY_PAUSE = "pause-away:"
    private const val KEY_COOL = "cool-down:"
    private const val PAUSE_AFTER_MS = 3_000L
    private const val HINT_EVERY_MS = 1_000L
    private const val HEAT_TURNS = 10
    private const val HEADROOM_AHEAD_S = 10
    private const val KEY_HUD = "hud"
    private const val KEY_HUD_CORNER = "hud_corner"
    private const val KEY_SCALE = "scale:"
    private const val KEY_PAD = "pad:"
    private const val KEY_PAD_LAYOUT = "pad_layout:"
    private const val TRIGGER_FULL = 32767
    private const val KEY_PAD_SCALE = "pad_scale"
    private const val KEY_PAD_OPACITY = "pad_opacity"
    private const val KEY_HUD_LOCKED = "hud_locked"
    private const val EXIT_GRACE_MS = 4_000L
    private const val EXIT_HANDOFF_TIMEOUT_MS = 400L
    private const val EXIT_KILL_DELAY_MS = 280L
    private const val END_VEIL_TIMEOUT_MS = 1_600L
    private const val MAX_LAUNCH_LEAD_MS = 10 * 60_000L
    private const val FORCE_KILL_SERVER_TIMEOUT_S = 2L
    private const val OVERLAY_GAMEPAD_ID = -100
    private const val OVERLAY_GAMEPAD_NAME = "Amphora Virtual Controller"
    private const val SHORTCUT_RELEASE_MS = 45L
}
