package io.github.prayasj.portkraken.core.library

import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Which games keep saves in their own folder, and where: a compact form of Ludusavi's list, a game a line. */
class PcSaveList private constructor(private val byId: Map<String, List<String>>, private val byName: Map<String, List<String>>) {
    /** The patterns of a game known by one of [ids] ("steam:220"), else by its [title]. */
    fun of(ids: Collection<String>, title: String): List<String> = ids.firstNotNullOfOrNull(byId::get) ?: byName[plain(title)].orEmpty()

    companion object {
        fun parse(lines: Sequence<String>): PcSaveList {
            val ids = HashMap<String, List<String>>()
            val names = HashMap<String, List<String>>()
            for (line in lines) {
                if (line.startsWith("#")) continue
                val parts = line.split('\t')
                if (parts.size < 3) continue
                val patterns = parts.drop(2).filter { it.isNotEmpty() }
                parts[1].split(' ').filter { it.isNotEmpty() }.forEach { ids[it] = patterns }
                plain(parts[0]).takeIf { it.isNotEmpty() }?.let { names.putIfAbsent(it, patterns) }
            }
            return PcSaveList(ids, names)
        }

        private fun plain(title: String) = title.lowercase().filter { it.isLetterOrDigit() }
    }
}

/**
 * All a Windows game keeps of its player, while it doesn't run: what is in the user's folder of its own Windows ([prefix]),
 * which holds nothing of other games, the [patterns] of its own folder [game], and its part of the registry.
 */
class PcSaves(private val prefix: File, private val game: File, patterns: List<String>) {
    /** One copy, as it says of itself. [digest] is the same for the same saves. */
    data class Info(val key: String, val title: String, val time: Long, val digest: String, val files: Int)

    class Damaged : IOException("not a copy of saves")
    class TooBig : IOException("too much for saves")

    private val user = File(prefix, "drive_c/users/steamuser")
    private val hive = File(prefix, "user.reg")
    private val own = patterns.map(::matcher)

    /** The files, by their name in a copy. */
    fun files(): Map<String, File> {
        val found = sortedMapOf<String, File>()
        fun walk(dir: File, path: String, name: String, wanted: (String) -> Boolean, enter: (String) -> Boolean) {
            for (file in dir.listFiles().orEmpty()) {
                val here = path + file.name
                if (Files.isSymbolicLink(file.toPath())) continue
                if (file.isDirectory) { if (enter(here)) walk(file, "$here/", name, wanted, enter) }
                else if (file.isFile && file.length() <= BIGGEST && wanted(here)) found[name + here] = file
            }
        }
        walk(user, "", USER, ::ofUser) { ofUser("$it/") }
        if (own.isNotEmpty()) walk(game, "", GAME, ::ofGame) { true }
        return found
    }

    private fun ofUser(path: String) = !LEFT_OUT.containsMatchIn(path)
    private fun ofGame(path: String) = own.any { it.matches(path) } && !PROGRAM.containsMatchIn(path)

    /** Writes a copy to [out]; null when there is nothing to keep, or the same as in the copy with the digest [last]. */
    fun write(out: () -> OutputStream, key: String, title: String, time: Long, last: String?): Info? {
        val files = files()
        val registry = if (hive.isFile) ownKeys(hive.readText(Charsets.ISO_8859_1)) else ""
        if (files.isEmpty() && registry.isEmpty()) return null
        if (files.values.sumOf(File::length) > MOST) throw TooBig()
        val all = MessageDigest.getInstance("SHA-1")
        files.forEach { (name, file) ->
            all.update("$name\n".toByteArray())
            file.inputStream().use { input -> val b = ByteArray(1 shl 16); while (true) { val n = input.read(b); if (n < 0) break; all.update(b, 0, n) } }
        }
        all.update(withoutTimes(registry).toByteArray(Charsets.ISO_8859_1))
        val info = Info(key, title, time, all.digest().joinToString("") { "%02x".format(it) }, files.size)
        if (info.digest == last) return null
        ZipOutputStream(out().buffered()).use { zip ->
            fun put(name: String, at: Long, write: (OutputStream) -> Unit) { zip.putNextEntry(ZipEntry(name).also { it.time = at }); write(zip); zip.closeEntry() }
            put(INFO, time) { it.write(listOf(FORMAT, key, title.replace('\n', ' '), "$time", info.digest, "${files.size}").joinToString("\n").toByteArray()) }
            if (registry.isNotEmpty()) put(REGISTRY, time) { it.write(registry.toByteArray(Charsets.ISO_8859_1)) }
            files.forEach { (name, file) -> put(name, file.lastModified()) { to -> file.inputStream().use { it.copyTo(to) } } }
        }
        return info
    }

    /** Puts what is in [copy] in its place. Files it doesn't have stay. */
    fun restore(copy: File) {
        read(copy) ?: throw Damaged()
        try {
            ZipFile(copy).use { zip ->
                val entries = zip.entries().toList().filter { !it.isDirectory && it.name != INFO && it.name != REGISTRY }
                if (entries.size > COUNT) throw TooBig()
                // All places are known to be right before anything changes.
                val places = entries.map { entry ->
                    val path = SaveBackupRules.safePath(entry.name) ?: throw Damaged()
                    val file = when {
                        path.startsWith(USER) && ofUser(path.removePrefix(USER)) -> inside(user, path.removePrefix(USER))
                        path.startsWith(GAME) && ofGame(path.removePrefix(GAME)) -> inside(game, path.removePrefix(GAME))
                        // A list that knows more, or something nobody asked for.
                        else -> null
                    }
                    entry to file
                }
                var left = MOST
                for ((entry, file) in places) {
                    if (file == null) continue
                    file.parentFile?.mkdirs()
                    val part = File(file.path + ".pk-new")
                    try {
                        part.outputStream().use { out ->
                            zip.getInputStream(entry).use { input ->
                                val b = ByteArray(1 shl 16)
                                while (true) { val n = input.read(b); if (n < 0) break; left -= n; if (left < 0) throw TooBig(); out.write(b, 0, n) }
                            }
                        }
                        if (!part.renameTo(file)) throw IOException("can't be written")
                    } finally {
                        part.delete()
                    }
                    if (entry.time > 0) file.setLastModified(entry.time)
                }
                val registry = zip.getEntry(REGISTRY)
                if (registry != null && hive.isFile) {
                    val keys = zip.getInputStream(registry).use { input -> input.readNBytesOrLess(REGISTRY_MOST) }.toString(Charsets.ISO_8859_1)
                    val new = withKeys(hive.readText(Charsets.ISO_8859_1), keys)
                    val part = File(hive.path + ".part")
                    part.writeText(new, Charsets.ISO_8859_1)
                    if (!part.renameTo(hive)) { part.delete(); throw IOException("the registry can't be written") }
                }
            }
        } catch (e: java.util.zip.ZipException) {
            throw Damaged()
        }
    }

    /** [path] under [root], whatever its capitals; null when a link would lead out of it. */
    private fun inside(root: File, path: String): File? {
        var at = root
        for (part in path.split('/')) {
            val exact = File(at, part)
            at = if (exact.exists()) exact else at.listFiles()?.firstOrNull { it.name.equals(part, ignoreCase = true) } ?: exact
            if (Files.isSymbolicLink(at.toPath())) return null
        }
        return at.takeIf { !it.isDirectory }
    }

    companion object {
        private const val FORMAT = "portkraken-saves 1"
        private const val INFO = "info.txt"
        private const val REGISTRY = "registry.txt"
        private const val USER = "user/"
        private const val GAME = "game/"
        private const val BIGGEST = 128L shl 20
        private const val MOST = 1L shl 30
        private const val COUNT = 20_000
        private const val REGISTRY_MOST = 8 shl 20

        /** What a user's folder has besides saves and settings. A path that ends with / is a folder. */
        private val LEFT_OUT = Regex(
            "^AppData/Local/(Temp|Microsoft|CrashDumps|D3DSCache|NVIDIA|EpicGamesLauncher|Packages)/|^AppData/Roaming/Microsoft/|^Temp/|^AppData/LocalLow/Microsoft/|" +
                "(^|/)[^/]*(cache|crashes|crashpad|crash ?report[^/]*|webview2?)/|(^|/)logs?/|\\.(log|dmp|tmp|ovt|lnk|pk-new)$|(^|/)(desktop\\.ini|player-prev\\.log)$",
            RegexOption.IGNORE_CASE,
        )
        private val PROGRAM = Regex("\\.(exe|dll|sys|bat|cmd|com|msi|scr|ps1|vbs)$", RegexOption.IGNORE_CASE)

        /** A pattern of the list: * within a name, ** over folders; what is in a folder it names counts too. */
        internal fun matcher(pattern: String): Regex {
            val text = buildString {
                var i = 0
                val p = pattern.trim('/').replace("<storeUserId>", "*").replace(Regex("<[^>]+>"), "*")
                while (i < p.length) when {
                    p.startsWith("**/", i) -> { append("(?:.*/)?"); i += 3 }
                    p.startsWith("**", i) -> { append(".*"); i += 2 }
                    p[i] == '*' -> { append("[^/]*"); i++ }
                    p[i] == '?' -> { append("[^/]"); i++ }
                    else -> append(Regex.escape(p[i++].toString()))
                }
            }
            return Regex("$text(?:/.*)?", RegexOption.IGNORE_CASE)
        }

        /** What [copy] says of itself; null when it isn't one. */
        fun read(copy: File): Info? = try {
            ZipFile(copy).use { zip ->
                val lines = zip.getEntry(INFO)?.takeIf { it.size in 0..4096 }?.let { zip.getInputStream(it).use { input -> input.readNBytesOrLess(4096) } }?.toString(Charsets.UTF_8)?.split('\n')
                if (lines == null || lines.size < 6 || lines[0] != FORMAT) null
                else Info(lines[1], lines[2], lines[3].toLongOrNull() ?: 0, lines[4], lines[5].toIntOrNull() ?: 0)
            }
        } catch (_: IOException) {
            null
        }

        private fun java.io.InputStream.readNBytesOrLess(most: Int): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            val b = ByteArray(1 shl 14)
            while (true) { val n = read(b); if (n < 0) break; if (out.size() + n > most) throw TooBig(); out.write(b, 0, n) }
            return out.toByteArray()
        }

        private val NOT_OWN = setOf("microsoft", "wine", "classes", "policies", "wow6432node", "khronos", "valve", "epic games", "gog.com", "odbc", "clients", "netscape")

        /** The path of a registry file's section whose first line is [line]; null for what isn't a game's. */
        private fun ownKey(line: String): String? {
            if (!line.startsWith("[")) return null
            val path = line.substring(1, line.lastIndexOf(']').coerceAtLeast(1)).lowercase()
            val parts = path.split("\\\\")
            return path.takeIf { parts.size >= 2 && parts[0] == "software" && parts[1] !in NOT_OWN }
        }

        private fun sections(text: String): List<List<String>> {
            val all = ArrayList<MutableList<String>>()
            for (line in text.lineSequence()) if (line.startsWith("[") || all.isEmpty()) all += mutableListOf(line) else all.last() += line
            return all
        }

        /** The sections of one of Wine's registry files that games wrote. */
        fun ownKeys(text: String): String = sections(text).filter { ownKey(it.first()) != null }
            .joinToString("") { s -> s.dropLastWhile(String::isBlank).joinToString("\n") + "\n\n" }

        /** [text] with the sections of [keys] in the place of its own ones. */
        fun withKeys(text: String, keys: String): String {
            val new = sections(keys).filter { ownKey(it.first()) != null }
            if (new.isEmpty()) return text
            val names = new.mapNotNullTo(HashSet()) { ownKey(it.first()) }
            val kept = sections(text).filter { ownKey(it.first()) !in names }
            return (kept + new).joinToString("\n\n", postfix = "\n") { s -> s.dropLastWhile(String::isBlank).joinToString("\n") }
        }

        /** When a key was written says nothing about what is in it. */
        private fun withoutTimes(text: String) = text.lineSequence().filter { !it.startsWith("#time=") }.joinToString("\n") { if (it.startsWith("[")) it.substringBeforeLast(']') else it }
    }
}
