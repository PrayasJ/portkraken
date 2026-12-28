package io.github.prayasj.portkraken.core.near

import io.github.prayasj.portkraken.core.download.ByteSource
import io.github.prayasj.portkraken.core.download.Opened
import io.github.prayasj.portkraken.core.download.PlannedFile
import io.github.prayasj.portkraken.core.download.SourceException
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/** A game that one device gives to another: its [key], and the [files] of its download in [dir], by path with their sizes. */
class NearOffer(val key: String, val title: String, val dir: File, val files: Map<String, Long>)

private fun message(write: DataOutputStream.() -> Unit): ByteArray = ByteArrayOutputStream().also { DataOutputStream(it).write() }.toByteArray()
private fun ByteArray.read() = DataInputStream(ByteArrayInputStream(this))

private const val YES = 1
private const val NO = 0
private const val OTHER_GAME = 2

/**
 * Gives one game to devices in the same network that the player said yes to, and nothing but that game's own files.
 * [asked] gets the other's name and the number on both screens, and waits for the player.
 */
class NearServer(private val offer: NearOffer, private val ownName: String, private val asked: (name: String, code: String) -> Boolean) : Closeable {
    private val server = ServerSocket(0)
    private val sessions = ConcurrentHashMap<String, NearSession>()
    private val open = ConcurrentHashMap.newKeySet<Socket>()
    private val asking = AtomicBoolean()
    private val count = AtomicInteger()
    private val _sent = AtomicLong()

    val port: Int get() = server.localPort

    /** How many bytes went out. */
    val sent: Long get() = _sent.get()

    init {
        thread(isDaemon = true, name = "near") {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: IOException) { break }
                if (count.get() >= MOST) { socket.close(); continue }
                count.incrementAndGet()
                open += socket
                thread(isDaemon = true, name = "near") {
                    try {
                        serve(socket)
                    } catch (_: IOException) {
                        // It went away, or isn't one of us.
                    } finally {
                        socket.close()
                        open -= socket
                        count.decrementAndGet()
                    }
                }
            }
        }
    }

    private fun serve(socket: Socket) {
        val channel = NearChannel.answer(socket) { sessions[it.name()] }
        if (channel.code != null) meet(channel, channel.code)
        channel.patience(IDLE_MS)
        while (true) give(channel, channel.receive().read())
    }

    private fun meet(channel: NearChannel, code: String) {
        val hello = channel.receive().read()
        val name = hello.readUTF().filter { !it.isISOControl() }.take(60)
        if (hello.readUTF() != offer.key) {
            channel.send(message { writeByte(OTHER_GAME); writeUTF(offer.title) })
            channel.flush()
            throw IOException("another game")
        }
        // Who asks while the player still thinks about another is turned away, not queued.
        val yes = asking.compareAndSet(false, true) && try { asked(name, code) } finally { asking.set(false) }
        if (!yes) {
            channel.send(message { writeByte(NO) })
            channel.flush()
            throw IOException("turned away")
        }
        val id = NearChannel.random(16)
        sessions[id.name()] = channel.session(id)
        channel.send(message { writeByte(YES); writeUTF(ownName); write(id) })
        channel.flush()
    }

    private fun give(channel: NearChannel, ask: DataInputStream) {
        val path = ask.readUTF()
        val size = ask.readLong()
        val from = ask.readLong()
        val real = offer.files[path] ?: -1
        // Who doesn't know the size asks for it with -1.
        val file = path.takeIf { real >= 0 && (size == real && from in 0..size || size == -1L && from == 0L) }?.let { File(offer.dir, it) }
            ?.takeIf { it.isFile && it.length() == real && it.canonicalFile.toPath().startsWith(offer.dir.canonicalFile.toPath()) }
        channel.send(byteArrayOf((if (file == null) NO else YES).toByte()))
        if (file == null) return channel.flush()
        if (size == -1L) channel.send(message { writeLong(real) })
        file.inputStream().use { input ->
            input.channel.position(from)
            val buffer = ByteArray(NearChannel.MOST)
            var left = real - from
            while (left > 0) {
                val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (n <= 0) throw IOException("it changed")
                channel.send(buffer, n)
                left -= n
                _sent.addAndGet(n.toLong())
            }
        }
        channel.flush()
    }

    override fun close() {
        server.close()
        open.forEach(Socket::close)
        sessions.clear()
    }

    private companion object {
        const val MOST = 24
        const val IDLE_MS = 5 * 60_000
        fun ByteArray.name() = joinToString("") { "%02x".format(it) }
    }
}

/** The device that gives a game, once it said yes. */
class NearPeer private constructor(val name: String, private val host: String, private val port: Int, private val session: NearSession) : Closeable {
    private val idle = ConcurrentLinkedDeque<NearChannel>()
    @Volatile private var closed = false

    /** The bytes of a file from [from] on; null when it doesn't have that very file. */
    fun open(path: String, size: Long, from: Long): InputStream? {
        val ask = message { writeUTF(path); writeLong(size); writeLong(from) }
        // One that was left may have been closed at the other end since.
        while (true) {
            val channel = idle.pollFirst() ?: break
            try { return asked(channel, ask, size - from) } catch (_: IOException) { channel.close() }
        }
        val channel = NearChannel.again(connect(host, port), session)
        return try { asked(channel, ask, size - from) } catch (e: IOException) { channel.close(); throw e }
    }

    /** The whole of a file whose size isn't known here; null when it doesn't have it. */
    fun open(path: String): InputStream? = open(path, -1, 0)

    private fun asked(channel: NearChannel, ask: ByteArray, bytes: Long): InputStream? {
        channel.patience(ANSWER_MS)
        channel.send(ask)
        channel.flush()
        val yes = channel.receive().firstOrNull()?.toInt() == YES
        if (!yes) { rest(channel); return null }
        return Coming(channel, if (bytes < 0) channel.receive().read().readLong().also { if (it < 0) throw IOException("bad size") } else bytes)
    }

    private fun rest(channel: NearChannel) { if (closed) channel.close() else idle.addFirst(channel) }

    private inner class Coming(private val channel: NearChannel, private var left: Long) : InputStream() {
        private var buffer = ByteArray(0)
        private var at = 0
        private var over = false

        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (at == buffer.size) {
                if (left == 0L) return -1
                buffer = channel.receive()
                at = 0
                if (buffer.isEmpty() || buffer.size > left) throw IOException("bad frame")
                left -= buffer.size
            }
            val n = minOf(len, buffer.size - at)
            buffer.copyInto(b, off, at, at + n)
            at += n
            return n
        }

        override fun close() {
            if (over) return
            over = true
            // Only one that said everything can be asked again.
            if (left == 0L) rest(channel) else channel.close()
        }
    }

    override fun close() {
        closed = true
        while (true) (idle.pollFirst() ?: return).close()
    }

    sealed interface Answer {
        class Yes(val peer: NearPeer) : Answer
        data object No : Answer
        data class OtherGame(val title: String) : Answer
    }

    companion object {
        private const val ANSWER_MS = 20_000
        private const val THINKING_MS = 3 * 60_000

        private fun connect(host: String, port: Int) = Socket().apply { connect(InetSocketAddress(host, port), 8_000) }

        /** Asks the device at [host] for the game [key]. [show] gets the number to show while its player decides, and what closes it. */
        fun ask(host: String, port: Int, ownName: String, key: String, show: (code: String, stop: Closeable) -> Unit): Answer {
            NearChannel.meet(connect(host, port)).use { channel ->
                channel.send(message { writeUTF(ownName.take(60)); writeUTF(key) })
                channel.flush()
                show(channel.code.orEmpty(), channel)
                channel.patience(THINKING_MS)
                val answer = channel.receive().read()
                return when (answer.readUnsignedByte()) {
                    YES -> {
                        val name = answer.readUTF()
                        val id = ByteArray(16).also(answer::readFully)
                        Answer.Yes(NearPeer(name, host, port, channel.session(id)))
                    }
                    OTHER_GAME -> Answer.OtherGame(answer.readUTF())
                    else -> Answer.No
                }
            }
        }
    }
}

/** How a store tells that a file is whole when its plan has no SHA-1: the sizes and MD5s of its pieces. */
fun interface Pieces { fun of(file: PlannedFile): List<Pair<Long, String>> }

/**
 * A download whose files come from another device where it has them, and from the [store] where it doesn't.
 * Nothing is taken on trust: a file is only asked for there when the store says how to check it.
 */
class NearSource(private val store: ByteSource, private val peer: NearPeer, private val pieces: Pieces?) : ByteSource {
    /** Came whole from there once. When it is wanted again it was damaged: then from the store. */
    private val given = ConcurrentHashMap.newKeySet<String>()

    override fun open(file: PlannedFile, offset: Long): Opened {
        val size = file.size ?: return store.open(file, offset)
        val hashed = file.sha1 != null && file.sha1.any { it != '0' }
        if (size == 0L || file.path in given || !hashed && pieces == null) return store.open(file, offset)
        val parts = if (hashed) null else pieces?.of(file)?.takeIf { all -> all.sumOf { it.first } == size } ?: return store.open(file, offset)
        // A piece is only whole from its start.
        var start = offset.coerceIn(0, size)
        var first = 0
        if (parts != null) {
            var at = 0L
            while (first < parts.size && at + parts[first].first <= start) at += parts[first++].first
            start = at
        }
        val input = try {
            peer.open(file.path, size, start)
        } catch (e: IOException) {
            throw SourceException(SourceException.Reason.UNREACHABLE)
        } ?: return store.open(file, offset)
        return Opened(start, Whole(if (parts == null) input else Checked(input, parts.drop(first)), size - start) { given += file.path }, size)
    }

    private class Whole(private val input: InputStream, private var left: Long, private val done: () -> Unit) : InputStream() {
        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = try { input.read(b, off, len) } catch (e: Damaged) { done(); throw e }
            if (n > 0) { left -= n; if (left <= 0) done() }
            return n
        }
        override fun close() = input.close()
    }

    private class Damaged : IOException("damaged")

    /** Hands out a piece only once it is known to be right. */
    private class Checked(private val input: InputStream, private val parts: List<Pair<Long, String>>) : InputStream() {
        private var next = 0
        private var buffer = ByteArray(0)
        private var at = 0

        override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xff }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            while (at == buffer.size) {
                val (size, md5) = parts.getOrNull(next++) ?: return -1
                if (size > BIGGEST) throw Damaged()
                buffer = ByteArray(size.toInt())
                at = 0
                var n = 0
                while (n < buffer.size) n += input.read(buffer, n, buffer.size - n).also { if (it < 0) throw IOException("too short") }
                if (!MessageDigest.getInstance("MD5").digest(buffer).joinToString("") { "%02x".format(it) }.equals(md5, true)) throw Damaged()
            }
            val n = minOf(len, buffer.size - at)
            buffer.copyInto(b, off, at, at + n)
            at += n
            return n
        }

        override fun close() = input.close()

        private companion object { const val BIGGEST = 64L shl 20 }
    }
}
