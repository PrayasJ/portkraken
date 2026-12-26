package io.github.prayasj.portkraken.core.library

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** What a Windows program says about itself: whether it is made for .NET, and the libraries it loads. */
class PcProgram(val net: Boolean, val libraries: Set<String>, val later: Set<String>) {
    companion object {
        /** Reads the program or library in [file]; null when it is none. [libraries] have to be there, [later] ones are only looked for when used. */
        fun read(file: File): PcProgram? = try {
            RandomAccessFile(file, "r").use(::read)
        } catch (_: IOException) {
            null
        } catch (_: IndexOutOfBoundsException) {
            null
        }

        private class Section(val at: Long, val size: Long, val from: Long)

        private fun read(f: RandomAccessFile): PcProgram? {
            fun bytes(at: Long, size: Int): ByteBuffer {
                if (at < 0 || at >= f.length()) throw IOException("outside of the file")
                val b = ByteArray(minOf(size.toLong(), f.length() - at).toInt())
                f.seek(at)
                f.readFully(b)
                return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
            }
            val dos = bytes(0, 64)
            if (dos.getShort(0).toInt() != 0x5a4d) return null
            val start = dos.getInt(60).toLong()
            val head = bytes(start, 24 + 240)
            if (head.getInt(0) != 0x4550) return null
            val sectionCount = head.getShort(6).toInt() and 0xffff
            val optional = head.getShort(20).toInt() and 0xffff
            val wide = when (head.getShort(24).toInt()) { 0x10b -> false; 0x20b -> true; else -> return null }
            val tables = 24 + if (wide) 112 else 96
            val count = head.getInt(tables - 4)
            fun table(n: Int): Long = if (n < count && tables + n * 8 + 4 <= 24 + optional) head.getInt(tables + n * 8).toLong() and 0xffffffffL else 0

            if (sectionCount > 96) return null
            val list = bytes(start + 24 + optional, sectionCount * 40)
            val sections = (0 until sectionCount).map { i ->
                fun at(n: Int) = list.getInt(i * 40 + n).toLong() and 0xffffffffL
                Section(at(12), maxOf(at(8), at(16)), at(20))
            }
            fun place(address: Long): Long = sections.firstOrNull { address >= it.at && address < it.at + it.size }?.let { address - it.at + it.from } ?: throw IOException("outside of every section")
            fun name(address: Long): String {
                val b = bytes(place(address), 256)
                val text = StringBuilder()
                while (b.hasRemaining()) { val c = b.get().toInt(); if (c == 0) break; text.append(c.toChar()) }
                return text.toString().lowercase()
            }
            /** The names in a table of [size]-byte lines, each with its address at [at]. */
            fun names(table: Long, size: Int, at: Int): Set<String> {
                if (table == 0L) return emptySet()
                val out = LinkedHashSet<String>()
                val from = place(table)
                for (i in 0 until 1000) {
                    val line = bytes(from + i * size, size)
                    val address = line.getInt(at).toLong() and 0xffffffffL
                    if (address == 0L) break
                    out += name(address)
                }
                return out
            }
            // Packed programs may have damaged tables; what else is known still counts.
            fun safe(read: () -> Set<String>) = try { read() } catch (_: IOException) { emptySet() } catch (_: IndexOutOfBoundsException) { emptySet() }
            return PcProgram(table(14) != 0L, safe { names(table(1), 20, 12) }, safe { names(table(13), 32, 4) })
        }
    }
}

/** What a PC game needs of Windows, read from its own files. */
data class PcNeeds(
    /** The app's own names of what it can get for it (`pc-parts.json`). */
    val parts: Set<String> = emptySet(),
    /** What it uses, for the player to read: "DirectX 11", "Visual C++". */
    val uses: List<String> = emptyList(),
    /** What it can't start without and nobody has, for the player to read. */
    val missing: List<String> = emptyList(),
) {
    companion object {
        const val NET = "mono"
        const val PHYSX = "physx"
        private val PHYSX_LOADERS = listOf("physxloader", "physxloader64", "physxupdateloader", "physxupdateloader64")

        private val NUMBERED = Regex("(d3dx9|d3dx10|d3dx11|d3dcompiler)_\\d+")
        private val VISUAL = Regex("(msvcp140|vcruntime140|concrt140|vccorlib140|vcomp140)(_\\w+)?")
        private val VISUAL_ANY = Regex("(msvc[pr]|vcruntime|concrt|vcomp|mfc|atl)\\d+\\w*")
        private val GRAPHICS = listOf(
            "d3d8" to "DirectX 8", "ddraw" to "DirectDraw", "d3d9" to "DirectX 9", "d3d10" to "DirectX 10", "d3d10_1" to "DirectX 10", "d3d11" to "DirectX 11",
            "d3d12" to "DirectX 12", "opengl32" to "OpenGL", "vulkan-1" to "Vulkan",
        )
        private val NAMES = mapOf(
            "xlive" to "Games for Windows Live", "physxloader" to "PhysX", "physxloader64" to "PhysX", "openal32" to "OpenAL",
        )

        /** The part of [known] that has the library [name]. */
        private fun part(name: String, known: Set<String>): String? {
            val numbered = NUMBERED.matchEntire(name)
            return when {
                numbered != null -> name.takeIf { it in known } ?: numbered.groupValues[1].takeIf { it in known }
                VISUAL.matches(name) -> "vcrun14"
                name.startsWith("mfc140") -> "mfc140"
                name.startsWith("mfc42") -> "mfc42"
                else -> null
            }?.takeIf { it in known }
        }

        /**
         * Looks through [programs] of the game in [dir] and the libraries of its own that they load.
         * [known] are the parts there are, [windows] the libraries that are always there, without ".dll".
         */
        fun of(dir: File, programs: List<File>, known: Set<String>, windows: Set<String>): PcNeeds {
            val own by lazy { dir.walkTopDown().maxDepth(10).filter { it.isFile && it.extension.equals("dll", true) }.mapTo(HashSet()) { it.nameWithoutExtension.lowercase() } }
            val beside = HashMap<File, Map<String, File>>()
            fun near(file: File) = beside.getOrPut(file.parentFile) {
                file.parentFile.listFiles().orEmpty().filter { it.isFile && it.extension.equals("dll", true) }.associateBy { it.nameWithoutExtension.lowercase() }
            }
            val parts = LinkedHashSet<String>()
            val used = HashSet<String>()
            val missing = LinkedHashSet<String>()
            val seen = HashSet<File>()
            // What Windows loads before the game starts; the game can do without the rest.
            val must = programs.toHashSet()
            val queue = ArrayDeque(programs)
            while (queue.isNotEmpty() && seen.size < 200) {
                val file = queue.removeFirst()
                if (!seen.add(file)) continue
                val program = PcProgram.read(file) ?: continue
                if (program.net && file in programs) {
                    parts += NET
                    // It names the libraries it loads in its code; those that lie beside it are likely the ones.
                    queue += near(file).values
                }
                for (library in program.libraries + program.later) {
                    if (library.endsWith(".drv") || library.endsWith(".exe")) continue
                    val name = library.removeSuffix(".dll")
                    used += name
                    val there = near(file)[name] ?: programs.firstNotNullOfOrNull { near(it)[name] }
                    if (there != null) {
                        // Needed after all: what it loads is looked at again.
                        if (file in must && library in program.libraries && must.add(there)) seen -= there
                        queue += there
                        continue
                    }
                    if (name == "mscoree") { if (!program.net) parts += NET; continue }
                    val part = part(name, known)
                    if (part != null) { parts += part; continue }
                    val set = name.startsWith("api-ms-") || name.startsWith("ext-ms-")
                    // A library that lies elsewhere in the game's folder is one it finds by itself.
                    if (windows.isNotEmpty() && file in must && library in program.libraries && !set && name !in windows && name !in own) missing += NAMES[name] ?: library
                }
            }
            // Its loader looks for the rest in Windows, unless the game brings it.
            if (PHYSX_LOADERS.any { it in used } && own.none { it.startsWith("physxcore") }) parts += PHYSX
            val graphics = GRAPHICS.filter { it.first in used }.map { it.second }
            // A helper library for DirectX 9 says more than nothing when the graphics are only looked up later.
            val helper = if (graphics.isNotEmpty()) emptyList() else listOf("d3dx9" to "DirectX 9", "d3dx10" to "DirectX 10", "d3dx11" to "DirectX 11").filter { (n, _) -> used.any { it.startsWith(n) } }.map { it.second }
            val uses = graphics + helper + listOfNotNull("Visual C++".takeIf { used.any(VISUAL_ANY::matches) }, ".NET".takeIf { NET in parts }) + NAMES.filterKeys { it in used }.values
            return PcNeeds(parts.filterTo(LinkedHashSet()) { it in known }, uses.distinct(), missing.toList())
        }
    }
}
