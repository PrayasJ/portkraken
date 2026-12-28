package io.github.prayasj.portkraken.core.library

import java.io.File
import java.io.IOException
import java.nio.file.Files

/**
 * Moves a game's folder to another disk and back. Its [name] in [root] stays what everything else uses: while the game is
 * elsewhere, a link has its place. The old folder goes only once every file is in the new one, whole.
 */
class FolderMove(private val root: File) {
    class Stopped : IOException("stopped")

    /** Where the folder called [name] really is, when that is another disk. */
    fun away(name: String): File? = File(root, name).toPath().let { if (Files.isSymbolicLink(it)) Files.readSymbolicLink(it).toFile() else null }

    /** To [disk]. [told] hears how many bytes are there, and stops it with false. */
    fun out(name: String, disk: File, told: (Long) -> Boolean) {
        val here = File(root, name)
        if (away(name) != null) throw IOException("already moved")
        val there = File(disk, name)
        copy(here, there, told)
        val old = File(root, "$OLD$name")
        if (!here.renameTo(old)) { there.deleteRecursively(); throw IOException("in use") }
        try {
            Files.createSymbolicLink(here.toPath(), there.toPath())
        } catch (e: IOException) {
            old.renameTo(here)
            there.deleteRecursively()
            throw e
        }
        old.deleteRecursively()
    }

    /** Back to where it was. */
    fun back(name: String, told: (Long) -> Boolean) {
        val there = away(name) ?: throw IOException("not moved")
        val here = File(root, name)
        val new = File(root, "$NEW$name")
        copy(there, new, told)
        Files.delete(here.toPath())
        if (!new.renameTo(here)) {
            Files.createSymbolicLink(here.toPath(), there.toPath())
            new.deleteRecursively()
            throw IOException("in use")
        }
        there.deleteRecursively()
    }

    /** Deletes the folder, wherever it is. */
    fun delete(name: String) {
        val here = File(root, name)
        val there = away(name) ?: return Unit.also { here.deleteRecursively() }
        there.deleteRecursively()
        Files.deleteIfExists(here.toPath())
    }

    /** Puts right what a move that was cut off left behind. */
    fun tidy() {
        root.listFiles().orEmpty().forEach { left ->
            if (left.name.startsWith(NEW)) left.deleteRecursively()
            if (left.name.startsWith(OLD)) {
                val here = File(root, left.name.removePrefix(OLD))
                if (here.exists() || Files.isSymbolicLink(here.toPath())) left.deleteRecursively() else left.renameTo(here)
            }
        }
    }

    private fun copy(from: File, to: File, told: (Long) -> Boolean) {
        // Left by a move that was cut off: nothing leads to it.
        to.deleteRecursively()
        var done = 0L
        try {
            val buffer = ByteArray(1 shl 20)
            from.walkTopDown().onFail { _, e -> throw e }.forEach { file ->
                val new = if (file == from) to else File(to, file.relativeTo(from).path)
                if (file.isDirectory) {
                    if (!new.isDirectory && !new.mkdirs()) throw IOException("no folder")
                    return@forEach
                }
                file.inputStream().use { input ->
                    new.outputStream().use { out ->
                        while (true) {
                            if (!told(done)) throw Stopped()
                            val n = input.read(buffer)
                            if (n < 0) break
                            out.write(buffer, 0, n)
                            done += n
                        }
                        out.fd.sync()
                    }
                }
                if (new.length() != file.length()) throw IOException("not whole")
                new.setLastModified(file.lastModified())
            }
        } catch (e: IOException) {
            to.deleteRecursively()
            throw e
        }
    }

    private companion object {
        const val OLD = ".moved-"
        const val NEW = ".moving-"
    }
}
