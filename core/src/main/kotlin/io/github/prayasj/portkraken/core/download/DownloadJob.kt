package io.github.prayasj.portkraken.core.download

import java.security.MessageDigest

/**
 * Runs one [DownloadPlan]: each file into `<path>.part` (carrying on from the bytes it has), checked
 * against its SHA-1 or SHA-256 when given, then renamed to its real name. [save] is called with the state
 * often enough to resume after PortKraken closes; [shouldStop] is asked between blocks.
 */
class DownloadJob(
    private val plan: DownloadPlan,
    private val writer: GameFileWriter,
    private val source: ByteSource,
    state: DownloadState,
    private val save: (DownloadState) -> Unit,
    private val progress: (Long) -> Unit,
    private val shouldStop: () -> Boolean,
    /** How many files are written at the same time (a chunked source also fetches chunks in parallel). */
    private val parallelFiles: Int = 1,
    /** Told what arrives over the network, packed as it comes; on any thread. */
    private val received: (Long) -> Unit = {},
) {
    sealed interface Outcome {
        data object Done : Outcome
        data object Stopped : Outcome
        data class Failed(val reason: SourceException.Reason) : Outcome
        /** A file came out with another hash: it was deleted. */
        data class BadHash(val path: String) : Outcome
    }

    private val lock = Any()
    /** Set by the first file that fails: the others stop where they are. */
    private val firstEnd = java.util.concurrent.atomic.AtomicReference<Outcome?>(null)

    private val done = HashSet(state.done)
    private val partial = HashMap(state.partial)
    private var finished = plan.files.filter { it.path in done }.sumOf { it.size ?: 0 }
    private var savedAt = System.nanoTime()

    /** Bytes done so far: finished files and the partial ones. */
    fun doneBytes(): Long = synchronized(lock) { finished + partial.values.sum() }

    /**
     * Notes how far [file] is, null for not at all. Written to disk when [now] says so, else only now and
     * then: a game can have ten thousands of files, and all of them are in it.
     */
    private fun note(file: PlannedFile, position: Long?, now: Boolean) = synchronized(lock) {
        if (position != null) partial[file.path] = position else partial.remove(file.path)
        saveIf(now)
    }

    private fun finish(file: PlannedFile) = synchronized(lock) {
        partial.remove(file.path)
        if (done.add(file.path)) finished += file.size ?: 0
        saveIf(false)
    }

    private fun saveIf(now: Boolean) {
        val at = System.nanoTime()
        if (!now && at - savedAt < SAVE_NS) return
        savedAt = at
        save(DownloadState(done = done.toSet(), partial = partial.toMap()))
    }

    private fun stopping() = shouldStop() || firstEnd.get() != null

    fun run(): Outcome = try { runAll() } finally { synchronized(lock) { saveIf(true) } }

    private fun runAll(): Outcome {
        val todo = plan.files.filter { !(it.path in done && writer.exists(it.path)) }
        for (file in todo) if (done.remove(file.path)) finished -= file.size ?: 0
        val workers = minOf(parallelFiles, todo.size)
        if (workers <= 1) {
            for (file in todo) runFile(file)?.let { return it }
            return Outcome.Done
        }
        val next = java.util.concurrent.atomic.AtomicInteger(0)
        val threads = (1..workers).map {
            Thread {
                while (firstEnd.get() == null) {
                    val i = next.getAndIncrement()
                    if (i >= todo.size) break
                    val outcome = try {
                        runFile(todo[i])
                    } catch (e: Exception) {
                        Outcome.Failed(SourceException.Reason.SERVER)
                    }
                    if (outcome != null) firstEnd.compareAndSet(null, outcome)
                }
            }.apply { isDaemon = true; start() }
        }
        threads.forEach { it.join() }
        return firstEnd.get() ?: Outcome.Done
    }

    private fun runFile(file: PlannedFile): Outcome? {
        val part = file.path + PART
        val have = if (writer.exists(part)) writer.size(part) ?: 0 else 0
        val offset = minOf(have, synchronized(lock) { partial[file.path] } ?: have)
        val opened = try {
            source.open(file, offset)
        } catch (e: SourceException) {
            return Outcome.Failed(e.reason)
        }
        // Checked while it is written: reading it all again afterwards takes as long as writing it. Steam gives
        // empty files an all-zero hash: nothing to check there.
        val expectedHash = file.sha256 ?: file.sha1?.takeIf { h -> h.any { it != '0' } }
        val digest = expectedHash?.let { MessageDigest.getInstance(if (file.sha256 != null) "SHA-256" else "SHA-1") }
        opened.received?.tell = received
        opened.use { o ->
            if (digest != null && o.start > 0 && !readAll(part, o.start) { bytes, n -> digest.update(bytes, 0, n) }) {
                note(file, o.start, true)
                return Outcome.Stopped
            }
            writer.open(part).use { out ->
                out.truncate(o.start)
                var position = o.start
                val buffer = ByteArray(1 shl 16)
                while (true) {
                    if (stopping()) {
                        note(file, position, true)
                        return Outcome.Stopped
                    }
                    val n = try {
                        o.input.read(buffer)
                    } catch (e: SourceException) {
                        note(file, position, true)
                        return Outcome.Failed(e.reason)
                    } catch (e: java.io.IOException) {
                        note(file, position, true)
                        return Outcome.Failed(SourceException.Reason.UNREACHABLE)
                    }
                    if (n < 0) break
                    if (o.received == null) received(n.toLong())
                    out.write(position, buffer, 0, n)
                    digest?.update(buffer, 0, n)
                    position += n
                    note(file, position, false)
                    progress(doneBytes())
                }
                val expected = file.size ?: o.total
                if (expected != null && position != expected) {
                    return Outcome.Failed(SourceException.Reason.UNREACHABLE)
                }
            }
        }
        if (digest != null && !digest.digest().joinToString("") { "%02x".format(it) }.equals(expectedHash, ignoreCase = true)) {
            writer.delete(part)
            note(file, null, true)
            return Outcome.BadHash(file.path)
        }
        writer.rename(part, file.path)
        finish(file)
        return null
    }

    /** False when it was stopped on the way. */
    private fun readAll(path: String, size: Long, block: (ByteArray, Int) -> Unit): Boolean {
        val reader = writer as? ReadableWriter ?: error("this writer can't read files back to check them")
        reader.read(path).use { input ->
            val buffer = ByteArray(1 shl 16)
            var left = size
            while (left > 0) {
                if (stopping()) return false
                // Never past [size]: the file may hold the start of a chunk that will be fetched anew.
                val n = input.read(buffer, 0, minOf(left, buffer.size.toLong()).toInt())
                if (n < 0) break
                block(buffer, n)
                left -= n
            }
        }
        return true
    }

    companion object {
        const val PART = ".part"
        private const val SAVE_NS = 2_000_000_000L
    }
}

/** A writer that can also read its files back (to check their hash). */
interface ReadableWriter {
    fun read(path: String): java.io.InputStream
}
