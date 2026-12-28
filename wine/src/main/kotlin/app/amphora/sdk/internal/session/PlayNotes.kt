package app.amphora.sdk.internal.session

import java.util.Locale

/**
 * What one run of a game was like, a line the app reads: when it began, seconds played, pictures a second (the usual and
 * the slow tenth), the warmest it got, the battery at the start and now, whether it was charging, watts, the picture's size.
 */
internal class PlayNotes(private val started: Long, private val everyMs: Long) {
    private val speeds = ArrayList<Float>()
    private var ticks = 0
    private var heat = 0f
    private var first = -1
    private var last = -1
    private var charged = false
    private var watts = 0.0
    private var wattTicks = 0
    val seconds: Long get() = ticks * everyMs / 1000

    /** One look while the game is played. [fps] is null while it draws in a way that can't be counted. */
    fun look(fps: Float?, heat: Float?, level: Int?, charging: Boolean, watts: Float?) {
        ticks++
        if (fps != null && fps >= 1f) speeds += fps
        heat?.let { this.heat = maxOf(this.heat, it) }
        level?.let { if (first < 0) first = it; last = it }
        if (charging) charged = true
        watts?.takeIf { it > 0 && !charging }?.let { this.watts += it; wattTicks++ }
    }

    fun line(size: String): String {
        val sorted = speeds.sorted()
        val usual = sorted.getOrNull(sorted.size / 2) ?: 0f
        val slow = sorted.getOrNull(sorted.size / 10) ?: 0f
        return String.format(Locale.ROOT, "%d\t%d\t%.0f\t%.0f\t%.1f\t%d\t%d\t%d\t%.1f\t%s", started, seconds, usual, slow, heat, first, last,
            if (charged) 1 else 0, if (wattTicks > 0) watts / wattTicks else 0.0, size)
    }

    companion object {
        /** [before] with this run's [line], which may be there from a moment ago. */
        fun into(before: List<String>, line: String): List<String> =
            (before.filter { it.isNotBlank() && it.substringBefore('\t') != line.substringBefore('\t') } + line).takeLast(KEPT)
        private const val KEPT = 30
    }
}
