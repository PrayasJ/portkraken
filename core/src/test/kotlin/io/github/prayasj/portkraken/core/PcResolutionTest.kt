package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcResolution
import kotlin.test.Test
import kotlin.test.assertEquals

class PcResolutionTest {
    private fun r(w: Int, h: Int) = PcResolution(w, h)
    private val tablet = PcResolution.sizes(1840, 2880)

    @Test fun `the screen's own size comes first, and the others keep its shape`() {
        assertEquals(listOf(r(2880, 1840), r(1688, 1080), r(1120, 720)), tablet)
        assertEquals(listOf(r(2400, 1080), r(1600, 720)), PcResolution.sizes(2400, 1080))
        assertEquals(listOf(r(1280, 720)), PcResolution.sizes(1280, 720))
        assertEquals(listOf(r(1280, 720)), PcResolution.sizes(0, 0))
        assertEquals(3840, PcResolution.sizes(5120, 2880).first().width)
    }

    @Test fun `a game starts at the screen's own size and stays there when it is smooth`() {
        assertEquals(tablet[0], PcResolution.pick(tablet, emptyMap()))
        // One that made the device hot is left out, with those above it.
        assertEquals(tablet.drop(2), PcResolution.cooler(tablet, tablet[1]))
        assertEquals(tablet.takeLast(1), PcResolution.cooler(tablet, tablet.last()))
        assertEquals(tablet, PcResolution.cooler(tablet, null))
        assertEquals(tablet[0], PcResolution.pick(tablet, mapOf(tablet[0] to 58f)))
    }

    @Test fun `a slow one goes down step by step`() {
        assertEquals(tablet[1], PcResolution.pick(tablet, mapOf(tablet[0] to 25f)))
        assertEquals(tablet[1], PcResolution.pick(tablet, mapOf(tablet[0] to 25f, tablet[1] to 55f)))
        assertEquals(tablet[2], PcResolution.pick(tablet, mapOf(tablet[0] to 20f, tablet[1] to 35f)))
        assertEquals(tablet[2], PcResolution.pick(tablet, mapOf(tablet[0] to 20f, tablet[1] to 35f, tablet[2] to 45f)))
    }

    @Test fun `a game that gains nothing keeps the bigger picture`() {
        // Held at 30 by the game itself, or by the processor.
        assertEquals(tablet[0], PcResolution.pick(tablet, mapOf(tablet[0] to 30f, tablet[1] to 31f)))
        assertEquals(tablet[1], PcResolution.pick(tablet, mapOf(tablet[0] to 20f, tablet[1] to 35f, tablet[2] to 36f)))
    }

    @Test fun `reads what a Unity game chose, and sees when that leaves bars`() {
        val registry = """
            [Software\\Someone\\Game]
            "Screenmanager Resolution Height Default_h1380706816"=dword:00000300
            "Screenmanager Resolution Height_h2627697771"=dword:00000438
            "Screenmanager Resolution Width Default_h680557497"=dword:00000400
            "Screenmanager Resolution Width_h182942802"=dword:00000780
        """.trimIndent().lineSequence()
        assertEquals(r(1920, 1080), PcResolution.ofUnity(registry))
        assertEquals(null, PcResolution.ofUnity(sequenceOf("[Software]")))
        assertEquals(true, r(1920, 1080).leavesBarsOn(tablet[0]))
        // Sizes of the same shape differ a little, by the rounding.
        assertEquals(listOf(false, false, false), tablet.map { it.leavesBarsOn(tablet[0]) })
    }

    @Test fun `reads the notes and leaves out what makes no sense`() {
        assertEquals(mapOf(r(2880, 1840) to 41.5f), PcResolution.speeds("2880x1840 41.5\nwhat 3\n1280x720 x\n1280x720 0\n"))
        assertEquals(emptyMap(), PcResolution.speeds(null))
    }

    @Test fun `far too slow skips a size`() {
        val sizes = PcResolution.sizes(2880, 1840)
        assertEquals(sizes[2], PcResolution.pick(sizes, mapOf(sizes[0] to 12f)))
        assertEquals(sizes[2], PcResolution.pick(sizes, mapOf(sizes[0] to 12f, sizes[2] to 40f)))
        // Measured in another scene, and no faster: never back up to where it crawled.
        assertEquals(sizes[2], PcResolution.pick(sizes, mapOf(sizes[0] to 12f, sizes[1] to 8f)))
        assertEquals(sizes[2], PcResolution.pick(sizes, mapOf(sizes[0] to 12f, sizes[2] to 12.5f)))
    }
}
