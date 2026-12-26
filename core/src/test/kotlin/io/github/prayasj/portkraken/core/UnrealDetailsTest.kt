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

    @Test fun `what others wrote is kept, and everything of ours goes again`() {
        val before = "[Core.System]\r\nPaths=../../../Engine/Content\r\n\r\n[SystemSettings]\r\nr.ShadowQuality=3\r\n\r\n[Other]\r\na=b\r\n"
        ini().apply { parentFile.mkdirs(); writeText(before) }
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FASTEST)
        val fast = ini().readText()
        assertTrue("r.ShadowQuality=3\r\n" in fast && "r.ShadowQuality=0" !in fast)
        assertTrue("r.DetailMode=0\r\n" in fast.substringBefore("[Other]"))
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.LIGHTER)
        val lighter = ini().readText()
        assertFalse("r.DetailMode" in lighter)
        assertEquals(1, Regex("r\\.VolumetricFog=").findAll(lighter).count())
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FULL)
        assertEquals(before, ini().readText())
        assertEquals(listOf("Engine.ini"), ini().parentFile.list()!!.toList())
        assertFalse(ini("WindowsNoEditor").exists())
    }

    @Test fun `a value the player changed since stays`() {
        ini().parentFile.mkdirs()
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.LIGHTER)
        ini().writeText(ini().readText().replace("r.MaxAnisotropy=4", "r.MaxAnisotropy=16"))
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FULL)
        assertEquals("[SystemSettings]\nr.MaxAnisotropy=16\n", ini().readText())
    }

    @Test fun `before the first start both places are filled, and nothing is made for full details`() {
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FULL)
        assertFalse(File(tmp.root, "drive_c").exists())
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.LIGHTER)
        assertTrue(ini().isFile && ini("WindowsNoEditor").isFile)
        UnrealDetails.apply(tmp.root, "Chained", UnrealDetails.FULL)
        assertEquals("", ini().readText())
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
    }
}
