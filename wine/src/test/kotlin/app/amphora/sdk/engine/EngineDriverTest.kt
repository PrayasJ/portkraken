package app.amphora.sdk.engine

import app.amphora.sdk.internal.engine.EngineDriver
import app.amphora.sdk.internal.engine.newerDriver
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest

class EngineDriverTest {
    @get:Rule val temp = TemporaryFolder()
    private val bytes = ByteArray(100_000) { (it / 7).toByte() }
    private val sum = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    private val packed = ByteArrayOutputStream().also { out -> XZOutputStream(out, LZMA2Options()).use { it.write(bytes) } }.toByteArray()

    @Test fun `is unpacked once and replaces an older one`() {
        val old = temp.newFolder("1.0"); File(old, "x").writeText("old")
        assertNull(EngineDriver.at(temp.root))
        EngineDriver.ready(temp.root, sum) { packed.inputStream() }
        assertArrayEquals(bytes, EngineDriver.at(temp.root)!!.readBytes())
        assertFalse(old.exists())
        EngineDriver.ready(temp.root, sum) { throw AssertionError("unpacked again") }
    }

    @Test fun `a wrong one is never used`() {
        assertThrows(IOException::class.java) { EngineDriver.ready(temp.root, "0".repeat(64)) { packed.inputStream() } }
        assertThrows(IOException::class.java) { EngineDriver.ready(temp.root, sum) { packed.copyOf(packed.size / 2).inputStream() } }
        assertNull(EngineDriver.at(temp.root))
        assertEquals(0, File(temp.root, EngineDriver.VERSION).list()!!.size)
    }

    @Test fun `only chips it was tried on get it`() {
        assertTrue(newerDriver(735))
        assertFalse(newerDriver(830))
        assertFalse(newerDriver(null))
    }

    @Test fun `the one in the app is the one expected`() {
        val asset = File("src/main/assets/${EngineDriver.ASSET}")
        EngineDriver.ready(temp.root) { asset.inputStream() }
        assertEquals(14_521_536, EngineDriver.at(temp.root)!!.length())
    }
}
