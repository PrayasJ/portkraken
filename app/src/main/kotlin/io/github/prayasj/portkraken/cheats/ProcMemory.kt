package io.github.prayasj.portkraken.cheats

import io.github.prayasj.portkraken.core.cheats.GameMemory
import io.github.prayasj.portkraken.core.library.ProgramBuild
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The memory of a game that this app started. Android lets an app see only its own processes. */
class ProcMemory(private val pid: Int, private val game: File, override val pointer: Int) : GameMemory, Closeable {
    private val file = RandomAccessFile("/proc/$pid/mem", "rw")
    private val modules = HashMap<String, Long>()

    private class Place(val range: LongRange, val can: String, val offset: Long, val name: String)

    private fun all(): List<Place> = try {
        File("/proc/$pid/maps").readLines().mapNotNull { line ->
            val part = line.split(Regex("\\s+"), 6)
            val (from, to) = part[0].split('-').map { it.toULongOrNull(16)?.toLong() ?: return@mapNotNull null }
            if (from < 0 || to <= from || part.size < 5) null else Place(from until to, part[1], part[2].toLong(16), part.getOrElse(5) { "" })
        }
    } catch (_: IOException) {
        emptyList()
    }

    /** What the game can change and no one else shares; code made on the way is left out. */
    override fun places(): List<LongRange> = all().filter { p ->
        p.can.startsWith("rw-p") && !p.name.startsWith("/dev/") && NOT_ITS.none { it in p.name } && !p.name.endsWith(".so")
    }.flatMap { used(it.range) }

    /** The parts of [range] that were ever written to: a game sets aside far more than it uses. */
    private fun used(range: LongRange): List<LongRange> {
        val out = ArrayList<LongRange>()
        try {
            RandomAccessFile("/proc/$pid/pagemap", "r").use { map ->
                val data = ByteArray(1 shl 18)
                var page = range.first / PAGE
                val end = (range.last + 1) / PAGE
                var from = -1L
                while (page < end) {
                    val want = minOf(data.size.toLong(), (end - page) * 8).toInt()
                    map.seek(page * 8)
                    map.readFully(data, 0, want)
                    for (i in 0 until want / 8) {
                        // The two highest bits: in memory, or put aside.
                        val there = data[i * 8 + 7].toInt() and 0xC0 != 0
                        if (there && from < 0) from = page + i
                        if (!there && from >= 0) { out += from * PAGE until (page + i) * PAGE; from = -1 }
                    }
                    page += want / 8
                }
                if (from >= 0) out += from * PAGE until end * PAGE
            }
        } catch (_: IOException) {
            return listOf(range)
        }
        return out
    }

    @Synchronized
    override fun read(at: Long, into: ByteArray, length: Int): Int {
        if (at <= 0) return 0
        var got = 0
        try {
            file.seek(at)
            while (got < length) {
                val n = file.read(into, got, length - got)
                if (n <= 0) break
                got += n
            }
        } catch (_: IOException) {
            // A part of it is gone by now.
        }
        return got
    }

    @Synchronized
    override fun write(at: Long, bytes: ByteArray) {
        if (at <= 0) throw IOException("no such place")
        file.seek(at)
        file.write(bytes)
    }

    override fun module(name: String): Long? = synchronized(modules) { modules[name.lowercase()] } ?: find(name)?.also { synchronized(modules) { modules[name.lowercase()] = it } }

    private fun find(name: String): Long? {
        val places = all()
        places.filter { it.offset == 0L && it.name.substringAfterLast('/').equals(name, true) }.minOfOrNull { it.range.first }?.let { return it }
        // Put there by hand rather than from its file: known by its header, as the file on the disk has it.
        val own = game.walkTopDown().firstOrNull { it.name.equals(name, true) && it.isFile } ?: return null
        val build = ProgramBuild.of(own).takeIf { it != 0L } ?: return null
        val head = ByteArray(0x400)
        val view = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN)
        return places.firstOrNull { p ->
            if (!p.can.startsWith("r") || p.name.startsWith("/dev/") || read(p.range.first, head) < head.size || view.getShort(0).toInt() != 0x5A4D) return@firstOrNull false
            val at = view.getInt(0x3C)
            at in 0x40..0x3F0 && view.getInt(at) == 0x4550 && (view.getInt(at + 8).toLong() and 0xffffffffL) == build
        }?.range?.first
    }

    override fun close() = file.close()

    companion object {
        private val PAGE = android.system.Os.sysconf(android.system.OsConstants._SC_PAGESIZE)
        private val NOT_ITS = listOf("[stack", "dalvik", "scudo", "kgsl", "[vvar")

        /** The game among the running programs: called [program], or else the biggest that isn't Windows' own. */
        fun of(program: File, game: File): ProcMemory? {
            class Running(val pid: Int, val name: String, val pages: Long)
            val all = File("/proc").listFiles { f -> f.name.all(Char::isDigit) }.orEmpty().mapNotNull { dir ->
                try {
                    val said = File(dir, "cmdline").readText().split('\u0000').map { it.replace('\\', '/') }
                    val exe = said.lastOrNull { it.endsWith(".exe", true) } ?: return@mapNotNull null
                    if ("/windows/" in exe.lowercase() || HELPERS.any { exe.endsWith(it, true) }) return@mapNotNull null
                    Running(dir.name.toInt(), exe.substringAfterLast('/'), File(dir, "statm").readText().split(' ')[1].toLong())
                } catch (_: Exception) {
                    // Gone by now, or not to be seen.
                    null
                }
            }
            val here = all.filter { it.name.equals(program.name, true) }.maxByOrNull { it.pages }
            val biggest = all.maxByOrNull { it.pages }
            // A small program may only have started the game.
            val it = if (here != null && biggest != null && biggest.pages < here.pages * 4) here else biggest ?: return null
            val file = game.walkTopDown().firstOrNull { f -> f.isFile && f.name.equals(it.name, true) } ?: return null
            return try { ProcMemory(it.pid, game, if (ProgramBuild.isX64(file)) 8 else 4) } catch (_: IOException) { null }
        }

        private val HELPERS = listOf("starter.exe", "steam.exe", "steamwebhelper.exe", "steam-helper.exe", "UnityCrashHandler64.exe", "UnityCrashHandler32.exe", "CrashReportClient.exe", "explorer.exe", "services.exe")
    }
}
