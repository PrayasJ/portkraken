package io.github.prayasj.portkraken.core.library

import org.tukaani.xz.LZMA2InputStream
import org.tukaani.xz.LZMAInputStream
import java.io.Closeable
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * Reads a 7z archive, also one behind a program that unpacks itself. It knows what installers are packed with:
 * LZMA, LZMA2, and BCJ2 for programs. Whoever uses it has checked the file, so its checksums aren't looked at.
 */
internal class SevenZ(file: File) : Closeable {
    private class Coder(val id: Long, val ins: Int, val outs: Int, val props: ByteArray)
    private class Folder(val coders: List<Coder>, val pairs: Map<Int, Int>, val packed: List<Int>) {
        var sizes = LongArray(0)
        var files = 1
        val ins get() = coders.sumOf { it.ins }
        val outs get() = coders.sumOf { it.outs }
        /** The stream nothing else reads: what the folder holds. */
        val last get() = (0 until outs).first { it !in pairs.values }
    }
    private class Streams(val at: Long, val packed: LongArray, val folders: List<Folder>, val sizes: List<LongArray>)
    private class Entry(val path: String, val size: Long)

    private val source = RandomAccessFile(file, "r")
    private val channel: FileChannel = source.channel
    private val base: Long
    private val streams: Streams?
    private val names: List<String>
    private val empty: BooleanArray

    init {
        try {
            base = find()
            val start = bytes(base, 32)
            var header = bytes(base + 32 + start.getLong(12), small(start.getLong(20)))
            var type = header.get().toInt()
            var rounds = 0
            while (type == ENCODED) {
                if (++rounds > 4) damaged()
                val inner = streams(header)
                val folder = inner.folders.singleOrNull() ?: damaged()
                header = le(unpack(inner, 0).use { it.readBytes(small(folder.sizes[folder.last])) })
                type = header.get().toInt()
            }
            if (type != HEADER) damaged()
            var found: Streams? = null
            var paths = emptyList<String>()
            var none = BooleanArray(0)
            while (true) {
                when (header.get().toInt()) {
                    END -> break
                    STREAMS -> found = streams(header)
                    FILES -> {
                        val count = small(number(header))
                        while (true) {
                            val what = header.get().toInt()
                            if (what == END) break
                            val size = small(number(header))
                            val part = le(ByteArray(size).also(header::get))
                            when (what) {
                                NAMES -> {
                                    if (part.get().toInt() != 0) damaged()
                                    paths = List(count) {
                                        buildString { while (true) { val c = part.char; if (c == '\u0000') break; append(c) } }
                                    }
                                }
                                EMPTY -> none = bits(part, count)
                            }
                        }
                        if (none.isEmpty()) none = BooleanArray(count)
                    }
                    else -> damaged()
                }
            }
            streams = found
            names = paths
            empty = none
        } catch (e: RuntimeException) {
            source.close()
            throw IOException("damaged archive", e)
        } catch (e: IOException) {
            source.close()
            throw e
        }
    }

    /** Hands every file that is [wanted] to [take]. */
    @Throws(IOException::class)
    fun files(wanted: (String) -> Boolean, take: (path: String, data: InputStream) -> Unit) {
        val streams = streams ?: return
        val full = names.indices.filterNot { empty[it] }.map(names::get).iterator()
        streams.folders.forEachIndexed { n, _ ->
            val here = streams.sizes[n].map { Entry(if (full.hasNext()) full.next().replace('\\', '/') else damaged(), it) }
            val until = here.indexOfLast { wanted(it.path) }
            if (until < 0) return@forEachIndexed
            unpack(streams, n).use { data ->
                for (entry in here.take(until + 1)) {
                    val part = Part(data, entry.size)
                    if (wanted(entry.path)) {
                        if (entry.path.startsWith("/") || entry.path.split('/').any { it == ".." }) throw IOException("unexpected path ${entry.path}")
                        take(entry.path, part)
                    }
                    part.finish()
                }
            }
        }
    }

    override fun close() = source.close()

    /** Where the archive starts: at once, or behind the program that unpacks it. */
    private fun find(): Long {
        val head = ByteArray(minOf(channel.size(), LOOK_IN).toInt())
        source.seek(0)
        source.readFully(head)
        for (i in 0..head.size - 32) {
            if (head[i] != SIGN[0] || !SIGN.indices.all { head[i + it] == SIGN[it] } || head[i + 6] != 0.toByte()) continue
            // The same six bytes are in the program too, so the place has to make sense.
            val start = le(head.copyOfRange(i, i + 32))
            val end = 32 + start.getLong(12) + start.getLong(20)
            if (start.getLong(12) > 0 && start.getLong(20) > 0 && end > 0 && i + end <= channel.size()) return i.toLong()
        }
        throw IOException("no archive in it")
    }

    private fun bytes(at: Long, size: Int): ByteBuffer {
        val out = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        while (out.hasRemaining()) if (channel.read(out, at + out.position()) < 0) throw EOFException("the archive ends early")
        out.flip()
        return out
    }

    private fun streams(b: ByteBuffer): Streams {
        var at = 0L
        var packed = LongArray(0)
        var folders = emptyList<Folder>()
        var sizes: List<LongArray>? = null
        while (true) {
            when (b.get().toInt()) {
                END -> break
                PACKED -> {
                    at = number(b)
                    val count = small(number(b))
                    while (true) when (b.get().toInt()) {
                        END -> break
                        SIZE -> packed = LongArray(count) { number(b) }
                        SUMS -> sums(b, count)
                        else -> damaged()
                    }
                }
                UNPACKED -> {
                    if (b.get().toInt() != FOLDERS) damaged()
                    val count = small(number(b))
                    if (b.get().toInt() != 0) damaged()
                    folders = List(count) { folder(b) }
                    if (b.get().toInt() != SIZES) damaged()
                    folders.forEach { f -> f.sizes = LongArray(f.outs) { number(b) } }
                    while (true) when (b.get().toInt()) {
                        END -> break
                        SUMS -> summed = sums(b, count)
                        else -> damaged()
                    }
                }
                PARTS -> {
                    var type = b.get().toInt()
                    if (type == COUNTS) {
                        folders.forEach { it.files = small(number(b)) }
                        type = b.get().toInt()
                    }
                    // The last file's size is what is left.
                    sizes = folders.map { f ->
                        val all = f.sizes[f.last]
                        if (f.files == 0) return@map LongArray(0)
                        val out = LongArray(f.files)
                        var left = all
                        for (i in 0 until f.files - 1) if (type == SIZE) { out[i] = number(b); left -= out[i] } else damaged()
                        if (left < 0) damaged()
                        out[f.files - 1] = left
                        out
                    }
                    if (type == SIZE) type = b.get().toInt()
                    while (type != END) {
                        if (type != SUMS) damaged()
                        sums(b, folders.withIndex().sumOf { (n, f) -> if (f.files == 1 && summed.getOrElse(n) { false }) 0 else f.files })
                        type = b.get().toInt()
                    }
                }
                else -> damaged()
            }
        }
        return Streams(at, packed, folders, sizes ?: folders.map { longArrayOf(it.sizes[it.last]) })
    }

    private var summed = BooleanArray(0)

    private fun folder(b: ByteBuffer): Folder {
        val coders = List(small(number(b)).also { if (it !in 1..8) damaged() }) {
            val flags = b.get().toInt()
            if (flags and 0xc0 != 0) damaged()
            var id = 0L
            repeat(flags and 15) { id = id shl 8 or (b.get().toLong() and 0xff) }
            val many = flags and 16 != 0
            val ins = if (many) small(number(b)) else 1
            val outs = if (many) small(number(b)) else 1
            if (ins !in 1..8 || outs != 1) damaged()
            Coder(id, ins, outs, if (flags and 32 != 0) ByteArray(small(number(b))).also(b::get) else ByteArray(0))
        }
        val pairs = (1 until coders.sumOf { it.outs }).associate { small(number(b)) to small(number(b)) }
        val left = coders.sumOf { it.ins } - pairs.size
        val packed = if (left == 1) listOf((0 until coders.sumOf { it.ins }).first { it !in pairs }) else List(left) { small(number(b)) }
        return Folder(coders, pairs, packed)
    }

    /** The content of folder [n], all its files one after the other. */
    private fun unpack(all: Streams, n: Int): InputStream {
        val folder = all.folders[n]
        val first = all.folders.take(n).sumOf { it.packed.size }
        fun packed(slot: Int): InputStream {
            val index = first + slot
            return Slice(channel, base + 32 + all.at + all.packed.take(index).sum(), all.packed[index]).buffered(1 shl 16)
        }
        fun out(index: Int, depth: Int): InputStream {
            if (depth > 8) damaged()
            val coder = folder.coders[index]
            val before = folder.coders.take(index).sumOf { it.ins }
            val ins = List(coder.ins) { i ->
                val from = folder.pairs[before + i]
                if (from != null) out(from, depth + 1) else packed(folder.packed.indexOf(before + i).also { if (it < 0) damaged() })
            }
            val size = folder.sizes[index]
            return when (coder.id) {
                0L -> ins[0]
                LZMA -> LZMAInputStream(ins[0], size, coder.props[0], le(coder.props).getInt(1))
                LZMA2 -> LZMA2InputStream(ins[0], coder.props[0].toInt().let { p -> if (p > 37) throw IOException("too big to unpack") else (2 or (p and 1)) shl (p / 2 + 11) })
                BCJ2 -> if (ins.size == 4) Bcj2(ins[0], ins[1], ins[2], ins[3], size).buffered(1 shl 16) else damaged()
                else -> throw IOException("packed in an unknown way")
            }
        }
        return out(folder.last, 0)
    }

    private fun number(b: ByteBuffer): Long {
        val first = b.get().toInt() and 0xff
        var mask = 0x80
        var value = 0L
        for (i in 0 until 8) {
            if (first and mask == 0) return value or ((first and (mask - 1)).toLong() shl (8 * i))
            value = value or ((b.get().toLong() and 0xff) shl (8 * i))
            mask = mask shr 1
        }
        return value
    }

    private fun small(n: Long): Int = if (n in 0..MOST) n.toInt() else damaged()

    private fun bits(b: ByteBuffer, count: Int): BooleanArray {
        var now = 0
        return BooleanArray(count) { i ->
            if (i % 8 == 0) now = b.get().toInt()
            now and (0x80 shr (i % 8)) != 0
        }
    }

    private fun sums(b: ByteBuffer, count: Int): BooleanArray {
        val there = if (b.get().toInt() != 0) BooleanArray(count) { true } else bits(b, count)
        repeat(there.count { it }) { b.int }
        return there
    }

    private fun InputStream.readBytes(size: Int): ByteArray {
        val out = ByteArray(size)
        var n = 0
        while (n < size) { val got = read(out, n, size - n); if (got < 0) throw EOFException("the archive ends early"); n += got }
        return out
    }

    private fun le(b: ByteArray) = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
    private fun damaged(): Nothing = throw IOException("damaged archive")

    /** A piece of the file, read at its own place. */
    private class Slice(private val channel: FileChannel, private var at: Long, private var left: Long) : InputStream() {
        override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (left <= 0) return -1
            val n = channel.read(ByteBuffer.wrap(b, off, minOf(left, len.toLong()).toInt()), at)
            if (n > 0) { at += n; left -= n }
            return n
        }
    }

    private class Part(private val input: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int { val one = ByteArray(1); return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (left == 0L) return -1
            val n = input.read(b, off, minOf(left, len.toLong()).toInt())
            if (n < 0) throw EOFException("the archive ends early")
            left -= n
            return n
        }
        fun finish() { val rest = ByteArray(1 shl 16); while (left > 0) read(rest, 0, rest.size) }
    }

    /**
     * Undoes BCJ2: the targets of a program's calls and jumps were kept in streams of their own, as places in the file,
     * and [coded] tells which of them were.
     */
    private class Bcj2(private val main: InputStream, private val calls: InputStream, private val jumps: InputStream, private val coded: InputStream, private val size: Long) : InputStream() {
        private val odds = IntArray(258) { 1024 }
        private var range = 0xffffffffL
        private var code = 0L
        private var done = 0L
        private var before = 0
        private var target = 0
        private var pending = 0

        init { repeat(5) { code = (code shl 8 or coded.read().toLong().also { if (it < 0) throw EOFException("the archive ends early") }) and 0xffffffffL } }

        override fun read(): Int {
            if (done >= size) return -1
            if (pending > 0) {
                val b = target and 0xff
                target = target ushr 8
                pending--
                done++
                return b
            }
            val b = main.read()
            if (b < 0) throw EOFException("the archive ends early")
            done++
            val jump = b and 0xfe == 0xe8 || before == 0x0f && b and 0xf0 == 0x80
            if (jump && done < size && bit(if (b == 0xe8) before else if (b == 0xe9) 256 else 257)) {
                val from = if (b == 0xe8) calls else jumps
                var place = 0
                repeat(4) { place = place shl 8 or from.read().also { if (it < 0) throw EOFException("the archive ends early") } }
                target = place - (done + 4).toInt()
                pending = 4
                before = target ushr 24
            } else {
                before = b
            }
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            var n = 0
            while (n < len) { val one = read(); if (one < 0) break; b[off + n++] = one.toByte() }
            return if (n == 0) -1 else n
        }

        private fun bit(n: Int): Boolean {
            val bound = (range ushr 11) * odds[n]
            val set = code >= bound
            if (set) {
                range -= bound
                code -= bound
                odds[n] -= odds[n] shr 5
            } else {
                range = bound
                odds[n] += (2048 - odds[n]) shr 5
            }
            if (range < 1 shl 24) {
                range = range shl 8 and 0xffffffffL
                // Nothing may be left after the last one.
                code = (code shl 8 or maxOf(coded.read(), 0).toLong()) and 0xffffffffL
            }
            return set
        }
    }

    private companion object {
        val SIGN = byteArrayOf(0x37, 0x7a, 0xbc.toByte(), 0xaf.toByte(), 0x27, 0x1c)
        const val LOOK_IN = 8L shl 20
        const val MOST = 64L shl 20
        const val END = 0
        const val HEADER = 1
        const val STREAMS = 4
        const val FILES = 5
        const val PACKED = 6
        const val UNPACKED = 7
        const val PARTS = 8
        const val SIZE = 9
        const val SUMS = 10
        const val FOLDERS = 11
        const val SIZES = 12
        const val COUNTS = 13
        const val EMPTY = 14
        const val NAMES = 17
        const val ENCODED = 23
        const val LZMA = 0x030101L
        const val LZMA2 = 0x21L
        const val BCJ2 = 0x0303011bL
    }
}
