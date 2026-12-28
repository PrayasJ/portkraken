package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PlayReport
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class PlayReportTest {
    @Test fun `runs are read, the newest first`() {
        val report = PlayReport.read("1000\t3600\t60\t41\t38.5\t80\t70\t0\t6.5\t1280x800\nnonsense\n2000\t1800\t50\t30\t36.0\t70\t90\t1\t0.0\t1920x1200\n")
        assertEquals(listOf(2000L, 1000L), report.runs.map { it.started })
        assertEquals(listOf(null, 10), report.runs.map { it.battery })
        assertEquals(5400, report.seconds)
        assertEquals(10f, report.batteryHours)
    }

    @Test fun `little or nothing says nothing`() {
        assertNull(PlayReport.read("1000\t60\t60\t41\t38.5\t80\t79\t0\t6.5\tx").batteryHours)
        assertEquals(0, PlayReport.read("").runs.size)
    }
}
