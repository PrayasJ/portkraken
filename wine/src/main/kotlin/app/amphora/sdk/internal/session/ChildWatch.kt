package app.amphora.sdk.internal.session

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import app.amphora.sdk.internal.AmphoraLog
import app.amphora.sdk.session.ChildKill
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread

/**
 * Notices Android 12's limits on an app's child processes. Android keeps no exit record for a child,
 * and Wine's processes are mostly not our direct children, so the session keeps one child of its own
 * doing nothing: `cat`, waiting for input that never comes. It is the oldest, and the limit ends the
 * oldest of an app's processes first. It leaves by itself when the session's process is gone.
 */
internal object ChildWatch {
    /** What `waitFor` returns for a child ended by SIGKILL. */
    private const val KILLED = 128 + WineProcesses.SIGKILL

    fun marker(recordFile: String): File = File("$recordFile.killed")

    /** In the session's process, before Wine starts. [ending] is true once we are ending the session ourselves. */
    fun start(recordFile: String, sessionId: String, log: (String) -> Unit, ending: () -> Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val child =
            try {
                ProcessBuilder("/system/bin/cat").redirectErrorStream(true).apply { environment().clear() }.start()
            } catch (e: IOException) {
                AmphoraLog.w("child processes aren't watched", e)
                return
            }
        thread(name = "child-watch", isDaemon = true) {
            // Written at once, from this thread: the session's process may be about to go too.
            if (child.waitFor() == KILLED && !ending()) {
                try {
                    marker(recordFile).writeText(sessionId)
                } catch (e: IOException) {
                    AmphoraLog.w("cannot note the ended child", e)
                }
                log("a child process was ended from outside (SIGKILL)")
            }
        }
    }

    /** In the app's process, once the session's process is gone. Takes the note [start] left. */
    fun detect(context: Context?, recordFile: String, sessionId: String, pid: Int): ChildKill? {
        val marker = marker(recordFile)
        val noted = try {
            marker.isFile && marker.readText() == sessionId
        } catch (_: IOException) {
            false
        }
        marker.delete()
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val exit = try {
            context.getSystemService(ActivityManager::class.java)
                ?.getHistoricalProcessExitReasons(context.packageName, pid, 1)
                ?.firstOrNull { it.pid == pid }
        } catch (e: RuntimeException) {
            AmphoraLog.w("cannot read ApplicationExitInfo for pid $pid", e)
            null
        }
        return judge(noted, exit?.reason, exit?.description)
    }

    /** [childKilled] is what [start] saw; [reason] and [description] are Android's record of the session's process. */
    fun judge(childKilled: Boolean, reason: Int?, description: String?): ChildKill? = when {
        // Android ends the app's process too, and says why, when a child uses too much processor time.
        reason == ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE &&
            description?.contains("Caused by child process") == true -> ChildKill.CpuUse
        !childKilled -> null
        // Everything was ended for another reason, the watched child with it.
        reason == ApplicationExitInfo.REASON_USER_REQUESTED || reason == ApplicationExitInfo.REASON_USER_STOPPED ||
            reason == ApplicationExitInfo.REASON_LOW_MEMORY -> null
        else -> ChildKill.Process
    }
}
