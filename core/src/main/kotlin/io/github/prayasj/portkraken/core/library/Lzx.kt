package io.github.prayasj.portkraken.core.library

import java.io.IOException

/** Microsoft's LZX compression as cabinets have it, with a window of 2^[bits] bytes. */
internal class Lzx(bits: Int) {
    private val slots = when (bits) {
        in 15..19 -> bits * 2
        20 -> 42
        21 -> 50
        else -> throw IOException("unknown window")
    }
    private val window = ByteArray(1 shl bits)
    private val mask = window.size - 1
    private val mainLengths = IntArray(256 + slots * 8)
    private val lengthLengths = IntArray(249)
    private val main = Codes()
    private val length = Codes()
    private val aligned = Codes()
    private val pre = Codes()

    private var at = 0L
    private var frames = 0
    private var r0 = 1
    private var r1 = 1
    private var r2 = 1
    private var kind = 0
    private var blockSize = 0
    private var left = 0
    private var started = false
    private var callSize = 0

    private var data = ByteArray(0)

    /** The byte the words are counted from, and the bits taken since. */
    private var base = 0
    private var bit = 0

    /** The next [size] bytes, from the block [packed]. */
    fun frame(packed: ByteArray, size: Int): ByteArray {
        data = packed
        base = 0
        bit = 0
        if (!started) {
            started = true
            if (take(1) == 1) callSize = take(16) shl 16 or take(16)
        }
        val from = at - over
        val end = from + size
        while (at < end) {
            if (left == 0) block()
            // A match may reach a little into the next frame.
            val stop = minOf(end, at + left)
            val before = at
            if (kind == PLAIN) plain((stop - at).toInt()) else codes(stop)
            left -= (at - before).toInt()
            if (left < 0) throw IOException("damaged block")
        }
        over = (at - end).toInt()
        val out = ByteArray(size) { window[(from + it).toInt() and mask] }
        calls(out, from.toInt())
        frames++
        return out
    }

    private var over = 0

    private fun block() {
        if (kind == PLAIN) {
            // The words go on from the byte where it ended. An odd one is filled up; at the start of a frame, the filler went with the frame before.
            val filler = if (blockSize and 1 == 1 && base + bit > 0) 1 else 0
            base += bit / 8 + filler
            bit = 0
        }
        kind = take(3)
        blockSize = take(16) shl 8 or take(8)
        left = blockSize
        if (blockSize == 0) throw IOException("damaged block")
        when (kind) {
            VERBATIM, ALIGNED -> {
                if (kind == ALIGNED) aligned.build(IntArray(8) { take(3) })
                lengths(mainLengths, 0, 256)
                lengths(mainLengths, 256, mainLengths.size)
                main.build(mainLengths)
                lengths(lengthLengths, 0, lengthLengths.size)
                length.build(lengthLengths)
            }
            PLAIN -> {
                bit += 16 - bit % 16
                r0 = int(); r1 = int(); r2 = int()
            }
            else -> throw IOException("unknown block")
        }
    }

    private fun plain(count: Int) {
        val from = base + bit / 8
        if (from + count > data.size) throw IOException("the block ends early")
        for (i in 0 until count) window[at++.toInt() and mask] = data[from + i]
        bit += count * 8
    }

    private fun codes(stop: Long) {
        while (at < stop) {
            val symbol = main.next()
            if (symbol < 256) {
                window[at++.toInt() and mask] = symbol.toByte()
                continue
            }
            var count = (symbol and 7) + 2
            if (count == 9) count += length.next()
            val slot = symbol - 256 shr 3
            val distance = when (slot) {
                0 -> r0
                1 -> r1.also { r1 = r0; r0 = it }
                2 -> r2.also { r2 = r0; r0 = it }
                else -> {
                    val extra = EXTRA[slot]
                    val more = if (kind == ALIGNED && extra >= 3) (take(extra - 3) shl 3) + aligned.next() else take(extra)
                    (BASE[slot] - 2 + more).also { r2 = r1; r1 = r0; r0 = it }
                }
            }
            if (distance <= 0 || distance > window.size) throw IOException("damaged block")
            repeat(count) {
                window[at.toInt() and mask] = window[(at - distance).toInt() and mask]
                at++
            }
        }
    }

    private fun lengths(into: IntArray, first: Int, end: Int) {
        pre.build(IntArray(20) { take(4) })
        var i = first
        while (i < end) {
            val code = pre.next()
            val run: Int
            val value: Int
            when (code) {
                17 -> { run = take(4) + 4; value = 0 }
                18 -> { run = take(5) + 20; value = 0 }
                19 -> { run = take(1) + 4; value = (into[i] - pre.next() + 17) % 17 }
                else -> { run = 1; value = (into[i] - code + 17) % 17 }
            }
            if (i + run > end) throw IOException("damaged block")
            repeat(run) { into[i++] = value }
        }
    }

    /** The compressor writes the targets of x86 calls as places in the file; this makes them distances again. */
    private fun calls(out: ByteArray, from: Int) {
        if (callSize == 0 || frames >= 32768 || out.size <= 10) return
        var i = 0
        while (i < out.size - 10) {
            if (out[i++] != 0xE8.toByte()) continue
            val here = from + i - 1
            val to = (0..3).fold(0) { v, k -> v or (out[i + k].toInt() and 0xff shl 8 * k) }
            if (to >= -here && to < callSize) {
                val distance = if (to >= 0) to - here else to + callSize
                for (k in 0..3) out[i + k] = (distance shr 8 * k).toByte()
            }
            i += 4
        }
    }

    private fun int(): Int {
        val p = base + bit / 8
        if (p + 4 > data.size) throw IOException("the block ends early")
        bit += 32
        return (0..3).fold(0) { v, k -> v or (data[p + k].toInt() and 0xff shl 8 * k) }
    }

    private fun word(i: Int): Int = (base + i * 2).let { p ->
        if (p + 1 < data.size) data[p].toInt() and 0xff or (data[p + 1].toInt() and 0xff shl 8) else 0
    }

    /** The next 16 bits, without taking them. The bits come in words, highest first. */
    private fun peek(): Int {
        val i = bit shr 4
        return (word(i) shl 16 or word(i + 1)) ushr (16 - (bit and 15)) and 0xffff
    }

    private fun take(count: Int): Int {
        if (count > 16) return take(count - 16) shl 16 or take(16)
        val value = peek() ushr 16 - count
        bit += count
        // Reading a little ahead at the end is fine, taking what isn't there is not.
        if (bit > (data.size - base) * 8 + 16) throw IOException("the block ends early")
        return value
    }

    /** Huffman codes of up to 16 bits, looked up whole. */
    private inner class Codes {
        private var width = 0
        private var table = IntArray(0)

        fun build(lengths: IntArray) {
            width = lengths.max()
            if (table.size < 1 shl width) table = IntArray(1 shl width)
            var next = 0
            for (n in 1..width) for (symbol in lengths.indices) if (lengths[symbol] == n) {
                val end = next + (1 shl width - n)
                if (end > 1 shl width) throw IOException("damaged codes")
                table.fill(symbol shl 5 or n, next, end)
                next = end
            }
            table.fill(0, next, 1 shl width)
        }

        fun next(): Int {
            val found = if (width == 0) 0 else table[peek() ushr 16 - width]
            if (found == 0) throw IOException("damaged codes")
            bit += found and 31
            if (bit > (data.size - base) * 8 + 16) throw IOException("the block ends early")
            return found shr 5
        }
    }

    private companion object {
        const val VERBATIM = 1
        const val ALIGNED = 2
        const val PLAIN = 3
        val EXTRA = IntArray(51) { if (it < 4) 0 else minOf(it / 2 - 1, 17) }
        val BASE = IntArray(51).also { for (i in 1..50) it[i] = it[i - 1] + (1 shl EXTRA[i - 1]) }
    }
}
