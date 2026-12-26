package io.github.prayasj.portkraken.core.library

import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/** Reads a tar archive. Only plain files count; links and devices are left out. */
internal object Tar {
    private const val BLOCK = 512

    /** Hands every file in [input] to [take], with its path and its content. */
    fun files(input: InputStream, take: (path: String, data: InputStream) -> Unit) {
        val head = ByteArray(BLOCK)
        var long: String? = null
        while (true) {
            if (!fill(input, head)) return
            if (head.all { it == 0.toByte() }) return
            var sum = 0
            for (i in 0 until BLOCK) sum += if (i in 148 until 156) 32 else head[i].toInt() and 0xff
            if (sum.toLong() != number(head, 148, 8)) throw IOException("damaged archive")
            val size = number(head, 124, 12)
            val data = Part(input, size)
            when (head[156].toInt().toChar()) {
                // GNU's way to give the next file a longer name.
                'L' -> {
                    if (size > 4096) throw IOException("damaged archive")
                    long = String(data.readBytes(), Charsets.UTF_8).trimEnd('\u0000')
                }
                '0', '\u0000' -> {
                    // In GNU's own format the place of the prefix has other things.
                    val prefix = if (String(head, 257, 6, Charsets.US_ASCII) == "ustar\u0000") text(head, 345, 155) else ""
                    val path = long ?: if (prefix.isEmpty()) text(head, 0, 100) else "$prefix/${text(head, 0, 100)}"
                    long = null
                    if (path.startsWith("/") || path.split('/').any { it == ".." }) throw IOException("unexpected path $path")
                    take(path, data)
                }
                else -> long = null
            }
            data.finish((BLOCK - size % BLOCK) % BLOCK)
        }
    }

    private fun fill(input: InputStream, into: ByteArray): Boolean {
        var n = 0
        while (n < into.size) {
            val got = input.read(into, n, into.size - n)
            if (got < 0) { if (n == 0) return false else throw EOFException("the archive ends early") }
            n += got
        }
        return true
    }

    private fun text(b: ByteArray, at: Int, size: Int): String {
        var end = at
        while (end < at + size && b[end] != 0.toByte()) end++
        return String(b, at, end - at, Charsets.UTF_8)
    }

    private fun number(b: ByteArray, at: Int, size: Int): Long {
        val text = text(b, at, size).trim()
        return if (text.isEmpty()) 0 else text.toLongOrNull(8)?.takeIf { it >= 0 } ?: throw IOException("damaged archive")
    }

    private class Part(private val input: InputStream, private var left: Long) : InputStream() {
        override fun read(): Int {
            val one = ByteArray(1)
            return if (read(one, 0, 1) < 0) -1 else one[0].toInt() and 0xff
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (left == 0L) return -1
            val n = input.read(b, off, minOf(left, len.toLong()).toInt())
            if (n < 0) throw EOFException("the archive ends early")
            left -= n
            return n
        }

        fun finish(padding: Long) {
            left += padding
            val rest = ByteArray(8192)
            while (left > 0) read(rest, 0, rest.size)
        }
    }
}
