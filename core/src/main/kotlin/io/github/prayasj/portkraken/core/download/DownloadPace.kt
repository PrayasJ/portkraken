package io.github.prayasj.portkraken.core.download

/** How fast a download goes, for the player to read. Speeds are bytes a second. */
data class DownloadPace(
    /** What arrives, as it comes: packed. */
    val network: Long = 0,
    /** The most of it since the download went on. */
    val peak: Long = 0,
    /** What is written, unpacked. */
    val disk: Long = 0,
    /** Null when it can't be told, as when nothing arrives. */
    val secondsLeft: Long? = null,
    /** [network] over the last minute, the newest last. */
    val history: List<Long> = emptyList(),
)

/** Works out a [DownloadPace] from what has arrived and been written so far, asked a few times a second. */
class DownloadMeter(private val total: Long?) {
    private class Sample(val at: Long, val network: Long, val done: Long)

    private val samples = ArrayDeque<Sample>()
    private val history = ArrayDeque<Long>()
    private var peak = 0L
    private var pointAt = Long.MIN_VALUE

    /** [network] bytes arrived since the start, and [done] bytes of the game are there, at [now] in milliseconds. */
    fun at(now: Long, network: Long, done: Long): DownloadPace {
        samples.addLast(Sample(now, network, done))
        while (samples.size > 2 && now - samples[1].at >= LONG_MS) samples.removeFirst()
        val first = samples.first()
        // Pieces arrive whole, a megabyte at once: over less than this the number would only jump.
        val short = samples.lastOrNull { now - it.at >= SHORT_MS } ?: first
        fun rate(more: Long, ms: Long) = if (ms < LEAST_MS) 0 else (more * 1000 / ms).coerceAtLeast(0)
        val net = rate(network - short.network, now - short.at)
        peak = maxOf(peak, net)
        if (pointAt == Long.MIN_VALUE || now - pointAt >= POINT_MS) {
            pointAt = now
            history.addLast(net)
            if (history.size > POINTS) history.removeFirst()
        }
        // The time left goes by the longer stretch, so that it doesn't dance.
        val steady = rate(done - first.done, now - first.at)
        val left = if (total == null || steady <= 0 || now - first.at < SETTLED_MS) null else (total - done).coerceAtLeast(0) / steady
        return DownloadPace(net, peak, rate(done - short.done, now - short.at), left, history.toList())
    }

    companion object {
        private const val LEAST_MS = 400L
        private const val SHORT_MS = 3_000L
        private const val SETTLED_MS = 3_000L
        private const val LONG_MS = 20_000L
        private const val POINT_MS = 1_000L
        const val POINTS = 60
    }
}
