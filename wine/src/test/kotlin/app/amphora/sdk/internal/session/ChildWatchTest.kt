package app.amphora.sdk.internal.session

import android.app.ApplicationExitInfo
import app.amphora.sdk.session.ChildKill
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChildWatchTest {
    @Test
    fun aKilledChildIsTheLimit() {
        assertEquals(ChildKill.Process, ChildWatch.judge(true, null, null))
        assertEquals(ChildKill.Process, ChildWatch.judge(true, ApplicationExitInfo.REASON_EXIT_SELF, null))
    }

    @Test
    fun notWhenEverythingWasEndedForAnotherReason() {
        assertNull(ChildWatch.judge(true, ApplicationExitInfo.REASON_USER_REQUESTED, "remove task"))
        assertNull(ChildWatch.judge(true, ApplicationExitInfo.REASON_USER_STOPPED, null))
        assertNull(ChildWatch.judge(true, ApplicationExitInfo.REASON_LOW_MEMORY, null))
    }

    @Test
    fun processorUseIsSaidByAndroid() {
        val said = "Caused by child process: excessive cpu 90000 during 300000 dur=600000 limit=25"
        assertEquals(ChildKill.CpuUse, ChildWatch.judge(false, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, said))
        assertNull(ChildWatch.judge(false, ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, "excessive cpu 1"))
    }

    @Test
    fun nothingWithoutASign() {
        assertNull(ChildWatch.judge(false, ApplicationExitInfo.REASON_SIGNALED, null))
        assertNull(ChildWatch.judge(false, null, null))
    }
}
