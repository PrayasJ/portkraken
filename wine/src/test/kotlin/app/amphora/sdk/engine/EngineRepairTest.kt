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
    private fun ByteArray.scan(vkey: Int) = (this[0x58c0 + vkey * 2].toInt() and 0xff) or ((this[0x58c1 + vkey * 2].toInt() and 0xff) shl 8)
    private fun ByteArray.scan(vkey: Int, code: Int) { this[0x58c0 + vkey * 2] = code.toByte(); this[0x58c1 + vkey * 2] = (code shr 8).toByte() }

    /** Each key from Left Shift on with the code of the one before it, like the engine has them. */
    private val old = ByteArray(0x18000).also { b ->
        hex("e2031faa").copyInto(b, 0x17a94)
        hex("3a000014").copyInto(b, 0x101bc)
        hex("a800009008017239").copyInto(b, 0x10250)
        mapOf(0x9f to 0x77, 0x57 to 0x11, 0xa1 to 0x2a, 0xa2 to 0x36, 0xa3 to 0x1d, 0xa4 to 0x11d, 0xa5 to 0x38, 0xa6 to 0x138, 0xbb to 0x27, 0xff to 0x59)
            .forEach { (vkey, code) -> b.scan(vkey, code) }
    }
    private val new = old.copyOf().also { assertTrue(EngineRepair.correct(it)) }

    @Test fun `every key gets its own scan code`() {
        assertArrayEquals(hex("c2cef410"), new.copyOfRange(0x17a94, 0x17a98))
        mapOf(0xa0 to 0x2a, 0xa1 to 0x36, 0xa2 to 0x1d, 0xa3 to 0x11d, 0xa4 to 0x38, 0xa5 to 0x138, 0xba to 0x27, 0xfe to 0x59, 0xff to 0)
            .forEach { (vkey, code) -> assertEquals("%x".format(vkey), code, new.scan(vkey)) }
        assertEquals("before them nothing moves", 0x77, new.scan(0x9f))
        assertEquals(0x11, new.scan(0x57))
        assertFalse("never twice", EngineRepair.correct(new.copyOf()))
    }

    @Test fun `letters and digits type themselves`() {
        assertArrayEquals(hex("26000014"), new.copyOfRange(0x101bc, 0x101c0))
        assertArrayEquals(hex("1500001488c200511f29007183000054880601511f690071e2010054f503142a17000014"), new.copyOfRange(0x10250, 0x10274))
    }

    /** The engine itself, where a copy is at hand: PK_ENGINE is as it is downloaded or with the first correction. */
    @Test fun `the engine becomes what it should`() {
        val engine = System.getenv("PK_ENGINE")?.let(::File)?.takeIf { it.isFile } ?: return
        val bytes = engine.readBytes()
        assertTrue(EngineRepair.correct(bytes))
        assertEquals(EngineRepair.AFTER, sha(bytes))
    }

    @Test fun `only the file it was made for is changed, once`() = runBlocking {
        val file = File(tmp.root, "a.so").apply { writeBytes(old) }
        repeat(2) {
            assertTrue(EngineRepair.repair(file, setOf(sha(old)), sha(new)))
            assertArrayEquals(new, file.readBytes())
        }
        assertEquals(1, tmp.root.list()!!.size)
    }

    @Test fun `a locked engine is changed and locked again`() = runBlocking {
        val folder = tmp.newFolder("engine")
        val file = File(folder, "a.so").apply { writeBytes(old); setExecutable(true, true); setWritable(false, false) }
        folder.setWritable(false, false)
        try {
            assertTrue(EngineRepair.repair(file, setOf(sha(old)), sha(new)))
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
        assertFalse(EngineRepair.repair(file, setOf(sha(old)), sha(new)))
        assertArrayEquals(byteArrayOf(1, 2, 3), file.readBytes())
        assertFalse(EngineRepair.apply(tmp.root))
    }
}
