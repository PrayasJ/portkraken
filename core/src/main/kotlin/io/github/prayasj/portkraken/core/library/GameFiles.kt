package io.github.prayasj.portkraken.core.library

import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** A game's folder as the player browses it. Paths are relative to [root], "" for the folder itself, and never lead out of it. */
class GameFiles(private val root: File) {
    data class Entry(val name: String, val path: String, val folder: Boolean, val size: Long)

    /** The file at [path]; null where the path, or a link on its way, leads out of the game's folder. */
    fun file(path: String): File? {
        if (path.isEmpty()) return root
        if (SaveBackupRules.safePath(path) == null) return null
        val file = File(root, path)
        return file.takeIf { it.canonicalFile.startsWith(root.canonicalFile) }
    }

    /** What is in the folder at [path], folders first, each by name. */
    fun list(path: String): List<Entry> = file(path)?.listFiles().orEmpty()
        // PortKraken's own notes in the folder are not the game's.
        .filterNot { it.name.startsWith(".portkraken") }
        .map { Entry(it.name, join(path, it.name), it.isDirectory, if (it.isFile) it.length() else 0L) }
        .sortedWith(compareBy<Entry> { !it.folder }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })

    fun newFolder(path: String, name: String): Boolean = named(path, name)?.mkdir() == true

    /** Nothing is written over: false when [name] is taken. */
    fun rename(path: String, name: String): Boolean {
        val from = file(path)?.takeIf { path.isNotEmpty() } ?: return false
        val to = named(path.substringBeforeLast('/', ""), name) ?: return false
        // A change of case only is the same file to a card that ignores case.
        if (to.exists() && !from.name.equals(name, ignoreCase = true)) return false
        return from.renameTo(to)
    }

    /** Deletes the file or folder at [path]; never the game's folder itself. */
    fun delete(path: String): Boolean = path.isNotEmpty() && file(path)?.deleteRecursively() == true

    /** The file that [name] would be in the folder at [path]; null for a name that isn't one. */
    fun named(path: String, name: String): File? =
        if (name.isBlank() || '/' in name || SaveBackupRules.safePath(name) == null) null else file(join(path, name))

    /** The files under [from] that would replace one of the folder at [path], by their place in it. */
    fun clashes(from: File, path: String): List<String> = under(from).filter { file(join(path, it))?.exists() == true }

    /** Moves the files under [from] into the folder at [path], over what is there; its empty folders are made too. */
    fun merge(from: File, path: String) {
        from.walkTopDown().filter { it.isDirectory && it != from }.forEach { dir ->
            val to = file(join(path, dir.relativeTo(from).invariantSeparatorsPath)) ?: throw IOException("outside the game's folder")
            if (!to.isDirectory && !to.mkdirs()) throw IOException("a file is there: ${to.name}")
        }
        under(from).forEach { name ->
            val to = file(join(path, name)) ?: throw IOException("outside the game's folder")
            if (to.isDirectory) throw IOException("a folder is there: $name")
            to.parentFile?.mkdirs()
            val source = File(from, name)
            // Across cards a file can't be moved, only copied.
            if (!source.renameTo(to)) source.copyTo(to, overwrite = true)
        }
    }

    private fun under(from: File) = from.walkTopDown().filter(File::isFile).map { it.relativeTo(from).invariantSeparatorsPath }.sorted().toList()
    private fun join(path: String, name: String) = if (path.isEmpty()) name else "$path/$name"

    /** A text file's words, and what it takes to write them back as they were. */
    class Text(val words: String, private val charset: Charset, private val mark: ByteArray) {
        fun bytes(changed: String): ByteArray = mark + changed.toByteArray(charset)
    }

    companion object {
        /** The largest file that is opened as text. */
        const val TEXT_LIMIT = 256L shl 10

        /**
         * Whether [bytes], the whole of a file, are text, whatever it is called: marked as UTF-16, or without the zero
         * bytes and other control characters that programs' data has.
         */
        fun isText(bytes: ByteArray): Boolean {
            if (bytes.size >= 2 && (bytes[0] == 0xff.toByte() && bytes[1] == 0xfe.toByte() || bytes[0] == 0xfe.toByte() && bytes[1] == 0xff.toByte())) return true
            // Tab, line and page breaks, and the end-of-file mark some DOS programs still write.
            return bytes.none { it >= 0 && it < 32 && it.toInt() !in listOf(9, 10, 12, 13, 26) }
        }

        /** Reads [bytes] as text: by its mark, else as UTF-8, else as one byte a letter, which keeps every byte. */
        fun read(bytes: ByteArray): Text {
            fun marked(vararg mark: Int) = bytes.size >= mark.size && mark.indices.all { bytes[it] == mark[it].toByte() }
            val (charset, skip) = when {
                marked(0xef, 0xbb, 0xbf) -> Charsets.UTF_8 to 3
                marked(0xff, 0xfe) -> Charsets.UTF_16LE to 2
                marked(0xfe, 0xff) -> Charsets.UTF_16BE to 2
                else -> try {
                    Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes))
                    Charsets.UTF_8 to 0
                } catch (_: CharacterCodingException) {
                    Charsets.ISO_8859_1 to 0
                }
            }
            return Text(String(bytes, skip, bytes.size - skip, charset), charset, bytes.copyOf(skip))
        }
    }
}
