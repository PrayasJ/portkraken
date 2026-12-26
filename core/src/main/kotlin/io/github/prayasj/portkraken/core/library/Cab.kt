package io.github.prayasj.portkraken.core.library

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Reads a Microsoft cabinet: the one in [source] that starts at [start]. MSZip and LZX, one volume. */
class Cab(source: ByteBuffer, private val start: Int = 0) {
    private class Folder(val at: Int, val blocks: Int, val method: Int)
    private class Entry(val name: String, val size: Int, val at: Long, val folder: Int)

    private val b: ByteBuffer = source.duplicate().order(ByteOrder.LITTLE_ENDIAN)
    private val folders = ArrayList<Folder>()
    private val entries = ArrayList<Entry>()
    private var dataReserve = 0

    val names: List<String> get() = entries.map { it.name }

    init {
        reading {
            if (b.getInt(start) != MAGIC) throw IOException("not a cabinet")
            val folderCount = u16(start + 26); val fileCount = u16(start + 28); val flags = u16(start + 30)
            if (flags and 3 != 0) throw IOException("a cabinet in several parts")
            var p = start + 36
            var folderReserve = 0
            if (flags and 4 != 0) {
                folderReserve = u8(p + 2); dataReserve = u8(p + 3)
                p += 4 + u16(p)
            }
            repeat(folderCount) {
                folders += Folder(offset(b.getInt(p)), u16(p + 4), u16(p + 6))
                p += 8 + folderReserve
            }
            p = offset(b.getInt(start + 16))
            repeat(fileCount) {
                val size = b.getInt(p); val at = b.getInt(p + 4).toLong() and 0xffffffffL; val folder = u16(p + 8)
                p += 16
                val name = StringBuilder()
                while (true) { val c = u8(p++); if (c == 0) break; name.append(c.toChar()) }
                if (size < 0 || folder >= folders.size) throw IOException("damaged cabinet")
                entries += Entry(name.toString(), size, at, folder)
            }
        }
    }

    /** Hands every file [wanted] by its name to [take]. Each is in memory while it is read. */
    fun extract(wanted: (String) -> Boolean, take: (name: String, bytes: ByteArray) -> Unit) = reading {
        entries.filter { wanted(it.name) }.groupBy { it.folder }.forEach { (folder, files) -> read(folders[folder], files.sortedBy { it.at }, take) }
    }

    private fun read(folder: Folder, files: List<Entry>, take: (String, ByteArray) -> Unit) {
        val method = folder.method and 15
        val lzx = if (method == LZX) Lzx(folder.method shr 8 and 31) else null
        val inflater = if (method == MSZIP) Inflater(true) else null
        try {
            val open = files.mapTo(ArrayDeque()) { it to lazy(LazyThreadSafetyMode.NONE) { ByteArray(it.size) } }
            var last = ByteArray(0)
            var p = folder.at
            var done = 0L
            for (block in 0 until folder.blocks) {
                if (open.isEmpty()) return
                val packed = u16(p + 4); val size = u16(p + 6)
                val data = ByteArray(packed)
                b.position(p + 8 + dataReserve)
                b.get(data)
                p += 8 + dataReserve + packed
                last = when {
                    lzx != null -> lzx.frame(data, size)
                    inflater != null -> inflate(inflater, data, size, last)
                    method == 0 -> data
                    else -> throw IOException("unknown compression $method")
                }
                for ((e, bytes) in open) {
                    if (e.at >= done + last.size) break
                    val from = maxOf(e.at, done); val to = minOf(e.at + e.size, done + last.size)
                    if (to > from) last.copyInto(bytes.value, (from - e.at).toInt(), (from - done).toInt(), (to - done).toInt())
                }
                done += last.size
                while (open.isNotEmpty() && open.first().first.let { it.at + it.size } <= done) open.removeFirst().let { (e, bytes) -> take(e.name, bytes.value) }
            }
            if (open.isNotEmpty()) throw IOException("the cabinet ends early")
        } finally {
            inflater?.end()
        }
    }

    /** One MSZip block: deflate that may look back into the block before it. */
    private fun inflate(inflater: Inflater, data: ByteArray, size: Int, before: ByteArray): ByteArray {
        if (data.size < 2 || data[0] != 'C'.code.toByte() || data[1] != 'K'.code.toByte()) throw IOException("damaged block")
        inflater.reset()
        if (before.isNotEmpty()) inflater.setDictionary(before)
        inflater.setInput(data, 2, data.size - 2)
        val out = ByteArray(size)
        var n = 0
        while (n < size) {
            val got = inflater.inflate(out, n, size - n)
            if (got == 0) throw IOException("damaged block")
            n += got
        }
        return out
    }

    private fun u8(at: Int) = b.get(at).toInt() and 0xff
    private fun u16(at: Int) = b.getShort(at).toInt() and 0xffff
    private fun offset(from: Int): Int = if (from < 0) throw IOException("damaged cabinet") else start + from

    /** Damage shows as reading outside of something. */
    private inline fun <T> reading(what: () -> T): T = try {
        what()
    } catch (e: IndexOutOfBoundsException) {
        throw IOException("damaged cabinet", e)
    } catch (e: IllegalArgumentException) {
        throw IOException("damaged cabinet", e)
    } catch (e: java.nio.BufferUnderflowException) {
        throw IOException("damaged cabinet", e)
    } catch (e: DataFormatException) {
        throw IOException("damaged cabinet", e)
    }

    companion object {
        private const val MAGIC = 0x4643534d
        private const val MSZIP = 1
        private const val LZX = 3

        /** Where the first cabinet in [bytes] starts, for one inside an installer; -1 when there is none. */
        fun find(bytes: ByteArray): Int {
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            return (0..bytes.size - 36).firstOrNull { bytes[it] == 'M'.code.toByte() && b.getInt(it) == MAGIC && b.getInt(it + 4) == 0 && b.getInt(it + 8) in 36..bytes.size - it } ?: -1
        }
    }
}
