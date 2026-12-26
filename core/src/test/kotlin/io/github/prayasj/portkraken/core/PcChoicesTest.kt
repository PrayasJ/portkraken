package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcChoices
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

    @Test fun `only limits below the screen's own are offered`() {
        assertEquals(listOf(30, 45), PcChoices.limits(60f))
        assertEquals(listOf(30, 45), PcChoices.limits(59.94f))
        assertEquals(listOf(30, 45, 60, 90), PcChoices.limits(120f))
        assertEquals(listOf(30, 45, 60, 90, 120), PcChoices.limits(144f))
    }
}
