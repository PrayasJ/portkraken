package io.github.prayasj.portkraken.core.download

/** When a download that stopped by itself goes on again, without anyone pressing Resume. */
class DownloadRetry {
    private var most = -1L
    private var tries = 0

    /** Milliseconds to wait after [outcome], with [bytes] there; null when trying again won't help. */
    fun after(outcome: DownloadJob.Outcome, bytes: Long): Long? {
        // It got further than ever: whatever stopped it before is over.
        if (bytes > most) { most = bytes; tries = 0 }
        val wait = WAITS[minOf(tries++, WAITS.size - 1)]
        return when (outcome) {
            is DownloadJob.Outcome.Failed -> when (outcome.reason) {
                SourceException.Reason.UNREACHABLE -> wait
                SourceException.Reason.SERVER -> wait.takeIf { tries <= FEW }
                SourceException.Reason.UNAUTHORIZED, SourceException.Reason.NOT_FOUND -> null
            }
            // The damaged file is gone, and is fetched anew.
            is DownloadJob.Outcome.BadHash -> wait.takeIf { tries <= FEW }
            DownloadJob.Outcome.Done, DownloadJob.Outcome.Stopped -> null
        }
    }

    private companion object {
        val WAITS = listOf(2_000L, 5_000L, 10_000L, 20_000L, 40_000L, 60_000L)
        const val FEW = 4
    }
}
