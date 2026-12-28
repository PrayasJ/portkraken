package io.github.prayasj.portkraken.core.library

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/** When a Windows program was built, as its header says: stores and trainers tell its versions apart by it. */
object ProgramBuild {
    /** Seconds since 1970, or 0 when [file] isn't a Windows program. */
    fun of(file: File): Long = read(file) { it.skipBytes(4); little(it) }

    /** Whether [file] is a 64-bit program for a PC. */
    fun isX64(file: File): Boolean = read(file) { it.readUnsignedShort().toLong() } == 0x6486L

    private fun read(file: File, what: (RandomAccessFile) -> Long): Long = try {
        RandomAccessFile(file, "r").use { f ->
            if (f.readUnsignedShort() != 0x4D5A) return 0
            f.seek(0x3C)
            val header = little(f)
            if (header < 0x40 || header > f.length() - 12) return 0
            f.seek(header)
            if (f.readInt() != 0x50450000) return 0
            what(f)
        }
    } catch (_: IOException) {
        0
    }

    private fun little(f: RandomAccessFile): Long = Integer.reverseBytes(f.readInt()).toLong() and 0xFFFFFFFFL
}
