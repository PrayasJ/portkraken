package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcChoices
import io.github.prayasj.portkraken.core.library.PcResolution
import kotlin.test.assertEquals
import org.junit.Test

class PcChoicesTest {
    @Test fun `choices are read back, also those of an older version`() {
        val all = PcChoices("1280x720", "-windowed", false, 30, 2, false, true)
        assertEquals(all, PcChoices.read(all.write()))
        assertEquals(PcChoices(size = "1280x720"), PcChoices.read("""{"size":"1280x720"}"""))
        assertEquals(PcChoices(), PcChoices.read("nonsense"))
    }

    @Test fun `what was picked while playing is taken over`() {
        val picked = PcChoices(size = "1280x720").with("sharp=false steady=true generate=true")
        assertEquals(PcChoices(size = "1280x720", limit = PcChoices.STEADY, sharp = false, generate = true), picked)
        assertEquals(0, picked.with("sharp=false steady=false generate=true").limit)
        assertEquals(30, PcChoices(limit = 30).with("sharp=true steady=false generate=false").limit)
        assertEquals(PcChoices(), PcChoices().with(""))
    }

    @Test fun `a new game is held to 60 and battery saving to 30`() {
        assertEquals(60, PcChoices().limit)
        val sizes = listOf(PcResolution(1920, 1080), PcResolution(1280, 720))
        assertEquals(PcChoices(size = "1280x720", limit = 30), PcChoices().saving(sizes))
        assertEquals(30, PcChoices(limit = 0).saving(sizes).limit)
        assertEquals(30, PcChoices(limit = PcChoices.STEADY).saving(sizes).limit)
        assertEquals("1920x1080", PcChoices(size = "1920x1080").saving(sizes).size)
    }

    @Test fun `only limits below the screen's own are offered`() {
        assertEquals(listOf(30, 45), PcChoices.limits(60f))
        assertEquals(listOf(30, 45), PcChoices.limits(59.94f))
        assertEquals(listOf(30, 45, 60, 90), PcChoices.limits(120f))
        assertEquals(listOf(30, 45, 60, 90, 120), PcChoices.limits(144f))
    }
}
