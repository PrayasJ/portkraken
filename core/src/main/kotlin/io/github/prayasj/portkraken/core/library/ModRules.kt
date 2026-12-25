package io.github.prayasj.portkraken.core.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A file a mod put in the port's folder: its path there, and how to know it is still the mod's. */
@Serializable
data class ModFile(val path: String, val sha256: String, /** The game had its own: kept, to put it back. */ val replaced: Boolean = false)

/** A mod the player added to a port. Its own copy of the files stays in the app, to turn it on again. */
@Serializable
data class Mod(
    val id: String,
    val name: String,
    /** A subfolder of the port's mod folder, or "". */
    val folder: String = "",
    val on: Boolean = false,
    /** What it put there: only while it is on, or half way to being so. */
    val files: List<ModFile> = emptyList(),
    /** The Steam Workshop item it came from. */
    val workshop: Long? = null,
)

/** Where a mod's files go, and what turning it on or off may touch. */
object ModRules {
    private val json = Json { ignoreUnknownKeys = true }

    /** What systems leave in archives, that no game wants. */
    private fun litter(path: String): Boolean = path.split('/').let { p ->
        "__MACOSX" in p || p.last().lowercase() in setOf(".ds_store", "thumbs.db", "desktop.ini")
    }

    /**
     * Where each of an archive's [entries] goes inside the mod: by entry name. A folder that wraps
     * everything ("MyMod-1.2/...") is dropped when [unwrap]. Unsafe paths make the whole archive
     * unfit: null.
     */
    fun layout(entries: List<String>, unwrap: Boolean): Map<String, String>? {
        val files = entries.filter { !it.endsWith("/") }.map { it to it.replace('\\', '/').removePrefix("./") }.filter { !litter(it.second) }
        if (files.isEmpty() || files.any { SaveBackupRules.safePath(it.second) == null }) return null
        // Two names that are one file on a card, where case doesn't count.
        if (files.map { it.second.lowercase() }.toSet().size != files.size) return null
        val root = wrapper(files.map { it.second }).takeIf { unwrap }.orEmpty()
        return files.associate { (entry, path) -> entry to path.removePrefix(root) }
    }

    /** The folder that holds everything, with its slash; "" when there is none. */
    fun wrapper(paths: List<String>): String {
        val first = paths.firstOrNull()?.substringBefore('/', "").orEmpty()
        return if (first.isNotEmpty() && paths.all { it.startsWith("$first/") }) "$first/" else ""
    }

    /** The mods already on that put a file where one of [paths] would go. */
    fun clashes(paths: Collection<String>, others: List<Mod>): List<Mod> {
        val mine = paths.mapTo(HashSet()) { it.lowercase() }
        return others.filter { mod -> mod.files.any { it.path.lowercase() in mine } }
    }

    /** What to do with a file of a mod that is turned off, [now] being the SHA-256 of what is there. */
    enum class Undo { DELETE, PUT_BACK, LEAVE }

    /** A file that is no longer the mod's (the game was updated or repaired) is left alone. */
    fun undo(file: ModFile, now: String?): Undo = when {
        now == null -> if (file.replaced) Undo.PUT_BACK else Undo.LEAVE
        now != file.sha256 -> Undo.LEAVE
        file.replaced -> Undo.PUT_BACK
        else -> Undo.DELETE
    }

    /** The item a Workshop link or number names. */
    fun workshopId(text: String): Long? {
        val t = text.trim()
        return (if (t.all(Char::isDigit)) t else Regex("""steamcommunity\.com/(?:sharedfiles|workshop)/filedetails/\?(?:.*&)?id=(\d+)""").find(t)?.groupValues?.get(1))
            ?.toLongOrNull()?.takeIf { it > 0 }
    }

    fun encode(mods: List<Mod>): String = json.encodeToString(kotlinx.serialization.builtins.ListSerializer(Mod.serializer()), mods)
    fun decode(text: String): List<Mod> = json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Mod.serializer()), text)
}
