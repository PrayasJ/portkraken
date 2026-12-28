package io.github.prayasj.portkraken.core.library

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipFile

/** Unpacks the archives that mods come in. */
object ModArchive {
    class Unfit : IOException("can't be opened, or has names that aren't safe")
    class Full : IOException("no space")

    /** Puts the files of [archive], a .zip or .7z, into the empty folder [into]. [room] is asked on the way, as an archive may unpack to far more than it says. */
    fun unpack(archive: File, into: File, room: () -> Boolean) {
        val head = archive.inputStream().use { it.readNBytesOrLess(6) }
        when {
            head.startsWith(0x50, 0x4b) -> zip(archive, into, room)
            head.startsWith(0x37, 0x7a, 0xbc, 0xaf, 0x27, 0x1c) -> seven(archive, into, room)
            else -> throw Unfit()
        }
    }

    private fun zip(archive: File, into: File, room: () -> Boolean) {
        val zip = try { ZipFile(archive) } catch (_: IOException) { throw Unfit() }
        zip.use { z ->
            val entries = z.entries().asSequence().filter { !it.isDirectory }.toList()
            val layout = ModRules.layout(entries.map { it.name }, unwrap = true) ?: throw Unfit()
            entries.forEach { e -> layout[e.name]?.let { path -> z.getInputStream(e).use { copy(it, File(into, path), room) } } }
        }
    }

    private fun seven(archive: File, into: File, room: () -> Boolean) {
        val names = ArrayList<String>()
        try { SevenZ(archive).use { it.files({ path -> names += path; false }) { _, _ -> } } } catch (_: IOException) { throw Unfit() } catch (_: RuntimeException) { throw Unfit() }
        val layout = ModRules.layout(names, unwrap = true) ?: throw Unfit()
        try {
            SevenZ(archive).use { it.files({ path -> path in layout }) { path, data -> copy(data, File(into, layout.getValue(path)), room) } }
        } catch (e: Full) {
            throw e
        } catch (_: IOException) {
            // Packed in a way that isn't known here, or damaged.
            throw Unfit()
        } catch (_: RuntimeException) {
            throw Unfit()
        }
    }

    fun copy(from: InputStream, to: File, room: () -> Boolean) {
        to.parentFile?.mkdirs()
        to.outputStream().use { out ->
            val buffer = ByteArray(1 shl 18)
            var since = CHECK
            while (true) {
                val n = from.read(buffer)
                if (n < 0) break
                since += n
                if (since >= CHECK) { since = 0; if (!room()) throw Full() }
                out.write(buffer, 0, n)
            }
        }
    }

    private const val CHECK = 32L shl 20
    private fun ByteArray.startsWith(vararg bytes: Int) = size >= bytes.size && bytes.indices.all { this[it].toInt() and 0xff == bytes[it] }
    private fun InputStream.readNBytesOrLess(n: Int): ByteArray { val all = ByteArray(n); var at = 0; while (at < n) { val got = read(all, at, n - at); if (got < 0) break; at += got }; return all.copyOf(at) }
}
