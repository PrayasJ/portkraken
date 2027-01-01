package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.UbisoftLauncher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UbisoftLauncherTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun aGameWithoutTheInstallerNeedsNothing() = assertTrue(UbisoftLauncher.installers(folder.root).isEmpty())

    @Test fun theInstallerIsFoundInAFolderOfTheGame() {
        val support = folder.newFolder("Support", "Ubisoft")
        java.io.File(support, "ubisoftconnectinstaller.exe").writeText("")
        assert(UbisoftLauncher.installers(folder.root).single().command.endsWith("\\Support\\Ubisoft\\ubisoftconnectinstaller.exe\" /S"))
    }

    @Test fun theBroughtInstallerRunsSilently() {
        val program = folder.newFile("UplayInstaller.exe")
        val one = UbisoftLauncher.installers(folder.root).single()
        assertEquals("\"Z:${program.absolutePath.replace('/', '\\')}\" /S", one.command)
    }
}
