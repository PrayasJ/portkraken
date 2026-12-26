package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.SevenZ
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SevenZTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Made by 7-Zip as installers are: BCJ2 with LZMA2 and LZMA, behind 3000 bytes of something else. */
    private val packed = javaClass.getResourceAsStream("/packed.7z.bin")!!.readBytes()
    private fun file(bytes: ByteArray) = tmp.newFile().apply { writeBytes(bytes) }
    private fun read(file: File, wanted: (String) -> Boolean = { true }): Map<String, String> = buildMap {
        SevenZ(file).use { it.files(wanted) { path, data -> put(path, MessageDigest.getInstance("SHA-256").digest(data.readBytes()).joinToString("") { b -> "%02x".format(b) }) } }
    }

    @Test fun `programs come out as they went in`() {
        val all = read(file(packed))
        assertEquals("b99a450a76c6b68d6f28f36b152ed92e79d2fe5188232263d568f752477c6e8c", all["one.dll"])
        assertEquals("4adf4ced4e09a00a3351dc3c962f45d753aa38fc7357dca821061a93a887f4e8", all["b/two.dll"])
        assertEquals(setOf("one.dll", "b/two.dll", "note.txt"), all.keys)
    }

    @Test fun `only what is wanted`() {
        assertEquals(setOf("b/two.dll"), read(file(packed)) { it.startsWith("b/") }.keys)
    }

    @Test fun `damage is an error and nothing else`() {
        assertFailsWith<IOException> { read(file(packed.copyOf(packed.size - 40))) }
        assertFailsWith<IOException> { read(file(ByteArray(5000))) }
        val random = Random(3)
        repeat(300) {
            val bad = packed.copyOf()
            repeat(3) { bad[random.nextInt(3000, bad.size)] = random.nextInt().toByte() }
            try { read(file(bad)) } catch (_: IOException) {}
        }
    }
}
