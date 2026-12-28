package io.github.prayasj.portkraken.core.wand

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The part of FlatBuffers that Wand's service speaks: one flat table of numbers, texts and bytes. */
internal object WandWire {
    /** Writes a table of [fields], by their place. A value is a String, ByteArray, Long, Int, Byte or Boolean. */
    fun table(vararg fields: Pair<Int, Any>): ByteArray {
        val slots = (fields.maxOfOrNull { it.first } ?: -1) + 1
        val head = 4 + 2 * slots
        val start = pad(4 + head, 8)
        val offsets = IntArray(slots)
        var at = start + 4
        val places = fields.map { (slot, value) ->
            val size = when (value) { is Long -> 8; is Byte, is Boolean -> 1; else -> 4 }
            at = pad(at, size)
            offsets[slot] = at - start
            at.also { at += size }
        }
        val inline = at - start
        val tails = fields.map { (_, value) ->
            val bytes = when (value) { is String -> value.toByteArray() + 0; is ByteArray -> value; else -> null }
            bytes?.let { at = pad(at, 4); at.also { at += 4 + bytes.size } to bytes }
        }
        val out = ByteBuffer.allocate(at).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0, start).putShort(4, head.toShort()).putShort(6, inline.toShort()).putInt(start, start - 4)
        offsets.forEachIndexed { slot, offset -> out.putShort(8 + 2 * slot, offset.toShort()) }
        fields.forEachIndexed { n, (_, value) ->
            val place = places[n]
            when (value) {
                is Long -> out.putLong(place, value)
                is Int -> out.putInt(place, value)
                is Byte -> out.put(place, value)
                is Boolean -> out.put(place, if (value) 1 else 0)
                else -> {
                    val (tail, bytes) = tails[n]!!
                    out.putInt(place, tail - place).putInt(tail, bytes.size - if (value is String) 1 else 0)
                    out.position(tail + 4)
                    out.put(bytes)
                }
            }
        }
        return out.array()
    }

    private fun pad(at: Int, to: Int) = (at + to - 1) / to * to

    /** A table read back. What is missing or points outside of it reads as nothing. */
    class Table private constructor(private val buffer: ByteBuffer, private val start: Int, private val slots: Int, private val head: Int) {
        private fun place(slot: Int): Int? {
            val entry = 4 + 2 * slot
            if (entry + 2 > head) return null
            val offset = buffer.shortAt(slots + entry)?.takeIf { it != 0 } ?: return null
            return start + offset
        }

        fun long(slot: Int): Long = place(slot)?.let { buffer.longAt(it) } ?: 0
        fun yes(slot: Int): Boolean = place(slot)?.let { buffer.byteAt(it) }.let { it != null && it != 0.toByte() }
        fun text(slot: Int): String = String(bytes(slot))

        fun bytes(slot: Int): ByteArray {
            val at = place(slot) ?: return EMPTY
            val from = at.toLong() + (buffer.intAt(at)?.toLong()?.and(0xFFFFFFFFL) ?: return EMPTY)
            if (from > buffer.limit() - 4) return EMPTY
            val size = buffer.intAt(from.toInt())?.toLong()?.and(0xFFFFFFFFL) ?: return EMPTY
            if (from + 4 + size > buffer.limit()) return EMPTY
            return buffer.array().copyOfRange((from + 4).toInt(), (from + 4 + size).toInt())
        }

        companion object {
            private val EMPTY = ByteArray(0)

            fun of(bytes: ByteArray): Table? {
                val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val start = buffer.intAt(0) ?: return null
                val slots = start.toLong() - (buffer.intAt(start) ?: return null)
                if (slots !in 0..bytes.size.toLong()) return null
                return Table(buffer, start, slots.toInt(), buffer.shortAt(slots.toInt()) ?: return null)
            }
        }
    }

    fun ByteBuffer.byteAt(at: Int): Byte? = if (at in 0..limit() - 1) get(at) else null
    fun ByteBuffer.shortAt(at: Int): Int? = if (at in 0..limit() - 2) getShort(at).toInt() and 0xFFFF else null
    fun ByteBuffer.intAt(at: Int): Int? = if (at in 0..limit() - 4) getInt(at) else null
    fun ByteBuffer.longAt(at: Int): Long? = if (at in 0..limit() - 8) getLong(at) else null
}
