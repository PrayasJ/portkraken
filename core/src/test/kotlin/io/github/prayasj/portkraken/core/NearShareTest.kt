package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.download.ByteSource
import io.github.prayasj.portkraken.core.download.Opened
import io.github.prayasj.portkraken.core.download.PlannedFile
import io.github.prayasj.portkraken.core.download.SourceException
import io.github.prayasj.portkraken.core.near.NearChannel
import io.github.prayasj.portkraken.core.near.NearOffer
import io.github.prayasj.portkraken.core.near.NearPeer
import io.github.prayasj.portkraken.core.near.NearServer
import io.github.prayasj.portkraken.core.near.NearSource
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Random
import java.util.concurrent.CompletableFuture
import kotlin.concurrent.thread
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NearShareTest {
    @get:Rule val temp = TemporaryFolder()
    private val open = mutableListOf<Closeable>()
    @After fun close() = open.forEach(Closeable::close)

    private val big = ByteArray(3_000_000).also(Random(5)::nextBytes)
    private var asked: Pair<String, String>? = null

    private fun server(yes: Boolean = true): NearServer {
        val dir = temp.newFolder("game")
        File(dir, "data").mkdir()
        File(dir, "data/big.pak").writeBytes(big)
        File(dir, "mine.sav").writeText("private")
        File(dir.parentFile, "outside").writeText("outside")
        val offer = NearOffer("steam:1", "A game", dir, mapOf("data/big.pak" to 3_000_000L, "gone" to 4L, "../outside" to 7L))
        return NearServer(offer, "Tablet") { name, code -> asked = name to code; yes }.also { open += it }
    }

    private fun peer(server: NearServer): NearPeer =
        assertIs<NearPeer.Answer.Yes>(NearPeer.ask("127.0.0.1", server.port, "Phone", "steam:1") { code, _ -> shown = code }).peer.also { open += it }
    private var shown = ""

    private fun hash(name: String, bytes: ByteArray) = MessageDigest.getInstance(name).digest(bytes).joinToString("") { "%02x".format(it) }

    @Test fun `both show the same number and files come whole`() {
        val server = server()
        val peer = peer(server)
        assertEquals("Phone" to shown, asked)
        assertEquals(6, shown.length)
        assertEquals("Tablet", peer.name)
        repeat(3) { assertContentEquals(big, peer.open("data/big.pak", 3_000_000, 0)!!.use { it.readBytes() }) }
        assertContentEquals(big.copyOfRange(2_999_000, 3_000_000), peer.open("data/big.pak", 3_000_000, 2_999_000)!!.use { it.readBytes() })
        assertEquals(9_001_000, server.sent)
    }

    @Test fun `a file whose size isn't known comes whole`() {
        val peer = peer(server())
        assertContentEquals(big, peer.open("data/big.pak")!!.use { it.readBytes() })
        assertNull(peer.open("mine.sav"))
        assertNull(peer.open("gone"))
    }

    @Test fun `several files at once`() {
        val peer = peer(server())
        val all = (1..6).map { CompletableFuture.supplyAsync { peer.open("data/big.pak", 3_000_000, 0)!!.use { it.readBytes() } } }
        all.forEach { assertContentEquals(big, it.get()) }
    }

    @Test fun `nothing but the game's own files`() {
        val peer = peer(server())
        assertNull(peer.open("mine.sav", 7, 0))
        assertNull(peer.open("../outside", 7, 0))
        assertNull(peer.open("gone", 4, 0))
        assertNull(peer.open("data/big.pak", 5, 0))
        assertNull(peer.open("data/big.pak", 3_000_000, 3_000_001))
        assertNull(peer.open("data/big.pak", 3_000_000, -1))
    }

    @Test fun `no is no and another game says which`() {
        assertEquals(NearPeer.Answer.No, NearPeer.ask("127.0.0.1", server(false).port, "Phone", "steam:1") { _, _ -> })
        assertEquals(NearPeer.Answer.OtherGame("A game"), NearPeer.ask("127.0.0.1", NearServer(NearOffer("a", "A game", temp.root, emptyMap()), "T") { _, _ -> true }.also { open += it }.port, "Phone", "b") { _, _ -> })
    }

    @Test fun `after it stopped nothing comes`() {
        val server = server()
        val peer = peer(server)
        server.close()
        assertFailsWith<IOException> { peer.open("data/big.pak", 3_000_000, 0) }
    }

    /** Somebody in between has a number of their own with each side. */
    @Test fun `who sits in between shows`() {
        val real = ServerSocket(0).also { open += it }
        val fake = ServerSocket(0).also { open += it }
        val far = CompletableFuture<String>()
        val near = CompletableFuture<String>()
        thread { far.complete(NearChannel.answer(real.accept()) { null }.also { open += it }.code) }
        thread { open += NearChannel.answer(fake.accept()) { null }; open += NearChannel.meet(Socket("127.0.0.1", real.localPort)) }
        thread { near.complete(NearChannel.meet(Socket("127.0.0.1", fake.localPort)).also { open += it }.code) }
        assertNotEquals(far.get(), near.get())
    }

    @Test fun `a changed byte is noticed`() {
        val real = ServerSocket(0).also { open += it }
        val between = ServerSocket(0).also { open += it }
        val far = CompletableFuture<NearChannel>()
        thread { far.complete(NearChannel.answer(real.accept()) { null }) }
        thread {
            val a = between.accept().also { open += it }
            val b = Socket("127.0.0.1", real.localPort).also { open += it }
            thread { runCatching { b.getInputStream().copyTo(a.getOutputStream()) } }
            // The handshake whole, then one bit less.
            val input = a.getInputStream()
            var n = 0
            while (true) { val v = input.read(); if (v < 0) break; n++; b.getOutputStream().write(if (n == AFTER_HANDSHAKE + 10) v xor 1 else v) }
        }
        val near = NearChannel.meet(Socket("127.0.0.1", between.localPort)).also { open += it }
        near.send(ByteArray(40))
        near.flush()
        assertFailsWith<IOException> { far.get().also { open += it }.receive() }
    }

    private val store = object : ByteSource {
        val asked = mutableListOf<String>()
        override fun open(file: PlannedFile, offset: Long): Opened { asked += file.path; return Opened(offset, byteArrayOf().inputStream()) }
    }

    @Test fun `a download takes what is there and checks it`() {
        val source = NearSource(store, peer(server()), null)
        val good = PlannedFile("data/big.pak", 3_000_000, hash("SHA-1", big), "r")
        assertContentEquals(big.copyOfRange(100, big.size), source.open(good, 100).use { it.input.readBytes() })
        // Wanted again: it was damaged.
        source.open(good, 0)
        source.open(PlannedFile("other", 5, "ab", "r"), 0)
        source.open(PlannedFile("data/big.pak2", 3_000_000, null, "r"), 0)
        assertEquals(listOf("data/big.pak", "other", "data/big.pak2"), store.asked)
    }

    @Test fun `pieces are checked before they are handed out`() {
        val parts = listOf(0 until 1_000_000, 1_000_000 until 2_500_000, 2_500_000 until 3_000_000).map { big.copyOfRange(it.first, it.last + 1) }
        val told = parts.map { it.size.toLong() to hash("MD5", it) }
        val file = PlannedFile("data/big.pak", 3_000_000, null, "r", "v")
        val peer = peer(server())
        NearSource(store, peer) { told }.open(file, 1_200_000).use {
            assertEquals(1_000_000, it.start)
            assertContentEquals(big.copyOfRange(1_000_000, big.size), it.input.readBytes())
        }
        val wrong = NearSource(store, peer) { told.dropLast(1) + (500_000L to "00") }
        assertFailsWith<IOException> { wrong.open(file, 0).use { it.input.readBytes() } }
        wrong.open(file, 0)
        assertTrue(store.asked.isNotEmpty())
    }

    @Test fun `gone in the middle is a bad moment`() {
        val server = server()
        val source = NearSource(store, peer(server), null)
        server.close()
        assertEquals(SourceException.Reason.UNREACHABLE, assertFailsWith<SourceException> { source.open(PlannedFile("data/big.pak", 3_000_000, hash("SHA-1", big), "r"), 0) }.reason)
    }

    private companion object { const val AFTER_HANDSHAKE = 4 + 1 + 32 + 2 + 91 + 16 }
}
