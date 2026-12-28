package io.github.prayasj.portkraken.core.library

import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Single files out of a big zip on a server, without the rest of it. */
class RemoteZip(private val client: OkHttpClient, private val url: String) {
    private class Entry(val name: String, val method: Int, val crc: Long, val packed: Long, val size: Long, val at: Long)

    /** The files whose name after the last slash is one of [names], by that name. Throws when one is missing or bigger than [most]. */
    fun files(names: Set<String>, most: Int = 64 shl 20): Map<String, ByteArray> {
        val all = entries()
        return names.associateWith { name ->
            val entry = all.firstOrNull { it.name.substringAfterLast('/') == name } ?: throw IOException("$name isn't there")
            if (entry.size !in 0..most || entry.packed !in 0..most) throw IOException("$name is too big")
            read(entry)
        }
    }

    private fun entries(): List<Entry> {
        val (tail, whole) = get(null, TAIL)
        val b = ByteBuffer.wrap(tail).order(ByteOrder.LITTLE_ENDIAN)
        val end = (tail.size - 22 downTo 0).firstOrNull { b.getInt(it) == 0x06054B50 } ?: throw IOException("no zip")
        val size = b.getInt(end + 12).toLong() and MASK
        val from = b.getInt(end + 16).toLong() and MASK
        if (size > LIST || from + size > whole) throw IOException("no zip")
        val list = if (from >= whole - tail.size) ByteBuffer.wrap(tail, (from - (whole - tail.size)).toInt(), size.toInt()).slice() else ByteBuffer.wrap(get(from, size.toInt()).first)
        list.order(ByteOrder.LITTLE_ENDIAN)
        return buildList {
            var at = 0
            while (at + 46 <= list.limit() && list.getInt(at) == 0x02014B50) {
                val name = list.getShort(at + 28).toInt() and 0xFFFF
                val more = (list.getShort(at + 30).toInt() and 0xFFFF) + (list.getShort(at + 32).toInt() and 0xFFFF)
                if (at + 46 + name > list.limit()) throw IOException("no zip")
                val text = ByteArray(name) { list.get(at + 46 + it) }
                add(Entry(String(text), list.getShort(at + 10).toInt(), long(list, at + 16), long(list, at + 20), long(list, at + 24), long(list, at + 42)))
                at += 46 + name + more
            }
        }
    }

    private fun long(b: ByteBuffer, at: Int) = b.getInt(at).toLong() and MASK

    private fun read(entry: Entry): ByteArray {
        // The name may be followed by more here than in the list.
        val head = ByteBuffer.wrap(get(entry.at, 30).first).order(ByteOrder.LITTLE_ENDIAN)
        if (head.getInt(0) != 0x04034B50) throw IOException("no zip")
        val skip = 30 + (head.getShort(26).toInt() and 0xFFFF) + (head.getShort(28).toInt() and 0xFFFF)
        val packed = if (entry.packed == 0L) ByteArray(0) else get(entry.at + skip, entry.packed.toInt()).first
        val file = when (entry.method) {
            0 -> packed
            8 -> {
                val inflater = Inflater(true)
                try {
                    inflater.setInput(packed)
                    val out = ByteArray(entry.size.toInt())
                    var n = 0
                    while (n < out.size) n += inflater.inflate(out, n, out.size - n).also { if (it == 0) throw IOException("cut short") }
                    out
                } catch (e: DataFormatException) {
                    throw IOException(e)
                } finally {
                    inflater.end()
                }
            }
            else -> throw IOException("packed in a way that isn't known")
        }
        if (file.size.toLong() != entry.size || CRC32().apply { update(file) }.value != entry.crc) throw IOException("damaged")
        return file
    }

    /** [size] bytes at [from], or the last ones without it, and how big the whole file is. */
    private fun get(from: Long?, size: Int): Pair<ByteArray, Long> {
        val range = if (from == null) "bytes=-$size" else "bytes=$from-${from + size - 1}"
        client.newCall(Request.Builder().url(url).header("Range", range).build()).execute().use { r ->
            if (r.code != 206) throw IOException("HTTP ${r.code}")
            val whole = r.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: throw IOException("no size")
            val bytes = r.body.source().run { request(size + 1L); buffer.readByteArray() }
            if (bytes.size > size || from != null && bytes.size != size) throw IOException("another size")
            return bytes to whole
        }
    }

    private companion object {
        const val TAIL = 66_000
        const val LIST = 16 shl 20
        const val MASK = 0xFFFFFFFFL
    }
}
