package app.amphora.sdk.engine

import app.amphora.sdk.internal.engine.EngineRepair
import app.amphora.sdk.internal.engine.plainPictures
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class EngineRepairTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    private val old = ByteArray(0x18000) { it.toByte() }.also { hex("e2031faa").copyInto(it, 0x17a94) }
    private val new = old.copyOf().also { hex("c2cef410").copyInto(it, 0x17a94) }

    @Test fun `only the file it was made for is changed, once`() = runBlocking {
        val file = File(tmp.root, "a.so").apply { writeBytes(old) }
        repeat(2) {
            assertTrue(EngineRepair.repair(file, sha(old), sha(new)))
            assertArrayEquals(new, file.readBytes())
        }
        assertEquals(1, tmp.root.list()!!.size)
    }

    @Test fun `a locked engine is changed and locked again`() = runBlocking {
        val folder = tmp.newFolder("engine")
        val file = File(folder, "a.so").apply { writeBytes(old); setExecutable(true, true); setWritable(false, false) }
        folder.setWritable(false, false)
        try {
            assertTrue(EngineRepair.repair(file, sha(old), sha(new)))
            assertArrayEquals(new, file.readBytes())
            assertFalse(java.nio.file.Files.getPosixFilePermissions(folder.toPath()).any { it.name.endsWith("WRITE") })
            assertFalse(java.nio.file.Files.getPosixFilePermissions(file.toPath()).any { it.name.endsWith("WRITE") })
        } finally {
            folder.setWritable(true, true)
        }
    }

    @Test fun `pictures are plain where the engine misreads compressed ones`() {
        assertTrue(plainPictures(830, 37))
        assertTrue(plainPictures(830, 36))
        assertTrue(plainPictures(750, 37))
        assertFalse(plainPictures(735, 36))
        assertFalse(plainPictures(null, 36))
    }

    @Test fun `another file stays as it is`() = runBlocking {
        val file = File(tmp.root, "a.so").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertFalse(EngineRepair.repair(file, sha(old), sha(new)))
        assertArrayEquals(byteArrayOf(1, 2, 3), file.readBytes())
        assertFalse(EngineRepair.apply(tmp.root))
    }
}
