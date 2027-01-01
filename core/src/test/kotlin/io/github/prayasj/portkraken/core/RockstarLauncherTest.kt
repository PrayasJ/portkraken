package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.RockstarLauncher
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class RockstarLauncherTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun onlyAGameThatBringsTheLauncherNeedsIt() {
        val dir = folder.root
        val redist = File(dir, "Redistributables").apply { mkdirs() }
        File(redist, "Social-Club-Setup.exe").writeText("")
        assertEquals(0, RockstarLauncher.installers(dir).size)
        File(redist, "Rockstar-Games-Launcher.exe").writeText("")
        val found = RockstarLauncher.installers(dir)
        assertEquals(2, found.size)
        assertEquals("C:\\Program Files\\Rockstar Games\\Launcher\\Launcher.exe", found[1].installed)
        assert(found[1].command.startsWith("\"Z:\\") && found[1].command.endsWith("Rockstar-Games-Launcher.exe\" /s /t"))
    }
}
