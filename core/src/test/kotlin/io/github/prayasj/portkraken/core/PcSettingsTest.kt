package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.OwnDotNet
import io.github.prayasj.portkraken.core.library.PcSetting
import io.github.prayasj.portkraken.core.library.PcSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class PcSettingsTest {
    private fun list(name: String) = listOf("../app/src/main/assets/$name", "app/src/main/assets/$name").map(::File).first { it.exists() }.readText()

    @Test fun `lines are written the way Wine takes them`() {
        val all = PcSettings.parse("""{"games":[{"ids":["steam:7","gog:9"],"args":"-a","cores":2,"env":{"A":"1","B":"2"},"dlls":{"winmm":"n,b","dcomp":""}}]}""")
        val one = all.of(listOf("gog:9"))!!
        assertEquals("A=1\nB=2\nWINE_CPU_TOPOLOGY=2:7,6", one.envLines(8))
        assertEquals("A=1\nB=2", one.envLines(2))
        assertEquals("winmm=n,b;dcomp=", one.dllLine)
        assertNull(all.of(emptyList()))
        assertNull(all.of(listOf("steam:8")))
        assertEquals("-a", all.of(listOf("epic:none", "steam:7"))!!.args)
    }

    @Test fun `two lists are one, and a game in both gets both`() {
        val a = PcSettings.parse("""{"games":[{"ids":["gog:4"],"args":"-a","dlls":{"d3d8":"n,b"}}]}""")
        val b = PcSettings.parse("""{"games":[{"ids":["gog:4"],"args":"-b","registry":{"HKLM\\X":{"y":"z"}}},{"ids":["gog:5"],"sync":"wineserver"}]}""")
        val both = (a + b).of(listOf("gog:4"))!!
        assertEquals("-a -b", both.args)
        assertEquals("d3d8=n,b", both.dllLine)
        assertTrue(both.writes)
        assertEquals("wineserver", (a + b).of(listOf("gog:5"))!!.sync)
    }

    @Test fun `another program is started only where it is there`() {
        val game = PcSetting(program = mapOf("Launcher.exe" to "../bin/Game.exe"))
        val files = listOf("Tools/Launcher.exe", "Bin/game.exe")
        assertEquals("Bin/game.exe", game.instead("Tools/launcher.exe", files))
        assertNull(game.instead("Tools/launcher.exe", listOf("Tools/Launcher.exe")))
        assertNull(game.instead("Tools/MyLauncher.exe", files))
        // Never out of the game's folder.
        assertNull(game.instead("Launcher.exe", files))
    }

    @Test fun `the lists in the app can be read`() {
        val all = PcSettings.parse(list("pc-settings.json")) + PcSettings.parse(list("pc-settings-proton.json")) + PcSettings.parse(list("pc-settings-gamenative.json")) + PcSettings.parse(list("pc-settings-own.json"))
        assertTrue(all.size > 120)
        assertNotNull(all.of(listOf("steam:1174180")))
        // In both of them.
        val silentHill = all.of(listOf("gog:1141086411"))!!
        assertEquals("d3d8=n,b;dsound=n,b", silentHill.dllLine)
        assertEquals(1, silentHill.registry.size)
        assertEquals("wineserver", all.of(listOf("steam:2630"))!!.sync)
        assertEquals("1", all.of(listOf("steam:789910"))!!.env["WINE_HEAP_DELAY_FREE"])
    }

    @Test fun `fixes taken from GameNative are there`() {
        val all = PcSettings.parse(list("pc-settings-gamenative.json"))
        assertEquals("icu=n", all.of(listOf("steam:413150"))!!.dllLine)
        assertEquals("icu=n", all.of(listOf("gog:1453375253"))!!.dllLine)
        assertEquals(listOf("vcrun14"), all.of(listOf("gog:2147483047"))!!.install)
        assertTrue("\"vcrun14\": [" in list("pc-parts.json"))
        assertTrue(all.of(listOf("gog:1808582759"))!!.args.startsWith("-conf \"..\\dosbox_jazz.conf\""))
        assertEquals("TU_DEBUG=nofdm", all.of(listOf("steam:658920"))!!.envLines(8))
        // Needs a change in Wine.
        assertNull(all.of(listOf("steam:595520")))
    }

    @Test fun `a game that brings its own dot NET gets its settings`() {
        val dir = kotlin.io.path.createTempDirectory().toFile()
        try {
            assertNull(OwnDotNet.of(dir))
            File(dir, "data_Game_windows_x86_64").mkdirs()
            File(dir, "data_Game_windows_x86_64/coreclr.dll").writeText("")
            assertEquals("0", OwnDotNet.of(dir)!!.env["DOTNET_EnableWriteXorExecute"])
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun `what our own list asks to be fetched is in the list of parts`() {
        val parts = list("pc-parts.json")
        val own = PcSettings.parse(list("pc-settings-own.json"))
        for (id in listOf("steam:48700", "steam:322330", "steam:236850", "steam:72850", "steam:489830")) {
            for (name in own.of(listOf(id))!!.install) assertTrue(name, "\"$name\": [" in parts)
        }
    }
}
