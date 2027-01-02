package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.GameFiles
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameFilesTest {
    private val temp = Files.createTempDirectory("files").toFile()
    private val game = File(temp, "game").apply { mkdirs() }
    private val files = GameFiles(game)

    @AfterTest
    fun clean() { temp.deleteRecursively() }

    private fun put(path: String, text: String = path) = File(game, path).apply { parentFile?.mkdirs(); writeText(text) }

    @Test
    fun listsFoldersFirst() {
        put("b.txt"); put("a.txt"); put("Data/x.pak"); put(".portkraken-synced-1")
        assertEquals(listOf("Data", "a.txt", "b.txt"), files.list("").map { it.name })
        assertEquals("Data/x.pak", files.list("Data").single().path)
    }

    @Test
    fun neverLeadsOutOfTheGame() {
        val other = File(temp, "other").apply { mkdirs() }
        File(other, "keep").writeText("keep")
        Files.createSymbolicLink(File(game, "link").toPath(), other.toPath())
        assertNull(files.file("../other"))
        assertNull(files.file("link/keep"))
        assertFalse(files.delete("link/keep"))
        assertFalse(files.delete(""))
        assertNull(files.named("", "../x"))
        assertTrue(File(other, "keep").exists())
    }

    @Test
    fun renamesWithoutWritingOver() {
        put("a.txt"); put("b.txt")
        assertFalse(files.rename("a.txt", "b.txt"))
        assertTrue(files.rename("a.txt", "c.txt"))
        assertEquals("a.txt", File(game, "c.txt").readText())
    }

    @Test
    fun mergesOverWhatIsThere() {
        put("Data/a", "old")
        val from = File(temp, "new").apply { File(this, "a").apply { parentFile?.mkdirs(); writeText("new") }; File(this, "b").writeText("b"); File(this, "empty").mkdir() }
        assertEquals(listOf("a"), files.clashes(from, "Data"))
        files.merge(from, "Data")
        assertEquals("new", File(game, "Data/a").readText())
        assertEquals("b", File(game, "Data/b").readText())
        assertTrue(File(game, "Data/empty").isDirectory)
    }

    @Test
    fun textIsToldByWhatIsInIt() {
        assertTrue(GameFiles.isText("width=1280\r\n\tvsync=0\n".toByteArray()))
        assertTrue(GameFiles.isText(ByteArray(0)))
        assertTrue(GameFiles.isText(byteArrayOf(0xff.toByte(), 0xfe.toByte(), 'a'.code.toByte(), 0)))
        assertFalse(GameFiles.isText(byteArrayOf('M'.code.toByte(), 'Z'.code.toByte(), 0, 3)))
    }

    @Test
    fun textKeepsItsEncoding() {
        val wide = byteArrayOf(0xff.toByte(), 0xfe.toByte()) + "a=1".toByteArray(Charsets.UTF_16LE)
        assertEquals("a=1", GameFiles.read(wide).words)
        assertContentEquals(wide, GameFiles.read(wide).bytes("a=1"))
        val latin = byteArrayOf('n'.code.toByte(), 0xe9.toByte())
        assertContentEquals(latin, GameFiles.read(latin).let { it.bytes(it.words) })
    }
}
