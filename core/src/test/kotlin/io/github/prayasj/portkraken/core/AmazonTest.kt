package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.amazon.AmazonAnswers
import io.github.prayasj.portkraken.core.amazon.AmazonBuild
import io.github.prayasj.portkraken.core.amazon.AmazonManifest
import io.github.prayasj.portkraken.core.amazon.AmazonSignIn
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.LZMAOutputStream
import org.tukaani.xz.XZOutputStream

class AmazonTest {
    private fun field(number: Int, bytes: ByteArray) = varint((number shl 3 or 2).toLong()) + varint(bytes.size.toLong()) + bytes
    private fun number(number: Int, value: Long) = varint((number shl 3).toLong()) + varint(value)
    private fun varint(value: Long): ByteArray {
        val out = ByteArrayOutputStream()
        var left = value
        while (left >= 0x80) { out.write((left and 0x7f).toInt() or 0x80); left = left ushr 7 }
        out.write(left.toInt())
        return out.toByteArray()
    }

    private fun manifest(path: String, pack: (ByteArray) -> ByteArray, packed: Boolean = true): ByteArray {
        val hash = number(1, 0) + field(2, byteArrayOf(0x0a, 0xff.toByte()))
        val file = field(1, path.toByteArray()) + number(3, 70_000) + field(5, hash)
        val list = field(1, field(1, "main".toByteArray()) + field(2, file))
        val header = field(1, number(1, if (packed) 1 else 0))
        return byteArrayOf(0, 0, 0, header.size.toByte()) + header + pack(list)
    }

    private val xz: (ByteArray) -> ByteArray = { raw -> ByteArrayOutputStream().also { o -> XZOutputStream(o, LZMA2Options()).use { it.write(raw) } }.toByteArray() }
    private val lzma: (ByteArray) -> ByteArray = { raw -> ByteArrayOutputStream().also { o -> LZMAOutputStream(o, LZMA2Options(), raw.size.toLong()).use { it.write(raw) } }.toByteArray() }

    @Test fun `a list of files is read, packed either way`() {
        for (pack in listOf(xz, lzma)) {
            val file = AmazonManifest.files(manifest("Data\\game.bin", pack), signed = false).single()
            assertEquals("Data/game.bin", file.path)
            assertEquals(70_000, file.size)
            assertEquals("0aff", file.hash)
            val planned = AmazonManifest.plan("pc:amazon:x", "X", "e1", listOf(file)).files.single()
            assertEquals("e1 0aff", planned.ref)
            assertEquals("0aff", planned.sha256)
        }
    }

    @Test fun `a list that isn't signed, or leaves the folder, is turned down`() {
        assertFailsWith<IllegalArgumentException> { AmazonManifest.files(manifest("a", xz)) }
        assertFailsWith<IllegalArgumentException> { AmazonManifest.files(manifest("..\\a", xz), signed = false) }
    }

    @Test fun `the code is taken from amazon's own address only`() {
        assertEquals("AB+c", AmazonAnswers.code("https://www.amazon.com/?openid.mode=id_res&openid.oa2.authorization_code=AB%2Bc"))
        assertNull(AmazonAnswers.code("https://www.amazon.com.example.org/?openid.oa2.authorization_code=x"))
        assertNull(AmazonAnswers.code("https://www.amazon.com/ap/signin?openid.oa2.code_challenge=x"))
    }

    @Test fun `a sign-in asks with its own device and challenge`() {
        val url = AmazonSignIn("00", "verifier").url()
        assert("openid.oa2.client_id=device%3A303023" in url) { url }
        assert("openid.oa2.code_challenge=iMnq5o6zALKXGivsnlom_0F5_WYda32GHkxlV7mq7hQ" in url) { url }
    }

    @Test fun `the account's games are read`() {
        val (games, next) = AmazonAnswers.games("""{"entitlements":[{"id":"e1","product":{"id":"p1","title":"A Game","productDetail":{"iconUrl":"https://x/i.png","details":{}}}},{"id":"e2","product":{"id":"p2"}}],"nextToken":"n"}""")
        assertEquals(listOf("A Game"), games.map { it.title })
        assertEquals("https://x/i.png", games.single().cover)
        assertEquals("n", next)
    }

    @Test fun `files are under the build's address, before its query`() {
        val build = AmazonBuild("1", "https://host/path/abc?sig=1")
        assertEquals("https://host/path/abc/manifest.proto?sig=1", build.manifest)
        assertEquals("https://host/path/abc/files/ff?sig=1", build.file("ff"))
    }

    @Test fun `fuel json names the program`() {
        val start = AmazonAnswers.fuel("""{ // how it starts
            "SchemaVersion": "2", "Main": { "Command": "bin\\Game.exe", "Args": ["-a", "two words",], }, }""")!!
        assertEquals("bin/Game.exe", start.program)
        assertEquals("-a \"two words\"", start.line())
        assertNull(AmazonAnswers.fuel("{}"))
    }
}
