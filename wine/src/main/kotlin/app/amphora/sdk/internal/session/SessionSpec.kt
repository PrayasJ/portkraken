package app.amphora.sdk.internal.session

import app.amphora.sdk.session.SessionPhase
import app.amphora.sdk.session.SessionProgress
import app.amphora.sdk.settings.Resolution
import kotlinx.serialization.Serializable

/**
 * Everything the `:wine` process needs to run one session, fully resolved in
 * the app process (settings, paths, environment). The session process does
 * no policy: it loads the driver, starts the command and hosts the windows.
 */
@Serializable
internal data class SessionSpec(
    val id: String,
    val title: String,
    val gameId: String?,
    val runtimeName: String,
    val loader: String,
    val server: String,
    /** Directory holding ntdll.so, win32u.so, wineandroid.so. */
    val unixLibDir: String,
    val prefixDir: String,
    /** Unix working directory of the Wine process. */
    val workingDir: String,
    /** Program and arguments, run inside the desktop by explorer. */
    val command: List<String>,
    val env: Map<String, String>,
    /** The Wine desktop, resolved against the screen when planned. */
    val desktopWidth: Int,
    val desktopHeight: Int,
    val scale: String,
    val dpi: Int,
    /** The frame rate setting (`screen`, `game`, `unlimited` or a number), for the host's refresh rate vote. */
    val frameRate: String,
    /** Performance HUD mode: `off`, `fps`, or `detail`. */
    val hud: String = "off",
    /** What is done with finished pictures: enlarged sharply, evenly spaced, one made up between every two. */
    val sharp: Boolean = false,
    val steady: Boolean = false,
    val generate: Boolean = false,
    /** Touch input mode: `direct` or `trackpad`. */
    val touchMode: String = "direct",
    /** Cached PE icon PNG path for the game-first boot screen, if available. */
    val iconPath: String? = null,
    /** Host executable path (used to locate an optional offline cover/poster image). */
    val exePath: String? = null,
    /** A service of the app that is held while the game is on the screen, by its class name. */
    val companion: String? = null,
    /** A [app.amphora.sdk.session.SessionPage] of the app for the menu, by its class name. */
    val page: String? = null,
    val logFile: String,
    val recordFile: String,
    val lockFile: String,
    val createdAt: Long,
) {
    val desktop: Resolution get() = Resolution(desktopWidth, desktopHeight)

    /**
     * argv: the loader through the system linker (W^X: app files cannot be
     * execve()d directly), explorer hosting the command in a desktop of the
     * planned size. The size must be explicit: without one, explorer makes an
     * 800x600 virtual desktop and the driver's screen size is ignored.
     *
     * Games use a non-"shell" desktop name so Wine's explorer skips the
     * Windows taskbar and Start button; built-in desktop tools keep "shell".
     */
    fun argv(): List<String> = listOf(
        LINKER,
        loader,
        "c:\\windows\\system32\\explorer.exe",
        "/desktop=${if (gameId != null) DESKTOP_GAME else DESKTOP_TOOL},${desktopWidth}x$desktopHeight,android",
    ) + command

    /** [argv] for the log, which players send with their reports: without who signs in, and with what. */
    fun told(): List<String> = argv().map { arg -> SECRET.replace(arg) { "${it.groupValues[1]}=(hidden)" } }

    companion object {
        const val LINKER = "/system/bin/linker64"
        const val DESKTOP_GAME = "amphora"
        const val DESKTOP_TOOL = "shell"
    }
}

/** `sessions/current.json`, written by the `:wine` process while it lives. */
@Serializable
internal data class SessionRecord(
    val spec: SessionSpec,
    val pid: Int,
    val startedAt: Long,
    /** Heartbeat, so the end time is known even if nobody watched the process die. */
    val lastSeen: Long,
    val phase: SessionPhase,
    /** "1280x720" once the desktop exists. */
    val desktop: String? = null,
    val progress: SessionProgress = SessionProgress.Starting,
)

internal val SECRET = Regex("(-(?:AUTH_PASSWORD|epicusername|epicuserid))=.*", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
