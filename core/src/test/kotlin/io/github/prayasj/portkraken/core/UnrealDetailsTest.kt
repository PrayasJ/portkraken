package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.UnrealDetails
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UnrealDetailsTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun ini(folder: String = "Windows") = File(tmp.root, "drive_c/users/steamuser/AppData/Local/Chained/Saved/Config/$folder/Engine.ini")

    @Test fun `a game made with Unreal is known by its folders`() {
        assertNull(UnrealDetails.project(tmp.root))
        tmp.newFolder("Engine", "Content", "Paks"); tmp.newFolder("Engine", "Binaries", "Win64")
        tmp.newFolder("Chained", "Content", "Paks")
        assertNull(UnrealDetails.project(tmp.root))
        tmp.newFolder("Chained", "Binaries", "Win64")
        assertEquals("Chained", UnrealDetails.project(tmp.root))
    }

    @Test fun `a game that goes by another name inside is reached under both`() {
        val dir = tmp.newFolder("It Takes Two")
        assertEquals(emptyList(), UnrealDetails.names(dir))
        File(dir, "Nuts/Content/Paks").mkdirs()
        File(dir, "Nuts/Binaries/Win64").mkdirs()
        listOf("ItTakesTwo.exe", "Nuts-Win64-Shipping.exe", "CrashReportClient.exe", "some.dll").forEach { File(dir, "Nuts/Binaries/Win64/$it").writeText("") }
        assertEquals(listOf("Nuts", "ItTakesTwo"), UnrealDetails.names(dir))
        UnrealDetails.apply(tmp.root, UnrealDetails.names(dir), UnrealDetails.LIGHTER)
        assertTrue("r.SSR.Quality=0" in File(tmp.root, "drive_c/users/steamuser/AppData/Local/ItTakesTwo/Saved/Config/WindowsNoEditor/Engine.ini").readText())
    }

    @Test fun `what others wrote is kept, and everything of ours goes again`() {
        val before = "[Core.System]\r\nPaths=../../../Engine/Content\r\n\r\n[SystemSettings]\r\nr.ShadowQuality=3\r\n\r\n[Other]\r\na=b\r\n"
        ini().apply { parentFile.mkdirs(); writeText(before) }
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FASTEST)
        val fast = ini().readText()
        assertTrue("r.ShadowQuality=3\r\n" in fast && "r.ShadowQuality=0" !in fast)
        assertTrue("r.BloomQuality=1\r\n" in fast.substringBefore("[Other]"))
        // These cost no speed.
        assertTrue("r.MaxAnisotropy=16\r\n" in fast && "r.MaterialQualityLevel" !in fast && "r.DetailMode" !in fast)
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.LIGHTER)
        val lighter = ini().readText()
        assertFalse("r.BloomQuality" in lighter)
        assertEquals(1, Regex("r\\.VolumetricFog=").findAll(lighter).count())
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FULL)
        assertEquals(before, ini().readText())
        assertEquals(listOf("Engine.ini"), ini().parentFile.list()!!.toList())
        assertFalse(ini("WindowsNoEditor").exists())
    }

    @Test fun `a value the player changed since stays`() {
        ini().parentFile.mkdirs()
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.LIGHTER)
        ini().writeText(ini().readText().replace("r.MaxAnisotropy=16", "r.MaxAnisotropy=8"))
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FULL)
        assertEquals("[SystemSettings]\nr.MaxAnisotropy=8\n", ini().readText())
    }

    @Test fun `before the first start both places are filled, and nothing is made for full details`() {
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FULL)
        assertFalse(File(tmp.root, "drive_c").exists())
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.LIGHTER)
        assertTrue(ini().isFile && ini("WindowsNoEditor").isFile)
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FULL)
        assertEquals("", ini().readText())
    }

    @Test fun `version 5 always gets what it needs to run`() {
        val dir = tmp.newFolder("game")
        assertEquals(false, UnrealDetails.bringsDirectX12(dir))
        File(dir, "ASC/Binaries/Win64/D3D12").mkdirs()
        File(dir, "ASC/Binaries/Win64/D3D12/D3D12Core.dll").writeText("")
        assertEquals(true, UnrealDetails.bringsDirectX12(dir))
        UnrealDetails.apply(tmp.root, listOf("Chained"), UnrealDetails.FULL, five = true)
        assertEquals("[SystemSettings]\nr.Nanite.PersistentThreadsCulling=0\n", ini().readText())
        UnrealDetails.apply(tmp.root, listOf("Chained"), UnrealDetails.LIGHTER, five = true)
        assertEquals(1, ini().readLines().count { it == "r.Nanite.PersistentThreadsCulling=0" })
        UnrealDetails.apply(tmp.root, listOf("Chained"), UnrealDetails.FULL, five = true)
        assertEquals("[SystemSettings]\nr.Nanite.PersistentThreadsCulling=0\n", ini().readText())
        UnrealDetails.apply(tmp.root, listOf("Chained"), UnrealDetails.FULL)
        assertEquals("", ini().readText().trim())
    }

    @Test fun `a file with two bytes a letter is left alone`() {
        val bytes = byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 'a'.code.toByte(), 0)
        ini().apply { parentFile.mkdirs(); writeBytes(bytes) }
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FASTEST)
        assertTrue(bytes.contentEquals(ini().readBytes()))
    }

    @Test fun `slow games get lighter from start to start`() {
        assertEquals(UnrealDetails.FULL, UnrealDetails.next(UnrealDetails.FULL, null))
        assertEquals(UnrealDetails.FULL, UnrealDetails.next(UnrealDetails.FULL, 58f))
        assertEquals(UnrealDetails.LIGHTER, UnrealDetails.next(UnrealDetails.FULL, 38f))
        assertEquals(UnrealDetails.FASTEST, UnrealDetails.next(UnrealDetails.FULL, 22f))
        assertEquals(UnrealDetails.FASTEST, UnrealDetails.next(UnrealDetails.LIGHTER, 40f))
        assertEquals(UnrealDetails.FASTEST, UnrealDetails.next(UnrealDetails.FASTEST, 25f))
        // Nicer again with speed to spare on a cool device, but not to what was slow before.
        assertEquals(UnrealDetails.LIGHTER, UnrealDetails.next(UnrealDetails.FASTEST, 59f, 38f))
        assertEquals(UnrealDetails.FASTEST, UnrealDetails.next(UnrealDetails.FASTEST, 59f, 38f, mapOf(UnrealDetails.LIGHTER to 41f)))
        assertEquals(UnrealDetails.FASTEST, UnrealDetails.next(UnrealDetails.FASTEST, 59f, 43f))
        assertEquals(UnrealDetails.FASTEST, UnrealDetails.next(UnrealDetails.FASTEST, 59f))
        assertEquals(UnrealDetails.FULL, UnrealDetails.next(UnrealDetails.FULL, 59f, 38f))
        // Lighter when it gets hot, however fast.
        assertEquals(UnrealDetails.LIGHTER, UnrealDetails.next(UnrealDetails.FULL, 59f, 46f))
        val known = mapOf(UnrealDetails.FULL to 38.5f, UnrealDetails.LIGHTER to 52f)
        assertEquals(known, UnrealDetails.known(UnrealDetails.written(known)))
        assertEquals(emptyMap(), UnrealDetails.known("9=1 x 1="))
    }

    @Test fun `a game's own shadows stay when its details get lighter`() {
        val prefix = java.nio.file.Files.createTempDirectory("shadows").toFile()
        try {
            val known = io.github.prayasj.portkraken.core.library.PcSettings.parse(java.io.File("../app/src/main/assets/pc-settings-own.json").readText()).of(listOf("epic:other", "steam:1426210"))!!
            val folder = io.github.prayasj.portkraken.core.library.WindowsFolder(prefix, prefix)
            val file = java.io.File(prefix, "drive_c/users/steamuser/AppData/Local/ItTakesTwo/Saved/Config/WindowsNoEditor/Engine.ini")
            // Lighter from before the app knew of them, then two more starts.
            file.parentFile.mkdirs()
            UnrealDetails.apply(prefix, "ItTakesTwo", UnrealDetails.FASTEST)
            assertEquals(1, file.readLines().count { it == "r.ShadowQuality=0" })
            repeat(2) {
                folder.apply(known)
                UnrealDetails.apply(prefix, "ItTakesTwo", UnrealDetails.FASTEST)
                assertEquals(listOf("r.ShadowQuality=2"), file.readLines().filter { it.startsWith("r.ShadowQuality") })
                assertEquals(listOf("r.Shadow.CSM.MaxCascades=1"), file.readLines().filter { it.startsWith("r.Shadow.CSM.MaxCascades") })
                assertEquals(1, file.readLines().count { it == "foliage.DensityScale=0" })
            }
        } finally {
            prefix.deleteRecursively()
        }
    }
}
