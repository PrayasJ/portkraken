package io.github.prayasj.portkraken.core.cheats

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** The memory of a running game. */
interface GameMemory {
    /** Where the game keeps what it changes: start and end. */
    fun places(): List<LongRange>
    /** Fills [into] from [at]; how many bytes there were. */
    fun read(at: Long, into: ByteArray, length: Int = into.size): Int
    @Throws(IOException::class) fun write(at: Long, bytes: ByteArray)
    /** Where a program or library begins, or null when it isn't there. */
    fun module(name: String): Long?
    /** Of a pointer: 4 or 8. */
    val pointer: Int
}

/** Finds where a game keeps a number: all places that have it, then, once it changed, those that changed along. */
class ValueFinder(private val memory: GameMemory) {
    enum class Next { EXACT, MORE, LESS, CHANGED, SAME }

    var kind = ValueKind.INT
        private set
    private var at = LongArray(0)
    private var last = DoubleArray(0)
    var count = 0
        private set
    /** More places had it than can be kept: another number is better to look for. */
    var cut = false
        private set

    fun clear() { at = LongArray(0); last = DoubleArray(0); count = 0; cut = false }

    /** The first look, for [text]. [going] hears how far it is, 0 to 1, and stops it with false. */
    fun first(kind: ValueKind, text: String, going: (Float) -> Boolean = { true }): Boolean {
        val wanted = wanted(kind, text) ?: return false
        clear()
        this.kind = kind
        at = LongArray(1024)
        last = DoubleArray(1024)
        val places = memory.places()
        val total = places.sumOf { it.last - it.first + 1 }.coerceAtLeast(1)
        var seen = 0L
        val data = ByteArray(BLOCK)
        val view = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        for (place in places) {
            var from = place.first
            while (from <= place.last) {
                if (!going(seen.toFloat() / total)) return false
                val n = memory.read(from, data, minOf(BLOCK.toLong(), place.last - from + 1).toInt())
                // Numbers are kept at places that divide by their size.
                var i = 0
                while (i + kind.bytes <= n) {
                    val here = kind.number(view, i)
                    if (wanted.fits(here)) if (!add(from + i, here)) return true
                    i += kind.bytes
                }
                val step = minOf(BLOCK.toLong(), place.last - from + 1)
                from += step
                seen += step
            }
        }
        return true
    }

    /** Keeps those that now are as asked; [text] is only read for [Next.EXACT]. */
    fun next(how: Next, text: String = ""): Boolean {
        val wanted = if (how == Next.EXACT) wanted(kind, text) ?: return false else null
        val data = ByteArray(BLOCK)
        val view = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        var kept = 0
        var i = 0
        while (i < count) {
            // Those close to each other are read together.
            val start = at[i]
            var end = i
            while (end + 1 < count && at[end + 1] + kind.bytes - start <= BLOCK && at[end + 1] - at[end] <= NEAR) end++
            val length = (at[end] + kind.bytes - start).toInt()
            val n = memory.read(start, data, length)
            for (k in i..end) {
                val off = (at[k] - start).toInt()
                if (off + kind.bytes > n) continue
                val now = kind.number(view, off)
                val before = last[k]
                val stays = when (how) {
                    Next.EXACT -> wanted!!.fits(now)
                    Next.MORE -> now > before
                    Next.LESS -> now < before
                    Next.CHANGED -> now != before
                    Next.SAME -> now == before
                }
                if (stays) { at[kept] = at[k]; last[kept] = now; kept++ }
            }
            i = end + 1
        }
        count = kept
        cut = false
        return true
    }

    fun found(most: Int): List<Long> = at.take(minOf(most, count))

    private fun add(where: Long, value: Double): Boolean {
        if (count == MOST) { cut = true; return false }
        if (count == at.size) { at = at.copyOf(minOf(MOST, count * 2)); last = last.copyOf(minOf(MOST, count * 2)) }
        at[count] = where
        last[count++] = value
        return true
    }

    private class Wanted(val value: Double, val near: Double) { fun fits(n: Double) = if (near == 0.0) n == value else abs(n - value) < near }

    /** A game shows 57 for 57.3: numbers with a fraction fit as far as they were written out. */
    private fun wanted(kind: ValueKind, text: String): Wanted? {
        val bytes = kind.write(text) ?: return null
        val value = kind.number(ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN), 0)
        if (kind != ValueKind.FLOAT && kind != ValueKind.DOUBLE) return Wanted(value, 0.0)
        val digits = text.trim().replace(',', '.').substringAfter('.', "").length
        return Wanted(value, Math.pow(10.0, -digits.toDouble()))
    }

    companion object {
        private const val BLOCK = 1 shl 20
        private const val NEAR = 4096
        private const val MOST = 4_000_000

        /** Where [entry] of [table] is now; null while the game hasn't got it. */
        fun resolve(memory: GameMemory, table: CheatTable, entry: CheatEntry, depth: Int = 0): Long? {
            val address = entry.address ?: return null
            var at = when {
                address.fromParent -> (table.entries.getOrNull(entry.parent)?.takeIf { depth < 20 }?.let { resolve(memory, table, it, depth + 1) } ?: return null) + address.at
                address.module.isNotEmpty() -> (memory.module(address.module) ?: return null) + address.at
                else -> address.at
            }
            val data = ByteArray(8)
            for (offset in address.offsets) {
                if (memory.read(at, data, memory.pointer) != memory.pointer) return null
                val to = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).let { if (memory.pointer == 4) it.getInt(0).toLong() and 0xffffffffL else it.getLong(0) }
                if (to == 0L) return null
                at = to + offset
            }
            return at.takeIf { it > 0 }
        }
    }
}
