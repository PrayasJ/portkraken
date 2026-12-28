package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcSaveList
import io.github.prayasj.portkraken.core.library.PcSaves
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PcSavesTest {
    @get:Rule val temp = TemporaryFolder()

    private class Device(val root: File) {
        val prefix = File(root, "prefix")
        val game = File(root, "game")
        val user = File(prefix, "drive_c/users/steamuser")
        fun put(file: File, text: String) { file.parentFile.mkdirs(); file.writeText(text) }
        fun saves() = PcSaves(prefix, game, listOf("Saves/*.sav", "profile", "**/slot<storeUserId>.dat"))
    }

    private fun device(name: String) = Device(temp.newFolder(name)).apply {
        put(File(game, "game.exe"), "program"); put(File(prefix, "user.reg"), REG)
    }

    @Test fun `saves are found and the rest is left`() {
        val d = device("a")
        d.put(File(d.user, "Documents/My Game/1.sav"), "one")
        d.put(File(d.user, "AppData/LocalLow/Maker/Game/save.json"), "two")
        d.put(File(d.user, "AppData/LocalLow/Maker/Game/Player.log"), "x")
        d.put(File(d.user, "AppData/Local/Temp/a.sav"), "x")
        d.put(File(d.user, "AppData/Local/Game/ShaderCache/a.bin"), "x")
        d.put(File(d.game, "Saves/a.sav"), "three")
        d.put(File(d.game, "Saves/readme.txt"), "x")
        d.put(File(d.game, "profile/deep/x.dat"), "four")
        d.put(File(d.game, "profile/evil.dll"), "x")
        d.put(File(d.game, "a/b/slot77.dat"), "five")
        assertEquals(
            listOf("game/Saves/a.sav", "game/a/b/slot77.dat", "game/profile/deep/x.dat", "user/AppData/LocalLow/Maker/Game/save.json", "user/Documents/My Game/1.sav"),
            d.saves().files().keys.toList(),
        )
    }

    @Test fun `a copy brings everything to another device`() {
        val a = device("a")
        a.put(File(a.user, "Documents/My Game/1.sav"), "one")
        a.put(File(a.game, "Saves/a.sav"), "three")
        val zip = File(temp.root, "copy.zip")
        val info = assertNotNull(a.saves().write(zip::outputStream, "steam:1", "My Game", 1_700_000_000_000, null))
        assertEquals(info, PcSaves.read(zip))
        assertEquals(2, info.files)
        val b = device("b")
        b.put(File(b.prefix, "user.reg"), REG.replace("dword:00000005", "dword:00000001"))
        b.put(File(b.user, "documents/my game/1.SAV"), "old")
        b.put(File(b.user, "documents/my game/2.sav"), "stays")
        b.saves().restore(zip)
        assertEquals("one", File(b.user, "documents/my game/1.SAV").readText())
        assertEquals("stays", File(b.user, "documents/my game/2.sav").readText())
        assertEquals("three", File(b.game, "Saves/a.sav").readText())
        assertTrue("dword:00000005" in File(b.prefix, "user.reg").readText())
    }

    @Test fun `the same saves are not copied twice`() {
        val d = device("a")
        d.put(File(d.user, "Documents/1.sav"), "one")
        val zip = File(temp.root, "copy.zip")
        val first = assertNotNull(d.saves().write(zip::outputStream, "k", "t", 1, null))
        d.put(File(d.prefix, "user.reg"), REG.replace("1700000000", "1800000000").replace("#time=1d", "#time=2d"))
        assertNull(d.saves().write(zip::outputStream, "k", "t", 2, first.digest))
        d.put(File(d.user, "Documents/1.sav"), "two")
        assertNotNull(d.saves().write(zip::outputStream, "k", "t", 2, first.digest))
    }

    @Test fun `a made up copy writes nowhere else`() {
        val d = device("a")
        fun zip(vararg names: String) = File(temp.root, "bad.zip").also { file ->
            ZipOutputStream(file.outputStream()).use { z ->
                z.putNextEntry(ZipEntry("info.txt")); z.write("portkraken-saves 1\nk\nt\n1\nd\n1".toByteArray()); z.closeEntry()
                names.forEach { z.putNextEntry(ZipEntry(it)); z.write("bad".toByteArray()); z.closeEntry() }
            }
        }
        assertFailsWith<PcSaves.Damaged> { d.saves().restore(zip("user/ok.sav", "user/../../../x")) }
        assertFalse(File(d.user, "ok.sav").exists())
        d.saves().restore(zip("game/game.exe", "game/other.txt", "elsewhere/x", "user/AppData/Local/Temp/x"))
        assertEquals("program", File(d.game, "game.exe").readText())
        assertFalse(File(d.game, "other.txt").exists())
        assertFalse(File(d.user, "AppData/Local/Temp/x").exists())
        assertFailsWith<PcSaves.Damaged> { d.saves().restore(File(temp.root, "none.zip").apply { writeText("no zip") }) }
    }

    @Test fun `links are not followed`() {
        val d = device("a")
        val outside = temp.newFolder("outside")
        File(outside, "secret.sav").writeText("x")
        d.user.mkdirs()
        java.nio.file.Files.createSymbolicLink(File(d.user, "link").toPath(), outside.toPath())
        assertEquals(emptySet(), d.saves().files().keys)
    }

    @Test fun `only keys of games are taken from the registry`() {
        val keys = PcSaves.ownKeys(REG)
        assertTrue("Maker" in keys)
        assertFalse("Microsoft" in keys || "Control Panel" in keys || "WINE REGISTRY" in keys)
        assertEquals(REG.trim(), PcSaves.withKeys(REG, "[Software\\\\Microsoft\\\\Run] 1\n\"a\"=\"evil.exe\"\n").trim())
    }

    @Test fun `the list knows a game by its number or its name`() {
        val list = PcSaveList.parse(sequenceOf("# about", "Second Front\tsteam:1 steam:2\tSaves/*.scen", "Winx Club\t\tMedia/Saved\tMore"))
        assertEquals(listOf("Saves/*.scen"), list.of(listOf("epic:x", "steam:2"), "?"))
        assertEquals(listOf("Media/Saved", "More"), list.of(emptyList(), "WINX club"))
        assertEquals(emptyList(), list.of(listOf("steam:3"), "Other"))
    }

    @Test fun `the list in the app can be read`() {
        val list = File("../app/src/main/assets/pc-saves.tsv").useLines { PcSaveList.parse(it) }
        assertEquals(listOf("Saves"), list.of(listOf("gog:1254614904"), ""))
    }

    private companion object {
        val REG = """
            WINE REGISTRY Version 2
            ;; All keys relative to REGISTRY\\User\\S-1-5-21-0-0-0-1000

            #arch=win64

            [Control Panel\\Desktop] 1700000000
            #time=1d
            "x"="y"

            [Software\\Maker\\My Game] 1700000000
            #time=1d
            "level_h123"=dword:00000005

            [Software\\Microsoft\\Windows] 1700000000
            #time=1d
            "a"="b"
        """.trimIndent() + "\n"
    }
}
