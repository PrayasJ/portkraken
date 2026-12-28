package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.RemoteZip
import okhttp3.OkHttpClient
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class RemoteZipTest {
    private val big = Random(1).nextBytes(400_000)
    private val text = "kraken ".repeat(5000).toByteArray()

    private fun zip(files: Map<String, ByteArray>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (name, bytes) -> z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() } }
    }.toByteArray()

    private fun <T> serve(zip: ByteArray, ranges: Boolean = true, asked: (Long) -> Unit = {}, use: (RemoteZip) -> T): T = MockWebServer().use { server ->
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (!ranges) return MockResponse.Builder().body(Buffer().write(zip)).build()
                val (from, to) = request.headers["Range"]!!.removePrefix("bytes=").split('-')
                val start = if (from.isEmpty()) maxOf(0, zip.size - to.toInt()) else from.toInt()
                val end = if (from.isEmpty()) zip.size else minOf(zip.size, to.toInt() + 1)
                asked((end - start).toLong())
                return MockResponse.Builder().code(206).addHeader("Content-Range", "bytes $start-${end - 1}/${zip.size}").body(Buffer().write(zip, start, end - start)).build()
            }
        }
        server.start()
        use(RemoteZip(OkHttpClient(), server.url("/a.zip").toString()))
    }

    @Test fun `only what is asked for is fetched`() {
        var fetched = 0L
        val files = serve(zip(mapOf("big.bin" to big, "lib/a.dll" to text, "empty" to ByteArray(0))), asked = { fetched += it }) { it.files(setOf("a.dll", "empty")) }
        assertContentEquals(text, files["a.dll"])
        assertEquals(0, files["empty"]!!.size)
        assertTrue(fetched < 70_000, "$fetched")
    }

    @Test fun `what is missing, too big or damaged is an error`() {
        val zip = zip(mapOf("a" to text, "b" to big))
        serve(zip) { z ->
            assertFailsWith<IOException> { z.files(setOf("c")) }
            assertFailsWith<IOException> { z.files(setOf("b"), most = 1000) }
        }
        assertFailsWith<IOException> { serve(zip.copyOf().also { it[zip.size / 2]++ }) { it.files(setOf("b")) } }
        assertFailsWith<IOException> { serve(ByteArray(100)) { it.files(setOf("a")) } }
        assertFailsWith<IOException> { serve(zip, ranges = false) { it.files(setOf("a")) } }
    }
}
