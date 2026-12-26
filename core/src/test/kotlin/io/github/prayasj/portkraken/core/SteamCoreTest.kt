package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.SteamCore
import io.github.prayasj.portkraken.core.library.SteamCoreList
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import kotlin.random.Random
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SteamCoreTest {
    @get:Rule val tmp = TemporaryFolder()

    private val one = Random(1).nextBytes(150_000)
    private val two = ByteArray(300_000) { (it % 11).toByte() }
    private fun packed(b: ByteArray) = ByteArrayOutputStream().also { o -> DeflaterOutputStream(o, Deflater(9, true)).use { it.write(b) } }.toByteArray()
    private fun sha(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    private val whole = ByteArray(77) + packed(one) + ByteArray(33) + packed(two) + ByteArray(5)
    private fun list(url: String, last: String = sha(two)) = SteamCoreList(
        url,
        listOf(
            SteamCoreList.Piece("one.dll", 77, packed(one).size.toLong(), one.size.toLong(), sha(one)),
            SteamCoreList.Piece("two.dll", 110L + packed(one).size, packed(two).size.toLong(), two.size.toLong(), last),
        ),
        listOf(2, 8),
    )

    private fun served(test: (MockWebServer) -> Unit) = MockWebServer().use { server ->
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val (from, to) = request.getHeader("Range")!!.removePrefix("bytes=").split('-').map(String::toInt)
                return MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes $from-$to/${whole.size}").setBody(Buffer().write(whole, from, to - from + 1))
            }
        }
        test(server)
    }

    @Test fun `each file is taken out of the package by itself`() = served { server ->
        val dir = File(tmp.root, "steam")
        val core = SteamCore(list("${server.url("/x")}"), dir, OkHttpClient())
        assertFalse(core.ready)
        assertEquals((packed(one).size + packed(two).size).toLong(), core.bytes())
        var last = 0f
        core.get({ assertTrue(it >= last); last = it }, { false })
        assertEquals(1f, last)
        assertTrue(core.ready)
        assertEquals(0, core.bytes())
        assertContentEquals(one, File(dir, "one.dll").readBytes())
        assertContentEquals(two, File(dir, "two.dll").readBytes())
        core.get({}, { false })
        assertEquals(2, server.requestCount)
        // A newer list asks for another version of one of them.
        assertFalse(SteamCore(list("${server.url("/x")}", "0".repeat(64)), dir, OkHttpClient()).ready)
    }

    @Test fun `a file that isn't the expected one is not kept`() = served { server ->
        val dir = File(tmp.root, "steam")
        val core = SteamCore(list("${server.url("/x")}", "0".repeat(64)), dir, OkHttpClient())
        assertFailsWith<IOException> { core.get({}, { false }) }
        assertFalse(core.ready)
        assertEquals(setOf("one.dll", "one.dll.sha256"), dir.list()!!.toSet())
        assertFailsWith<IOException> { core.get({}, { true }) }
    }

    @Test fun `the helper gets its note, and only once`() {
        val dir = tmp.newFolder("steam")
        val core = SteamCore(list("http://localhost/"), dir, OkHttpClient())
        File(dir, "helper.log").writeText("game started\n")
        val program = core.leaveNote(byteArrayOf(1, 2), SteamCore.SignIn("me", "token", 5), 2567870)
        assertEquals("steam.exe", program.name)
        assertContentEquals(byteArrayOf(1, 2), program.readBytes())
        assertEquals(listOf("Z:" + dir.path.replace('/', '\\'), "me", "token", "76561197960265733", "2567870", "2", "8", ""), File(dir, "helper.cfg").readText().split('\n'))
        assertEquals(SteamCore.Said.NOTHING, core.said())
        core.forgetNote()
        assertFalse(File(dir, "helper.cfg").exists())
        assertFailsWith<IOException> { core.leaveNote(byteArrayOf(1), SteamCore.SignIn("a\nb", "token", 5), 1) }
    }

    @Test fun `what the helper says is understood`() {
        assertEquals(SteamCore.Said.STARTED, SteamCore.read("signing in\nstate 1\nsigned in\nticket length 180\ngame started\ngame ended 0\n"))
        assertEquals(SteamCore.Said.NO_ANSWER, SteamCore.read("signing in\nstate 0\nno answer\n"))
        assertEquals(SteamCore.Said.NOT_OWNED, SteamCore.read("signing in\nsigned in\nnot owned\n"))
        assertEquals(SteamCore.Said.BROKEN, SteamCore.read("core not loaded 126\n"))
        assertEquals(SteamCore.Said.NOTHING, SteamCore.read("signing in\n"))
    }

    @Test fun `the app's own list has a place for each call the helper makes`() {
        val list = SteamCoreList.parse(File("../app/src/main/assets/pc-steam.json").readText())
        assertEquals(12, list.calls.size)
        assertEquals(12, Regex("""\b[eut][A-Z]\w+ = parse\(line\(\)\)""").findAll(File("../tools/steam-helper/helper.c").readText()).count())
        assertTrue(list.files.map { it.name }.containsAll(listOf("steamclient64.dll", "steamclient.dll")))
    }
}
