package io.github.prayasj.portkraken.core.library

import java.io.File

/**
 * Ubisoft's games on Steam start through Ubisoft's own launcher, whose installer comes with them. Steam runs it before
 * the first start (the game's install script); here the helper beside the game does.
 */
object UbisoftLauncher {
    /** What the game in [dir] needs installed; empty when it doesn't bring Ubisoft's installer. */
    fun installers(dir: File): List<Installer> {
        val program = BroughtProgram.find(dir, "UbisoftConnectInstaller.exe", "UplayInstaller.exe") ?: return emptyList()
        return listOf(Installer("C:\\Program Files (x86)\\Ubisoft\\Ubisoft Game Launcher\\upc.exe", "\"Z:${program.absolutePath.replace('/', '\\')}\" /S"))
    }
}
