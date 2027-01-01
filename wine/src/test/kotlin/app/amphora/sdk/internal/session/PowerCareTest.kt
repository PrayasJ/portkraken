package app.amphora.sdk.internal.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PowerCareTest {
    @Test fun `heat lowers the limit a step at a time and it comes back slowly`() {
        val steps = HeatSteps(coolAfter = 3)
        assertEquals(0, steps.look(0, Float.NaN, 120f))
        assertEquals(45, steps.look(3, Float.NaN, 120f))
        assertEquals(30, steps.look(3, Float.NaN, 120f))
        assertEquals(30, steps.look(0, 0.5f, 120f))
        assertEquals(30, steps.look(0, 0.5f, 120f))
        assertEquals(45, steps.look(0, 0.5f, 120f))
        assertEquals(45, steps.look(2, 0.5f, 120f))
        assertEquals(45, steps.look(0, 0.96f, 120f))
    }

    @Test fun `a 60 Hz screen only halves for real heat`() {
        val steps = HeatSteps(coolAfter = 1)
        assertEquals(0, steps.look(2, Float.NaN, 60f))
        assertEquals(30, steps.look(3, Float.NaN, 60f))
        assertEquals(0, steps.look(0, Float.NaN, 60f))
    }

    @Test fun `a thread's time is read past a name with spaces`() {
        assertEquals(30L, GameProcesses.ticksOf("12 (Main (x) Thread) R 1 1 1 0 -1 4194560 5 0 0 0 10 20 0 0 20 0 1 0"))
        assertNull(GameProcesses.ticksOf("12 (x) R"))
    }
}
