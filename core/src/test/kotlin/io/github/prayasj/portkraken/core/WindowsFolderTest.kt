package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcIni
import io.github.prayasj.portkraken.core.library.PcSetting
import io.github.prayasj.portkraken.core.library.WindowsFolder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class WindowsFolderTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun `registry values are added where missing, once`() {
        val old = "WINE REGISTRY Version 2\n\n[Software\\\\Wow6432Node\\\\Maker\\\\Game] 17982\n#time=1\n\"Language\"=\"French\"\n"
        val want = mapOf("Language" to "English", "Installed Path" to "Z:\\games\\Été \"x\"", "Number" to "dword:00000001")
        val new = WindowsFolder.withKey(old, "HKLM\\Software\\WOW6432Node\\Maker\\Game", want)
        assertEquals(
            old + "\n[Software\\\\WOW6432Node\\\\Maker\\\\Game]\n\"Installed Path\"=\"Z:\\\\games\\\\\\x00c9t\\x00e9 \\\"x\\\"\"\n\"Number\"=dword:00000001\n",
            new,
        )
        assertEquals(new, WindowsFolder.withKey(new, "HKLM\\Software\\Wow6432Node\\Maker\\Game", want))
        assertTrue("[System\\\\ControlSet001\\\\A]" in WindowsFolder.withKey("", "HKLM\\System\\CurrentControlSet\\A", mapOf("b" to "c")))
    }

    @Test fun `ini values are set and the rest stays`() {
        val old = "top=1\r\n[Video]\r\nWidth = 640\r\n; a note\r\n\r\n[Sound]\r\nWidth=1\r\n"
        assertEquals(
            "top=1\r\n[Video]\r\nWidth = 800\r\n; a note\r\nHeight=600\r\n\r\n[Sound]\r\nWidth=1\r\n",
            WindowsFolder.withValues(old, "video", mapOf("Width" to "800", "Height" to "600")),
        )
        assertEquals("[A]\nb=1\n", WindowsFolder.withValues("", "A", mapOf("b" to "1")))
        assertEquals("Music=0\n", WindowsFolder.withValues("Music=1\n", "", mapOf("Music" to "0")))
    }

    @Test fun `everything a game asks for is written, and only inside its folders`() {
        val prefix = tmp.newFolder("prefix")
        val game = tmp.newFolder("game")
        val user = File(prefix, "drive_c/users/steamuser").apply { mkdirs() }
        File(prefix, "system.reg").writeText("WINE REGISTRY Version 2\n")
        File(prefix, "drive_c/ProgramData/Old/x").mkdirs()
        File(game, "SYSTEM").mkdirs()
        File(game, "SYSTEM/Game.INI").writeText("[V]\na=1\n")
        val setting = PcSetting(
            registry = mapOf("HKLM\\Software\\G" to mapOf("Path" to "\${install}")),
            ini = listOf(
                PcIni("\${install}/system/game.ini", "V", mapOf("a" to "2")),
                PcIni("\${install}/none.ini", "V", mapOf("a" to "2")),
                PcIni("\${user}/Documents/new.ini", "V", mapOf("a" to "2"), create = true),
                PcIni("\${install}/../out.ini", "V", mapOf("a" to "2"), create = true),
            ),
            files = mapOf("\${user}/AppData/e.ini" to "hello"),
            delete = listOf("ProgramData/Old", ""),
        )
        WindowsFolder(prefix, game).apply(setting)
        assertTrue("\"Path\"=\"Z:${game.path.replace("/", "\\\\")}\"" in File(prefix, "system.reg").readText())
        assertEquals("[V]\na=2\n", File(game, "SYSTEM/Game.INI").readText())
        assertFalse(File(game, "none.ini").exists())
        assertFalse(File(tmp.root, "out.ini").exists())
        assertEquals("[V]\na=2\n", File(user, "Documents/new.ini").readText())
        assertEquals("hello", File(user, "AppData/e.ini").readText())
        assertFalse(File(prefix, "drive_c/ProgramData/Old").exists())
        assertTrue(File(prefix, "drive_c/ProgramData").exists())
        // What the player changed since stays.
        File(user, "AppData/e.ini").writeText("mine")
        WindowsFolder(prefix, game).apply(setting)
        assertEquals("mine", File(user, "AppData/e.ini").readText())
    }
}
