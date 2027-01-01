package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.Cab
import io.github.prayasj.portkraken.core.library.PcPartList
import io.github.prayasj.portkraken.core.library.PcParts
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.Deflater
import kotlin.random.Random
import org.junit.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PcPartsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val text = ByteArray(100_000) { "a library with words that come again ".toByteArray()[it % 37] }
    private val noise = Random(1).nextBytes(70_001)

    /** A cabinet with one folder; [blocks] are its data, each with the size it unpacks to. */
    private fun cab(method: Int, files: Map<String, ByteArray>, blocks: List<Pair<ByteArray, Int>>): ByteArray {
        val names = files.keys.sumOf { 16 + it.length + 1 }
        val data = 44 + names
        val total = data + blocks.sumOf { 8 + it.first.size }
        val b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        b.put("MSCF".toByteArray()).putInt(0).putInt(total).putInt(0).putInt(44).putInt(0).put(3).put(1).putShort(1).putShort(files.size.toShort()).putShort(0).putInt(0)
        b.putInt(data).putShort(blocks.size.toShort()).putShort(method.toShort())
        var at = 0
        for ((name, bytes) in files) {
            b.putInt(bytes.size).putInt(at).putShort(0).putInt(0).putShort(0).put(name.toByteArray()).put(0)
            at += bytes.size
        }
        for ((packed, size) in blocks) b.putInt(0).putShort(packed.size.toShort()).putShort(size.toShort()).put(packed)
        return b.array()
    }

    private fun msZip(files: Map<String, ByteArray>): ByteArray {
        val all = files.values.fold(ByteArray(0)) { a, x -> a + x }
        val blocks = (all.indices step 32768).map { from ->
            val part = all.copyOfRange(from, minOf(from + 32768, all.size))
            val deflater = Deflater(9, true)
            if (from > 0) deflater.setDictionary(all.copyOfRange(from - 32768, from))
            deflater.setInput(part); deflater.finish()
            val out = ByteArray(40000); val n = deflater.deflate(out)
            "CK".toByteArray() + out.copyOf(n) to part.size
        }
        return cab(1, files, blocks)
    }

    /** LZX with stored blocks only, of [size] bytes each: how it keeps what doesn't get smaller. */
    private fun lzx(name: String, bytes: ByteArray, size: Int): ByteArray {
        val frames = ArrayList<Pair<ByteArray, Int>>()
        var at = 0
        var left = 0
        var before = 0
        while (at < bytes.size) {
            val end = minOf(at + 32768, bytes.size)
            val length = end - at
            val out = ByteArrayOutputStream()
            var first = at == 0
            while (at < end) {
                if (left == 0) {
                    left = minOf(size, bytes.size - at); before = left
                    // One bit that no calls are changed, then three for the kind and 24 for the size, in words.
                    var bits = 3L shl 24 or left.toLong()
                    bits = bits shl if (first) 4 else 5
                    for (word in listOf((bits shr 16).toInt(), bits.toInt())) { out.write(word and 0xff); out.write(word shr 8 and 0xff) }
                    repeat(3) { out.write(byteArrayOf(1, 0, 0, 0)) }
                }
                first = false
                val n = minOf(left, end - at)
                out.write(bytes, at, n)
                at += n; left -= n
                if (left == 0 && before % 2 == 1) out.write(0)
            }
            frames += out.toByteArray() to length
        }
        return cab(3 or (15 shl 8), mapOf(name to bytes), frames)
    }

    private fun read(cab: ByteArray, at: Int = 0): Map<String, ByteArray> = HashMap<String, ByteArray>().also { all -> Cab(ByteBuffer.wrap(cab), at).extract({ true }) { n, b -> all[n] = b } }

    @Test fun `cabinets are read, wherever they start`() {
        val cab = msZip(mapOf("a.dll" to text, "empty.dll" to ByteArray(0), "b.dll" to noise))
        val installer = "MZ something".toByteArray() + cab
        assertEquals(12, Cab.find(installer))
        val files = read(installer, 12)
        assertContentEquals(text, files["a.dll"])
        assertContentEquals(noise, files["b.dll"])
        assertEquals(0, files.getValue("empty.dll").size)
        val some = ArrayList<String>()
        Cab(ByteBuffer.wrap(cab)).extract({ it == "b.dll" }) { n, _ -> some += n }
        assertEquals(listOf("b.dll"), some)
        assertEquals(-1, Cab.find("nothing here, only words and more words".toByteArray()))
    }

    @Test fun `LZX goes on after stored blocks of any length`() {
        for (size in listOf(70_001, 32768, 1305, 40_000)) assertContentEquals(noise, read(lzx("n.dll", noise, size))["n.dll"], "blocks of $size")
    }

    @Test fun `a damaged cabinet is refused`() {
        for (cab in listOf(msZip(mapOf("a.dll" to text)), lzx("a.dll", noise, 1305))) {
            assertFailsWith<IOException> { read(cab.copyOf(cab.size / 2)) }
            // Whatever is changed, it ends, and with nothing but this error.
            for (i in cab.indices step 97) try { read(cab.clone().also { it[i] = (it[i] + 77).toByte() }) } catch (_: IOException) {}
        }
    }

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    @Test fun `parts are fetched once, linked, and taken out again`() {
        val inner = msZip(mapOf("D3DX9_30.dll" to text, "readme.txt" to noise))
        val pack = msZip(mapOf("one_x86.cab" to inner, "one_x64.cab" to inner))
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(Buffer().write(pack.copyOf(1000))).setHeader("Content-Length", "1000"))
            server.enqueue(MockResponse().setResponseCode(206).setHeader("Content-Range", "bytes 1000-${pack.size - 1}/${pack.size}").setBody(Buffer().write(pack.copyOfRange(1000, pack.size))))
            val takes = listOf("x86", "x64").map { PcPartList.Take("dx", "d3dx9*.dll", it, listOf("*_$it*")) }
            val list = PcPartList(mapOf("dx" to PcPartList.Source("${server.url("/dx")}", sha(pack), pack.size.toLong())), mapOf("d3dx9" to takes))
            val parts = PcParts(list, File(tmp.root, "store"), File(tmp.root, "temp"), OkHttpClient())
            assertEquals(pack.size.toLong(), parts.bytes(listOf("d3dx9")))
            // The connection ends early: nothing is there yet, and the rest is fetched the next time.
            assertFailsWith<IOException> { parts.get(listOf("d3dx9"), {}, { false }) }
            assertFalse(parts.has("d3dx9"))
            parts.get(listOf("d3dx9"), {}, { false })
            assertEquals(2, server.requestCount)
            server.takeRequest(); assertEquals("bytes=1000-", server.takeRequest().getHeader("Range"))
            assertEquals(0, parts.bytes(listOf("d3dx9")))
            assertEquals(mapOf("d3dx9_30" to "n,b"), parts.orders(listOf("d3dx9")))

            val prefix = File(tmp.root, "prefix")
            val engine = File(tmp.root, "engine.dll").apply { writeText("engine") }
            val own = File(prefix, "drive_c/windows/system32/d3dx9_30.dll").apply { parentFile!!.mkdirs() }
            val other = File(prefix, "drive_c/windows/syswow64/d3dx9_30.dll").apply { parentFile!!.mkdirs() }
            Files.createSymbolicLink(own.toPath(), engine.toPath())
            repeat(2) {
                parts.link(prefix, listOf("d3dx9"))
                assertContentEquals(text, own.readBytes())
                assertContentEquals(text, other.readBytes())
                assertEquals("engine", engine.readText())
            }
            repeat(2) {
                parts.link(prefix, emptyList())
                assertEquals("engine", own.readText())
                assertFalse(other.exists())
            }
            parts.tidy(emptySet())
            assertFalse(parts.has("d3dx9"))
        }
    }

    @Test fun `a file that isn't the expected one is not used`() {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("something else"))
            val list = PcPartList(mapOf("s" to PcPartList.Source("${server.url("/")}", sha(text), 14)), mapOf("p" to listOf(PcPartList.Take("s", "*.dll", "x86"))))
            val parts = PcParts(list, File(tmp.root, "store"), File(tmp.root, "temp"), OkHttpClient())
            assertFailsWith<IOException> { parts.get(listOf("p"), {}, { false }) }
            assertFalse(parts.has("p"))
            assertEquals(0, File(tmp.root, "temp").walk().count { it.isFile })
        }
    }

    private fun tar(files: Map<String, ByteArray>): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        fun entry(name: String, kind: Char, data: ByteArray) {
            val head = ByteArray(512)
            fun put(at: Int, text: String) = text.toByteArray().copyInto(head, at)
            put(0, name.take(100)); put(124, "%011o".format(data.size)); head[156] = kind.code.toByte(); put(257, "ustar  "); put(148, "        ")
            put(148, "%06o".format(head.sumOf { it.toInt() and 0xff }) + "\u0000 ")
            out.write(head); out.write(data); out.write(ByteArray((512 - data.size % 512) % 512))
        }
        for ((name, data) in files) {
            if (name.endsWith("/")) { entry(name, '5', data); continue }
            if (name.length > 100) entry("././@LongLink", 'L', name.toByteArray() + 0)
            entry(name, '0', data)
        }
        out.write(ByteArray(1024))
        return out.toByteArray()
    }

    private fun xz(bytes: ByteArray) = java.io.ByteArrayOutputStream().also { o -> org.tukaani.xz.XZOutputStream(o, org.tukaani.xz.LZMA2Options(1)).use { it.write(bytes) } }.toByteArray()

    @Test fun `a whole folder comes out of an archive, and Wine finds it`() {
        val long = "net-1/lib/" + "deep/".repeat(25) + "long.dll"
        val pack = xz(tar(linkedMapOf("net-1/" to ByteArray(0), "net-1/bin/mono.dll" to noise, long to text, "net-1/lib/4-api/x.dll" to text, "other/y.dll" to text)))
        val bad = xz(tar(mapOf("net-1/../../z.dll" to text)))
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(Buffer().write(bad)))
            server.enqueue(MockResponse().setBody(Buffer().write(pack)))
            fun parts(of: ByteArray) = PcParts(
                PcPartList(mapOf("net" to PcPartList.Source("${server.url("/")}", sha(of), of.size.toLong(), tar = true)), mapOf("mono" to listOf(PcPartList.Take("net", "net-1", "all", without = listOf("lib/*-api/*"))))),
                File(tmp.root, "store"), File(tmp.root, "temp"), OkHttpClient(),
            )
            assertFailsWith<IOException> { parts(bad).get(listOf("mono"), {}, { false }) }
            assertFalse(parts(bad).has("mono"))
            val parts = parts(pack)
            parts.get(listOf("mono"), {}, { false })
            val whole = File(tmp.root, "store/mono/all")
            assertEquals(setOf("bin/mono.dll", long.removePrefix("net-1/")), whole.walk().filter { it.isFile }.map { it.relativeTo(whole).path }.toSet())
            assertContentEquals(noise, File(whole, "bin/mono.dll").readBytes())
            // It replaces none of Wine's libraries.
            assertEquals(emptyMap(), parts.orders(listOf("mono")))
            val prefix = File(tmp.root, "prefix2").apply { mkdirs() }
            repeat(2) { parts.link(prefix, listOf("mono")); assertTrue(File(prefix, "drive_c/windows/mono/mono-2.0/bin/mono.dll").isFile) }
            repeat(2) { parts.link(prefix, emptyList()); assertFalse(Files.exists(File(prefix, "drive_c/windows/mono/mono-2.0").toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) }
            assertTrue(File(whole, "bin/mono.dll").isFile)
        }
    }

    @Test fun `PhysX lies where games look, and only the start of a download is taken`() {
        val pack = javaClass.getResourceAsStream("/packed.7z.bin")!!.readBytes()
        MockWebServer().use { server ->
            // The server has more than is wanted.
            repeat(2) { server.enqueue(MockResponse().setBody(Buffer().write(pack + noise))) }
            fun parts(renamed: Map<String, String>) = PcParts(
                PcPartList(mapOf("p" to PcPartList.Source("${server.url("/")}", sha(pack), pack.size.toLong(), seven = true)), mapOf("physx" to listOf(PcPartList.Take("p", "b", "all", renamed = renamed)))),
                File(tmp.root, "store"), File(tmp.root, "temp"), OkHttpClient(),
            )
            val parts = parts(mapOf("two.dll" to "core.dll"))
            parts.get(listOf("physx"), {}, { false })
            assertEquals(listOf("core.dll"), File(tmp.root, "store/physx/all").list()!!.toList())
            val prefix = tmp.newFolder("prefix")
            val place = File(prefix, "drive_c/Program Files (x86)/NVIDIA Corporation/PhysX")
            repeat(2) { parts.link(prefix, listOf("physx")); assertTrue(File(place, "core.dll").isFile) }
            parts.link(prefix, emptyList())
            assertFalse(Files.exists(place.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
        }
    }

    @Test fun `every part a fix asks for is in the app's list`() {
        val assets = listOf("../app/src/main/assets", "app/src/main/assets").map(::File).first { it.isDirectory }
        val list = PcPartList.parse(File(assets, "pc-parts.json").readText())
        assertTrue(list.parts.values.flatten().all { it.from in list.sources && it.arch in if (list.sources.getValue(it.from).run { seven || tar && url.endsWith(".xz") }) setOf("all") else setOf("x86", "x64") })
        assertTrue(list.sources.values.all { it.url.startsWith("https://") && it.sha256.length == 64 && it.bytes > 0 })
        val asked = Regex(""""install": \[([^]]*)]""").findAll(File(assets, "pc-settings.json").readText()).flatMap { it.groupValues[1].split(", ") }.map { it.trim('"') }.toSet()
        assertTrue(asked.size > 10)
        assertEquals(emptySet(), asked - list.parts.keys)
    }
}
