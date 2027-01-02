package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.ChildLimit
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChildLimitTest {
    @Test
    fun aSwitchFromAndroid14() {
        for (cpu in listOf(false, true)) {
            val way = ChildLimit.way(34, cpu)!!
            assertNull(way.command)
            assertTrue(way.steps.any { "Disable child process restrictions" in it })
        }
    }

    @Test
    fun aCommandBefore() {
        assertContains(ChildLimit.way(33, false)!!.command!!, ChildLimit.SETTING)
        assertContains(ChildLimit.way(32, true)!!.command!!, ChildLimit.SETTING)
        assertContains(ChildLimit.way(31, false)!!.command!!, "max_phantom_processes")
    }

    @Test
    fun nothingForProcessorUseOnAndroid12() {
        assertNull(ChildLimit.way(31, true))
        assertNull(ChildLimit.way(30, false))
    }

    @Test
    fun liftedBySetting() {
        assertTrue(ChildLimit.lifted(33, "false"))
        assertFalse(ChildLimit.lifted(33, "true"))
        assertFalse(ChildLimit.lifted(33, null))
        assertFalse(ChildLimit.lifted(31, "false"))
    }
}
