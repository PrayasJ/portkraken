package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.ModArchive
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ModArchiveTest {
    @get:Rule val temp = TemporaryFolder()
    private fun zip(vararg files: Pair<String, String>): File = temp.newFile().also { f -> ZipOutputStream(f.outputStream()).use { z -> files.forEach { (n, t) -> z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } } }
    private fun all(dir: File) = dir.walkTopDown().filter(File::isFile).map { it.relativeTo(dir).path }.sorted().toList()

    @Test fun `a zip without the folder around it`() {
        val into = temp.newFolder()
        ModArchive.unpack(zip("Mod/a.txt" to "a", "Mod/b/c.txt" to "c", "__MACOSX/x" to ""), into) { true }
        assertEquals(listOf("a.txt", "b/c.txt"), all(into))
    }

    @Test fun `a 7z`() {
        val file = temp.newFile().apply { writeBytes(ModArchiveTest::class.java.getResource("/packed.7z.bin")!!.readBytes().drop(3000).toByteArray()) }
        val into = temp.newFolder()
        ModArchive.unpack(file, into) { true }
        assertEquals(listOf("b/two.dll", "note.txt", "one.dll"), all(into))
    }

    @Test fun `what isn't one, what leaves its folder, and no space`() {
        val into = temp.newFolder()
        assertFailsWith<ModArchive.Unfit> { ModArchive.unpack(temp.newFile().apply { writeText("Rar!") }, into) { true } }
        assertFailsWith<ModArchive.Unfit> { ModArchive.unpack(temp.newFile().apply { writeBytes(byteArrayOf(0x37, 0x7a, 0xbc.toByte(), 0xaf.toByte(), 0x27, 0x1c, 0, 4)) }, into) { true } }
        assertFailsWith<ModArchive.Unfit> { ModArchive.unpack(zip("../../x" to "x"), into) { true } }
        assertFailsWith<ModArchive.Full> { ModArchive.unpack(zip("x" to "x"), into) { false } }
        assertEquals(emptyList(), all(into).filter { File(into, it).length() > 0 })
    }
}
