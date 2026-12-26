package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.download.DownloadMeter
import io.github.prayasj.portkraken.core.download.DownloadPace
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DownloadMeterTest {
    private val mb = 1_000_000L

    /** 4 MB/s arrive and 6 MB/s are written, for [seconds], after [before] MB were there already. */
    private fun run(meter: DownloadMeter, seconds: IntRange, before: Long = 0): DownloadPace {
        var last = DownloadPace()
        for (half in seconds.first * 2..seconds.last * 2) last = meter.at(half * 500L, half * 2 * mb, before * mb + half * 3 * mb)
        return last
    }

    @Test fun `network, disk and the time left are told apart`() {
        val pace = run(DownloadMeter(1000 * mb), 0..30)
        assertEquals(4 * mb, pace.network)
        assertEquals(6 * mb, pace.disk)
        assertEquals(4 * mb, pace.peak)
        // 180 of 1000 MB are there.
        assertEquals(136L, pace.secondsLeft)
    }

    @Test fun `what was there before doesn't count as speed`() {
        val pace = run(DownloadMeter(1000 * mb), 0..10, before = 400)
        assertEquals(6 * mb, pace.disk)
        assertEquals(90L, pace.secondsLeft)
    }

    @Test fun `nothing is claimed in the first moment, nor without a size`() {
        assertEquals(DownloadPace(history = listOf(0)), DownloadMeter(1000).at(5, 0, 0))
        assertNull(run(DownloadMeter(1000 * mb), 0..1).secondsLeft)
        assertNull(run(DownloadMeter(null), 0..30).secondsLeft)
    }

    @Test fun `a download that hangs shows it`() {
        val meter = DownloadMeter(1000 * mb)
        run(meter, 0..30)
        var pace = DownloadPace()
        for (half in 61..110) pace = meter.at(half * 500L, 120 * mb, 180 * mb)
        assertEquals(0, pace.network)
        assertEquals(0, pace.disk)
        assertNull(pace.secondsLeft)
        assertEquals(4 * mb, pace.peak)
        assertTrue(pace.history.size in 50..DownloadMeter.POINTS)
        for (half in 111..400) pace = meter.at(half * 500L, 120 * mb, 180 * mb)
        assertEquals(DownloadMeter.POINTS, pace.history.size)
    }
}
