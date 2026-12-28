package io.github.prayasj.portkraken.core.download

import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** How many chunks and files are fetched at the same time (Steam, GOG). */
object DownloadTuning {
    /** Chunks fetched at once, for all the files of all the jobs together. */
    const val CHUNKS = 12
    /** Files of one job written at once. */
    const val FILES = 8

    /** Unpacked bytes that may wait in memory to be written: a part of what Android gives the app. */
    fun memory(): Long = (Runtime.getRuntime().maxMemory() / 6).coerceIn(24L shl 20, 128L shl 20)
}

/** The memory pieces may take while they wait to be written. One for all stores: Android's limit is for the whole app. */
class ChunkRoom(private val most: Long) {
    private val lock = Object()
    private var held = 0L

    /** Room for [bytes] more. A file that has nothing yet [waits] for it; what the others hold is on its way out. */
    fun hold(bytes: Long, waits: Boolean): Boolean = synchronized(lock) {
        while (held > 0 && held + bytes > most) if (waits) lock.wait() else return false
        held += bytes
        true
    }

    fun letGo(bytes: Long) = synchronized(lock) { held -= bytes; lock.notifyAll() }

    companion object {
        val shared = ChunkRoom(DownloadTuning.memory())
    }
}

/** Where a chunk goes in its file, and how long it is once unpacked. */
data class ChunkSpan(val offset: Long, val length: Long)

/** A source whose files come in chunks that can be fetched one by one, in any order (Steam, GOG). */
interface ChunkedFiles {
    /** The file's chunks, by offset. Throws [SourceException]. */
    fun spans(file: PlannedFile): List<ChunkSpan>

    /** The bytes of chunk [index] of [file], unpacked and checked; [received] is told what came over the network for it. Throws [SourceException] or [IOException]. */
    fun fetch(file: PlannedFile, index: Int, received: (Long) -> Unit): ByteArray
}

object ChunkResume {
    /** The first chunk not fully in the first [have] bytes, and where it starts (chunks are whole or redone). */
    fun resumeAt(spans: List<ChunkSpan>, have: Long): Pair<Int, Long> {
        for ((i, c) in spans.withIndex()) if (c.offset + c.length > have) return i to c.offset
        return spans.size to (spans.lastOrNull()?.let { it.offset + it.length } ?: 0)
    }
}

/**
 * A [ByteSource] over [files] that fetches the chunks ahead, [parallel] at a time on threads shared
 * by every file it opens, and hands them out in order. The written bytes stay a prefix of the file,
 * so resuming works as with any source.
 */
class ParallelChunkSource(
    private val files: ChunkedFiles,
    private val parallel: Int = DownloadTuning.CHUNKS,
    /** Tells whether a file already written is whole, for a store without SHA-1s ([FileCheck]). */
    val check: ((PlannedFile, InputStream) -> Boolean)? = null,
    private val room: ChunkRoom = ChunkRoom.shared,
    /** Before the second try of a piece; twice as long before each further one. */
    private val retryMs: Long = 1_000,
) : ByteSource, Closeable {
    private val pool: ExecutorService = Executors.newFixedThreadPool(parallel) { r -> Thread(r, "chunks").apply { isDaemon = true } }

    override fun open(file: PlannedFile, offset: Long): Opened {
        val spans = files.spans(file).sortedBy { it.offset }
        val (first, start) = ChunkResume.resumeAt(spans, offset)
        val received = Opened.Received()
        return Opened(start, Ahead(file, first, spans, received), file.size ?: spans.sumOf { it.length }, received)
    }

    override fun close() {
        pool.shutdownNow()
    }

    /** A chunk, tried again for a while when the network drops for a moment. */
    private fun fetchWithRetries(file: PlannedFile, index: Int, received: Opened.Received): ByteArray {
        var attempt = 0
        while (true) {
            try {
                return files.fetch(file, index) { received.tell(it) }
            } catch (e: InterruptedException) {
                throw e
            } catch (e: Exception) {
                // Whatever it was, a piece that failed is worth another try; but not one that isn't there or isn't ours.
                if (e is SourceException && e.reason != SourceException.Reason.UNREACHABLE) throw e
                if (++attempt >= RETRIES || Thread.currentThread().isInterrupted) throw e
                Thread.sleep(retryMs shl (attempt - 1))
            }
        }
    }

    private companion object {
        const val RETRIES = 5
        val EMPTY = ByteArray(0)
    }

    private inner class Ahead(private val file: PlannedFile, first: Int, private val spans: List<ChunkSpan>, private val received: Opened.Received) : InputStream() {
        private val window = ArrayDeque<Pair<Long, Future<ByteArray>>>()
        private var nextIndex = first
        private var buffer = EMPTY
        private var pos = 0

        private fun topUp() {
            while (window.size < parallel && nextIndex < spans.size) {
                val size = spans[nextIndex].length
                if (!room.hold(size, waits = window.isEmpty())) break
                val i = nextIndex++
                window.addLast(size to pool.submit(Callable { fetchWithRetries(file, i, received) }))
            }
        }

        private fun fill(): Boolean {
            while (pos >= buffer.size) {
                buffer = EMPTY
                pos = 0
                try { topUp() } catch (e: InterruptedException) { throw IOException("interrupted") }
                val (size, next) = window.removeFirstOrNull() ?: return false
                buffer = try {
                    next.get()
                } catch (e: ExecutionException) {
                    when (val cause = e.cause) {
                        is SourceException -> throw cause
                        is IOException -> throw cause
                        else -> throw IOException(cause?.javaClass?.simpleName ?: "chunk")
                    }
                } catch (e: InterruptedException) {
                    throw IOException("interrupted")
                } finally {
                    room.letGo(size)
                }
                if (nextIndex < spans.size && window.isNotEmpty()) topUp()
            }
            return true
        }

        override fun read(): Int = if (!fill()) -1 else buffer[pos++].toInt() and 0xff

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (!fill()) return -1
            val n = minOf(len, buffer.size - pos)
            System.arraycopy(buffer, pos, b, off, n)
            pos += n
            return n
        }

        override fun close() {
            window.forEach { (size, chunk) -> chunk.cancel(true); room.letGo(size) }
            window.clear()
        }
    }
}
