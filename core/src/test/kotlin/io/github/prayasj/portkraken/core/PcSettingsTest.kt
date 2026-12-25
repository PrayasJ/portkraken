package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class PcSettingsTest {
    @Test fun `lines are written the way Wine takes them`() {
        val all = PcSettings.parse("""{"games":[{"steam":7,"args":"-a","env":{"A":"1","B":"2"},"dlls":{"winmm":"n,b","dcomp":""}}]}""")
        val one = all.of(7)!!
        assertEquals("A=1\nB=2", one.envLines)
        assertEquals("winmm=n,b;dcomp=", one.dllLine)
        assertNull(all.of(0))
        assertNull(all.of(8))
    }

    @Test fun `the list in the app can be read`() {
        val file = listOf("../app/src/main/assets/pc-settings.json", "app/src/main/assets/pc-settings.json").map(::File).first { it.exists() }
        val all = PcSettings.parse(file.readText())
        assertEquals(20, all.size)
        assertNotNull(all.of(1174180))
    }
}
