package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcChoices
import io.github.prayasj.portkraken.core.library.PcResolution
import io.github.prayasj.portkraken.core.library.SharedPcSetting
import io.github.prayasj.portkraken.core.library.SharedPcSettings
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class SharedPcSettingsTest {
    private val one = SharedPcSetting("steam:1", "Game", 735, 1080, PcChoices.STEADY, 2, sharp = true, generate = true, fps = 58)

    @Test fun `sent and read back`() {
        assertEquals(listOf(one), SharedPcSettings.read("[${SharedPcSettings.write(one)}]"))
        assertNull(SharedPcSettings.read("<html>"))
        assertEquals(0, SharedPcSettings.read("""[{"id":"steam:1; rm","gpu":735},{"id":"steam:1","gpu":735,"limit":7},{"id":"steam:1","gpu":735,"height":99999}]""")!!.size)
    }

    @Test fun `what others found, for the same chip or a slower one of its kind`() {
        val all = listOf(one, one.copy(gpu = 740, fps = 50), one.copy(gpu = 750), one.copy(gpu = 740, fps = 60, height = 800), one.copy(id = "gog:2"), one.copy(gpu = 640))
        assertEquals(800, SharedPcSettings.best(all, listOf("steam:1"), 740)?.height)
        assertEquals(735, SharedPcSettings.best(all, listOf("steam:1"), 735)?.gpu)
        assertNull(SharedPcSettings.best(all, listOf("steam:1"), 830))
        assertNull(SharedPcSettings.best(all, listOf("steam:3"), 740))
    }

    @Test fun `only over what the player left alone, and only the picture`() {
        val mine = PcChoices(args = "-x", cheats = true)
        assertTrue(SharedPcSettings.untouched(mine))
        assertFalse(SharedPcSettings.untouched(mine.copy(limit = 60)))
        val now = one.over(mine, listOf(PcResolution(2880, 1840), PcResolution(1688, 1080), PcResolution(1252, 800)))
        assertEquals(mine.copy(size = "1688x1080", limit = PcChoices.STEADY, details = 2, generate = true), now)
    }

    @Test fun `the chip's number`() {
        assertEquals(735, SharedPcSettings.chip("Adreno (TM) 735"))
        assertNull(SharedPcSettings.chip("Mali-G720"))
        assertEquals(1080, SharedPcSettings.of("steam:1", "G", 735, PcChoices(), SharedPcSettings.PcRun("1688x1080", 50)).height)
    }
}
