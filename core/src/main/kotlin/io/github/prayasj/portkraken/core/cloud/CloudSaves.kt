package io.github.prayasj.portkraken.core.cloud

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** Where a game keeps files that Steam Cloud takes along, as its record on Steam says. */
data class CloudRule(val root: String, val path: String, val pattern: String, val recursive: Boolean)

/** A file of a game in a store's cloud. [name] is the store's whole name for it, on Steam "%WinMyDocuments%Game/save.dat". [time] is in milliseconds. */
data class CloudFile(val name: String, val sha1: String, val size: Long, val time: Long)

/** Where a store's cloud files belong on this device. */
interface CloudPlaces {
    /** The place of a cloud file here; null for one that has none. */
    fun file(name: String): File?

    /** The files here that go to the cloud, by the names they have there; null when the store doesn't say which. */
    fun here(): Map<String, File>?
}

/** Finding files the way Windows does, and never outside of a folder. */
internal object CloudFolders {
    /** The parts of [path]; null when it leads elsewhere. */
    fun parts(path: String): List<String>? =
        path.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }.takeIf { all -> all.none { it == ".." || ':' in it || '\u0000' in it } }

    /** Windows doesn't mind the case of a name: what is there already keeps its own. */
    fun walk(root: File, parts: List<String>): File = parts.fold(root) { at, part ->
        File(at, part).takeIf { it.exists() } ?: at.list()?.firstOrNull { it.equals(part, true) }?.let { File(at, it) } ?: File(at, part)
    }

    fun stays(root: File, file: File) = try { file.canonicalFile.toPath().startsWith(root.canonicalFile.toPath()) } catch (_: IOException) { false }

    fun inside(root: File, path: String): File? = parts(path)?.takeIf { it.isNotEmpty() }?.let { walk(root, it) }?.takeIf { stays(root, it) }

    fun pattern(text: String) = Regex(text.map { when (it) { '*' -> ".*"; '?' -> "."; else -> Regex.escape("$it") } }.joinToString(""), RegexOption.IGNORE_CASE)

    const val DEEP = 12
    const val MANY = 2000
}

/** The folders that Steam's names stand for, in the Windows folder with [user] as the player's, and the game's own [install]. */
class SteamPlaces(private val install: File, private val user: File, private val steamId: Long, private val account: Long, private val rules: List<CloudRule>) : CloudPlaces {
    private fun root(name: String): File? = when (name.lowercase()) {
        "gameinstall" -> install
        "winmydocuments" -> File(user, "Documents")
        "winappdatalocal" -> File(user, "AppData/Local")
        "winappdatalocallow" -> File(user, "AppData/LocalLow")
        "winappdataroaming" -> File(user, "AppData/Roaming")
        "winsavedgames" -> File(user, "Saved Games")
        "windowshome" -> user
        "winprogramdata" -> File(user.parentFile.parentFile, "ProgramData")
        else -> null
    }

    /** Null also for a file that only Steam itself keeps. */
    override fun file(name: String): File? {
        if (!name.startsWith('%')) return null
        val end = name.indexOf('%', 1)
        if (end < 0) return null
        return CloudFolders.inside(root(name.substring(1, end)) ?: return null, name.substring(end + 1))
    }

    override fun here(): Map<String, File>? {
        if (rules.isEmpty()) return null
        val found = LinkedHashMap<String, File>()
        for (rule in rules) {
            val root = root(rule.root) ?: continue
            val path = CloudFolders.parts(filled(rule.path)) ?: continue
            val dir = CloudFolders.walk(root, path)
            if (!dir.isDirectory || !CloudFolders.stays(root, dir)) continue
            val pattern = CloudFolders.pattern(filled(rule.pattern).ifEmpty { "*" }.substringAfterLast('/'))
            val start = "%${rule.root}%" + path.joinToString("") { "$it/" }
            dir.walkTopDown().maxDepth(if (rule.recursive) CloudFolders.DEEP else 1).filter { it.isFile && pattern.matches(it.name) && CloudFolders.stays(root, it) }
                .take(CloudFolders.MANY + 1).forEach { found.putIfAbsent(start + it.relativeTo(dir).invariantSeparatorsPath, it) }
            if (found.size > CloudFolders.MANY) throw IOException("too many files")
        }
        return found
    }

    private fun filled(text: String) = text.replace("{64BitSteamID}", "$steamId", true).replace("{Steam3AccountID}", "$account", true)
}

/** What there is to do between a game's saves here and in the cloud. Nothing is ever deleted on either side. */
data class CloudPlan(
    /** Cloud files that are missing or different here, with their places. */
    val get: Map<CloudFile, File>,
    /** Files that are missing or different in the cloud, by the name they have there. */
    val send: Map<String, File>,
    val state: State,
) {
    enum class State {
        /** Neither side has any. */
        NOTHING,
        SAME, CLOUD_NEWER, HERE_NEWER,
        /** Both sides changed, or they differ and never met: only the player can tell which is right. */
        BOTH,
        /** The store alone gives and takes this game's files. */
        STORE_ONLY,
    }

    companion object {
        /**
         * [met] is what each file was when both sides were the same the last time, by the cloud's name in lower case.
         * [removed] says of a file that isn't here whether it was taken away, rather than never brought here. One the cloud
         * still has as it was is then left alone, so that a save a game deletes doesn't come back.
         */
        fun of(cloud: List<CloudFile>, places: CloudPlaces, met: Map<String, String>, removed: (File) -> Boolean = { false }): CloudPlan {
            val here = places.here()?.filterValues { !it.name.startsWith(".portkraken-") }
            val there = cloud.mapNotNull { one -> places.file(one.name)?.let { one to it } }
            if (cloud.isEmpty() && here == null) return CloudPlan(emptyMap(), emptyMap(), State.NOTHING)
            if (there.isEmpty() && cloud.isNotEmpty()) return CloudPlan(emptyMap(), emptyMap(), State.STORE_ONLY)
            val get = LinkedHashMap<CloudFile, File>()
            val send = LinkedHashMap<String, File>()
            var cloudNew = false
            var hereNew = false
            for ((one, file) in there) {
                val old = met[one.name.lowercase()]
                val now = if (file.isFile) sha1(file) else null
                if (now == one.sha1) continue
                if (now == null && one.sha1 == old && removed(file)) continue
                get[one] = file
                if (now != null) send[one.name] = file
                // A file that is gone here is fetched again rather than missed.
                if (now == null || one.sha1 != old) cloudNew = true
                if (now != null && now != old) hereNew = true
            }
            val known = there.map { it.second.path.lowercase() }.toSet()
            for ((name, file) in here.orEmpty()) if (file.path.lowercase() !in known) {
                send[name] = file
                hereNew = true
            }
            val state = when {
                cloudNew && hereNew -> State.BOTH
                cloudNew -> State.CLOUD_NEWER
                hereNew -> State.HERE_NEWER
                there.isEmpty() -> State.NOTHING
                else -> State.SAME
            }
            return CloudPlan(get, send, state)
        }

        /** Steam's whole name of a file, from the start that several share and the rest. */
        fun name(start: String, rest: String) = if (start.isEmpty() || start.endsWith('/') || start.endsWith('%')) start + rest else "$start/$rest"

        fun sha1(file: File): String = file.inputStream().use { input ->
            val digest = MessageDigest.getInstance("SHA-1")
            val buffer = ByteArray(1 shl 16)
            while (true) digest.update(buffer, 0, input.read(buffer).takeIf { it >= 0 } ?: break)
            hex(digest.digest())
        }

        fun sha1(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-1").digest(bytes))
        fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }
    }
}
