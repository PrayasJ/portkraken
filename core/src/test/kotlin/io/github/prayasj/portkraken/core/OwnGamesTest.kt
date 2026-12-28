package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.OwnGame
import io.github.prayasj.portkraken.core.library.OwnGames
import io.github.prayasj.portkraken.core.library.OwnGames.Kind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OwnGamesTest {
    private fun kind(vararg paths: String, title: String = "My Game", installs: (String) -> Boolean = { false }) =
        OwnGames.kind(paths.associateWith { 1000L }, title, installs)

    @Test fun `a folder with the game in it is a game`() {
        assertEquals(Kind.Game("MyGame.exe"), kind("MyGame.exe", "UnityCrashHandler64.exe", "data/a.bin"))
        assertEquals(Kind.Game("MyGame.exe"), kind("MyGame.exe", "redist/vcredist_x64.exe", "unins000.exe"))
    }

    @Test fun `an installer is told by its name or by what is in it`() {
        assertEquals(Kind.Installer("setup_my_game.exe"), kind("setup_my_game.exe", "setup_my_game-1.bin"))
        assertEquals(Kind.Installer("mygame.exe"), kind("mygame.exe") { true })
        assertEquals(Kind.Installer("Setup.exe"), kind("Setup.exe", "DirectX/DXSETUP.exe", "autorun.inf"))
    }

    @Test fun `nothing to start is said so`() {
        assertEquals(Kind.Nothing, kind("readme.txt", "game.iso"))
        assertEquals(Kind.Nothing, kind("vcredist_x64.exe"))
    }

    @Test fun `the game is found where an installer put it`() {
        fun at(vararg paths: String) = OwnGames.installed(paths.associateWith { 1000L }, "My Game")
        val windows = arrayOf("windows/system32/notepad.exe", "Program Files/Internet Explorer/iexplore.exe")
        assertEquals(OwnGames.Place("Program Files (x86)/My Game", "bin/MyGame.exe"), at(*windows, "Program Files (x86)/My Game/bin/MyGame.exe", "Program Files (x86)/My Game/unins000.exe"))
        assertEquals(OwnGames.Place("GOG Games/My Game", "game.exe"), at(*windows, "GOG Games/My Game/game.exe"))
        assertEquals(OwnGames.Place("MyGame", "game.exe"), at("MyGame/game.exe"))
        assertEquals(OwnGames.Place("users/steamuser/AppData/Local/Programs/mygame", "mygame.exe"), at("users/steamuser/AppData/Local/Programs/mygame/mygame.exe"))
        assertNull(at(*windows))
        assertNull(at("users/steamuser/AppData/Local/Temp/is-1/mygame.exe"))
        assertNull(at("mygame.exe"))
    }

    @Test fun `names read well`() {
        assertEquals("My Game", OwnGames.title("setup_my_game_1.2.3_(64bit)_(45678).exe"))
        assertEquals("Super Hero", OwnGames.title("SuperHero-windows-x64.zip"))
        assertEquals("Half Life 2", OwnGames.title("Half Life 2"))
        assertEquals("setup", OwnGames.title("setup.exe"))
    }

    @Test fun `installer kits are recognised across the edges of what is read`() {
        val program = ByteArray(200_000)
        "Inno Setup".toByteArray(Charsets.UTF_16LE).copyInto(program, 65_530)
        assertTrue(OwnGames.installs(program.inputStream()))
        assertFalse(OwnGames.installs(ByteArray(200_000).inputStream()))
    }

    @Test fun `the list is read back`() {
        val all = listOf(OwnGame("a1", "My Game", "My Game (a1)", "setup.exe", "", 5))
        assertEquals(all, OwnGames.decode(OwnGames.encode(all)))
    }
}
