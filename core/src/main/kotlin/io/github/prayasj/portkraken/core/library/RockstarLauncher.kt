package io.github.prayasj.portkraken.core.library

import java.io.File

/** A program to run once in a game's Windows folder before the game: [command] unless the file [installed] is there. */
data class Installer(val installed: String, val command: String)

/**
 * Rockstar's games on Steam only start through Rockstar's own launcher, whose installers come with them. Steam runs
 * those before the first start (the game's installscript_sdk.vdf); here the helper beside the game does.
 */
object RockstarLauncher {
    private const val FOLDER = "Redistributables"
    private const val PLACE = "C:\\Program Files\\Rockstar Games\\"

    /** What the game in [dir] needs installed; empty when it isn't one of Rockstar's. */
    fun installers(dir: File): List<Installer> {
        fun one(file: String, options: String, installed: String): Installer? {
            val program = File(File(dir, FOLDER), file)
            return if (program.isFile) Installer(PLACE + installed, "\"Z:${program.absolutePath.replace('/', '\\')}\" $options") else null
        }
        val launcher = one("Rockstar-Games-Launcher.exe", "/s /t", "Launcher\\Launcher.exe") ?: return emptyList()
        return listOfNotNull(one("Social-Club-Setup.exe", "/silent", "Social Club\\socialclub.dll"), launcher)
    }
}
