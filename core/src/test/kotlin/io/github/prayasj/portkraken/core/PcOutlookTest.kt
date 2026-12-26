package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcAntiCheat
import io.github.prayasj.portkraken.core.library.PcOutlook
import io.github.prayasj.portkraken.core.library.PcOutlook.Kind
import io.github.prayasj.portkraken.core.library.PcSetting
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PcOutlookTest {
    @Test fun `the thing that matters most is said`() {
        val both = PcSetting(args = "-a", parts = listOf(".NET"))
        assertEquals(PcOutlook(Kind.RAN), PcOutlook.of(true, listOf("BattlEye"), both))
        assertEquals(PcOutlook(Kind.ANTI_CHEAT, listOf("BattlEye")), PcOutlook.of(false, listOf("BattlEye"), both))
        assertEquals(PcOutlook(Kind.PARTS, listOf(".NET")), PcOutlook.of(false, emptyList(), both))
        assertEquals(PcOutlook(Kind.FIX), PcOutlook.of(false, emptyList(), PcSetting(args = "-a")))
        assertNull(PcOutlook.of(false, emptyList(), PcSetting(game = "nothing to do")))
        assertNull(PcOutlook.of(false, emptyList(), null))
    }

    @Test fun `the anti-cheat list in the app can be read`() {
        val file = listOf("../app/src/main/assets/pc-anticheat.json", "app/src/main/assets/pc-anticheat.json").map(::File).first { it.exists() }
        val all = PcAntiCheat.parse(file.readText())
        assertTrue(all.size > 500)
        assertTrue("Easy Anti-Cheat" in all.of(1172470, "Apex Legends"))
        // A Steam number that isn't listed is an answer; a title alone could be another game's.
        assertTrue(all.of(1, "Valorant").isEmpty())
        assertEquals(listOf("Vanguard"), all.of(0, "VALORANT"))
        assertTrue(all.of(0, "Isle of Jura").isEmpty())
    }
}
