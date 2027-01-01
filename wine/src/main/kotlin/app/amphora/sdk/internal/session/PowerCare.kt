package app.amphora.sdk.internal.session

import android.os.Build
import android.os.PerformanceHintManager
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import app.amphora.sdk.internal.AmphoraLog
import java.io.File
import java.io.IOException
import kotlin.math.ceil

/**
 * The frame rate a warm device is held to, before it slows itself down in a way that stutters. It goes down
 * a step at a time while the device is hot, and up again only after it has been cooler for a while.
 */
internal class HeatSteps(private val coolAfter: Int = 6) {
    private var step = 0
    private var cool = 0

    /**
     * [status] is Android's thermal status, [headroom] 1 where it starts to throttle hard, NaN where unknown.
     * [screen] is its refresh rate: pictures can only stay up for whole refreshes, so a 60 Hz screen has no
     * even speed near 45, and there only real heat is worth halving the speed for. Returns 0 for no limit.
     */
    fun look(status: Int, headroom: Float, screen: Float): Int {
        val between = screen / ceil(screen / STEPS[1] - 0.01f) > STEPS[2] + 2
        val wanted = when {
            status >= SEVERE || headroom >= 1f -> 2
            status >= MODERATE || headroom >= WARM -> 1
            else -> 0
        }
        if (wanted >= step) {
            cool = 0
            if (wanted > step) step = if (between) step + 1 else wanted
        } else if (++cool >= coolAfter) {
            cool = 0
            step--
        }
        return if (step == 1 && !between) 0 else STEPS[step]
    }

    companion object {
        private const val MODERATE = 2
        private const val SEVERE = 3
        private const val WARM = 0.95f
        private val STEPS = intArrayOf(0, 45, 30)
    }
}

/** The processes of the game: everything of Wine's that belongs to this app. */
internal object GameProcesses {
    // Linux's numbers, spelled out for the JVM tests as in [WineProcesses].
    const val SIGCONT = 18
    const val SIGSTOP = 19

    fun signal(pids: Collection<Int>, signal: Int) {
        for (pid in pids) {
            try {
                Os.kill(pid, signal)
            } catch (e: ErrnoException) {
                if (e.errno != OsConstants.ESRCH) AmphoraLog.w("kill($pid, $signal) failed: errno=${e.errno}")
            }
        }
    }

    /** Processor time in clock ticks of each thread of [pids]. */
    fun threadTicks(pids: Collection<Int>, proc: File = File("/proc")): Map<Int, Long> {
        val ticks = HashMap<Int, Long>()
        for (pid in pids) {
            for (task in File(proc, "$pid/task").listFiles().orEmpty()) {
                val tid = task.name.toIntOrNull() ?: continue
                val stat = try { File(task, "stat").readText() } catch (_: IOException) { continue }
                ticksOf(stat)?.let { ticks[tid] = it }
            }
        }
        return ticks
    }

    /** User and system time from a `stat` line; the name in brackets may hold spaces. */
    fun ticksOf(stat: String): Long? {
        val fields = stat.substringAfterLast(')').trim().split(' ')
        val user = fields.getOrNull(11)?.toLongOrNull() ?: return null
        val system = fields.getOrNull(12)?.toLongOrNull() ?: return null
        return user + system
    }
}

/**
 * Tells Android how long the game's busiest threads work on a picture and how long they have for it, so that
 * it can pick clocks to match (ADPF). The time told is the one the busiest thread really ran.
 */
internal class FrameHints(private val manager: PerformanceHintManager?, private val log: (String) -> Unit) {
    private var session: PerformanceHintManager.Session? = null
    private var threads = IntArray(0)
    private var target = 0L
    private var before = emptyMap<Int, Long>()
    private var at = 0L
    private var refused = false

    /** [ticks] are all the game's threads' times now, [fps] its speed and [rate] the speed it may have. */
    fun look(ticks: Map<Int, Long>, fps: Float, rate: Float, now: Long = System.nanoTime()) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager == null || refused) return
        val past = before
        val since = now - at
        before = ticks
        at = now
        if (past.isEmpty() || fps < 1f || rate < 1f) return
        val busy = ticks.mapNotNull { (tid, used) -> past[tid]?.let { tid to used - it } }
            .filter { it.second > 0 }.sortedByDescending { it.second }.take(THREADS)
        if (busy.isEmpty()) return
        val wanted = (1e9 / rate).toLong()
        val work = (busy.first().second * TICK_NANOS / (fps * since / 1e9)).toLong()
        try {
            val top = busy.map { it.first }.sorted().toIntArray()
            if (session == null || !top.contentEquals(threads)) {
                close()
                session = manager.createHintSession(top, wanted)
                if (session == null) {
                    refused = true
                    log("performance hints: this device gives none")
                    return
                }
                if (threads.isEmpty()) log("performance hints: on")
                threads = top
                target = wanted
            }
            if (wanted != target) {
                session?.updateTargetWorkDuration(wanted)
                target = wanted
            }
            session?.reportActualWorkDuration(work.coerceAtLeast(1))
        } catch (e: RuntimeException) {
            // A thread that ended meanwhile, or a system that wants them all in this process.
            refused = true
            log("performance hints: ${e.javaClass.simpleName}: ${e.message}")
            close()
        }
    }

    fun close() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) session?.close()
        session = null
    }

    companion object {
        private const val THREADS = 3
        private val TICK_NANOS = 1e9 / (runCatching { Os.sysconf(OsConstants._SC_CLK_TCK) }.getOrNull()?.takeIf { it > 0 } ?: 100L)
    }
}
