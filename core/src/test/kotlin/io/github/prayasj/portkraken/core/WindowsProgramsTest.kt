package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.WindowsPrograms
import org.junit.Assert.assertEquals
import org.junit.Test

class WindowsProgramsTest {
    @Test
    fun theGameNotItsInstallersNorCrashReporters() {
        val files = mapOf(
            "UnityCrashHandler64.exe" to 1_000_000L, "Hollow Knight.exe" to 600_000L, "Hollow Knight_Data/data.unity3d" to 9_000_000L,
            "_CommonRedist/vcredist/2015/vc_redist.x64.exe" to 14_000_000L, "unins000.exe" to 2_000_000L,
        )
        assertEquals(listOf("Hollow Knight.exe"), WindowsPrograms.candidates(files, "Hollow Knight"))
    }

    @Test
    fun whatTheStoreNamesGoesFirst() {
        val files = mapOf("Game.exe" to 5L, "bin/win64/start.exe" to 1L, "Launcher.exe" to 9L)
        assertEquals("bin/win64/start.exe", WindowsPrograms.candidates(files, "Game", "Bin/Win64/Start.exe").first())
        assertEquals(listOf("Game.exe", "bin/win64/start.exe", "Launcher.exe"), WindowsPrograms.candidates(files, "Game"))
    }

    @Test
    fun readsGogsInfoFile() {
        val text = """{"gameId":"1","playTasks":[{"path":"docs.pdf","type":"FileTask"},{"isPrimary":true,"path":"bin\\Game.exe"}]}"""
        assertEquals("bin/Game.exe", WindowsPrograms.fromGogInfo(text))
        assertEquals("", WindowsPrograms.fromGogInfo("not json"))
    }

    @Test fun `the game behind Unreal's starter is found`() {
        val game = "ChainedTogether/Binaries/Win64/ChainedTogether-Win64-Shipping.exe"
        val files = listOf("ChainedTogether.exe", game, "Engine/Binaries/Win64/CrashReportClient.exe", "Engine/Extras/Redist/en-us/UEPrereqSetup_x64.exe")
        assertEquals(listOf(game), WindowsPrograms.behind("ChainedTogether.exe", files))
        assertEquals(emptyList<String>(), WindowsPrograms.behind(game, files))
        assertEquals(listOf("Windows/$game"), WindowsPrograms.behind("Windows/ChainedTogether.exe", files.map { "Windows/$it" }))
        assertEquals(emptyList<String>(), WindowsPrograms.behind("game.exe", listOf("game.exe", "bin/other.exe")))
    }

    @Test fun `a program that needs Steam beside it is known`() {
        fun asks(bytes: ByteArray) = WindowsPrograms.asksForSteam(bytes.inputStream())
        val call = "SteamAPI_RestartAppIfNecessary".toByteArray()
        assertEquals(false, asks(ByteArray(0)))
        assertEquals(false, asks(ByteArray(300_000)))
        // Also across the pieces it is read in.
        for (at in listOf(0, 2000, 65_520, 131_050, 299_970)) assertEquals(true, asks(ByteArray(300_000).also { call.copyInto(it, at) }))
        assertEquals(true, asks(ByteArray(5000).also { ".bind".toByteArray().copyInto(it, 600) }))
        assertEquals(false, asks(ByteArray(5000).also { ".bind".toByteArray().copyInto(it, 3000) }))
    }
}
