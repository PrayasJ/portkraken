package io.github.prayasj.portkraken.core.library

import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A mod of a PC game. Its files are [PcMods]'s own copy; [folder] is where in the game they go, "" for the game's own folder. */
@Serializable
data class PcMod(val id: String, val name: String, val folder: String = "", val on: Boolean = false)

/** A file of a mod in the game's folder, as it was put there. */
@Serializable
private data class Placed(val path: String, val mod: String, val sha: String, val size: Long, val time: Long, /** The game had its own: it is kept. */ val kept: Boolean)

@Serializable
private data class ModBook(val mods: List<PcMod> = emptyList(), val placed: List<Placed> = emptyList())

/**
 * The mods of one PC game in [game]. What is in the game's folder always follows from the clean game and the mods that are
 * on, in their order: where two have the same file, the later one's is used. [store] holds the mods and every file of the
 * game that one replaces, so with all of them off the game is as it was.
 */
class PcMods(private val game: File, private val store: File) {
    private val file = File(store, "mods.json")
    private val kept = File(store, "kept")
    private var book = try {
        if (file.isFile) json.decodeFromString(ModBook.serializer(), file.readText()) else ModBook()
    } catch (_: SerializationException) { ModBook() }
    val mods: List<PcMod> get() = book.mods

    /** Where [mod]'s files are, by the mod itself. */
    fun files(mod: String): File = File(File(store, mod), "files")

    fun paths(mod: String): List<String> = files(mod).let { base -> base.walkTopDown().filter(File::isFile).map { it.relativeTo(base).invariantSeparatorsPath }.sorted().toList() }

    /** Adds a mod whose [files] are in place; it is off. */
    fun add(mod: PcMod) = save(book.copy(mods = book.mods + mod.copy(on = false)))

    /** Changes a mod, or the order: the same mods, as they should be now. */
    fun set(mods: List<PcMod>) {
        if (mods.map { it.id }.toSet() != book.mods.map { it.id }.toSet()) throw IllegalArgumentException("other mods")
        mods.forEach { if (it.folder.isNotEmpty() && SaveBackupRules.safePath(it.folder) == null) throw IllegalArgumentException("folder") }
        save(book.copy(mods = mods))
        apply()
    }

    fun remove(id: String) {
        save(book.copy(mods = book.mods.filter { it.id != id }))
        apply()
        File(store, id).deleteRecursively()
    }

    /** The files that more than one mod that is on has: by path, the names of the mods, the one in use last. */
    fun shared(): Map<String, List<String>> {
        val names = LinkedHashMap<String, MutableList<String>>()
        book.mods.filter { it.on }.forEach { mod -> paths(mod.id).forEach { names.getOrPut(at(mod, it).lowercase()) { ArrayList() } += mod.name } }
        return names.filterValues { it.size > 1 }
    }

    /** Whether the game's folder is still as [apply] left it: an update or a repair of the game may have taken files back. */
    fun fresh(): Boolean = book.placed.all { p -> File(game, p.path).let { it.length() == p.size && it.lastModified() == p.time } } &&
        wanted().let { want -> want.size == book.placed.size && book.placed.all { want[it.path.lowercase()]?.first == it.mod } }

    /** Puts the game's folder in the state that the mods ask for. */
    fun apply() {
        val want = wanted()
        // First out with what no longer belongs, the game's own files back in their place.
        for (p in book.placed) {
            val here = File(game, p.path)
            val ours = here.isFile && here.length() == p.size && sha(here) == p.sha
            if (ours && want[p.path.lowercase()]?.let { (mod, from) -> mod == p.mod && from.length() == p.size && sha(from) == p.sha } == true) {
                if (here.lastModified() != p.time) save(book.copy(placed = book.placed.map { if (it == p) p.copy(time = here.lastModified()) else it }))
                continue
            }
            val original = File(kept, p.path)
            // Not the mod's any more: the game was updated, and that file is the right one.
            if (ours || !here.exists()) {
                if (p.kept && original.isFile) move(original, here) else if (ours) { delete(here); empty(here.parentFile) }
            }
            original.delete()
            save(book.copy(placed = book.placed - p))
        }
        for ((key, from) in want) {
            if (book.placed.any { it.path.lowercase() == key }) continue
            val (mod, source) = from
            val here = find(game, from.third)
            val path = here.relativeTo(game).invariantSeparatorsPath
            val had = here.isFile
            if (here.isDirectory) throw IOException("a folder is there")
            if (had) copy(here, File(kept, path))
            val temp = File(here.parentFile!!.apply { mkdirs() }, "${here.name}$NEW")
            copy(source, temp)
            // Noted before it is there: if it stops in between, what is found isn't the mod's and stays.
            save(book.copy(placed = book.placed + Placed(path, mod, sha(temp), temp.length(), temp.lastModified(), had)))
            move(temp, here)
        }
        if (book.placed.isEmpty()) kept.deleteRecursively()
    }

    /** By the path in lower case, as Windows sees it: the mod, its file, and the path as the mod spells it. */
    private fun wanted(): Map<String, Triple<String, File, String>> {
        val all = LinkedHashMap<String, Triple<String, File, String>>()
        for (mod in book.mods) if (mod.on) paths(mod.id).forEach { path -> at(mod, path).let { all[it.lowercase()] = Triple(mod.id, File(files(mod.id), path), it) } }
        return all
    }

    private fun at(mod: PcMod, path: String) = if (mod.folder.isEmpty()) path else "${mod.folder.trim('/')}/$path"

    private fun save(next: ModBook) {
        store.mkdirs()
        val temp = File(store, "mods.new")
        temp.writeText(json.encodeToString(ModBook.serializer(), next))
        move(temp, file)
        book = next
    }

    private fun copy(from: File, to: File) {
        to.parentFile?.mkdirs()
        try {
            from.copyTo(to, overwrite = true)
        } catch (e: IOException) {
            to.delete()
            throw e
        }
    }

    private fun move(from: File, to: File) { to.parentFile?.mkdirs(); Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING) }
    private fun delete(file: File) { if (!file.delete() && file.exists()) throw IOException("in use") }

    /** Folders that only a mod had. */
    private fun empty(from: File?) {
        var dir = from
        while (dir != null && dir != game && dir.startsWith(game) && dir.list()?.isEmpty() == true) { dir.delete(); dir = dir.parentFile }
    }

    private fun sha(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input -> val buffer = ByteArray(1 shl 18); while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        private const val NEW = ".pk-new"

        /** The file at [path] in [root] the way Windows finds it: folders and files that are there keep their own spelling. */
        fun find(root: File, path: String): File = path.split('/').fold(root) { dir, name ->
            File(dir, name).takeIf { it.exists() } ?: dir.list()?.firstOrNull { it.equals(name, ignoreCase = true) }?.let { File(dir, it) } ?: File(dir, name)
        }

        /** Where in the game a mod with [paths] most likely belongs: the likeliest first, "" being the game's own folder. */
        fun places(game: File, paths: List<String>): List<String> {
            val dirs = game.walkTopDown().maxDepth(5).filter { it.isDirectory }.map { it.relativeTo(game).invariantSeparatorsPath }.take(5000).toList()
            // Unreal Engine loads paks from a folder of that name, in the order of their names.
            if (paths.isNotEmpty() && paths.all { it.substringAfterLast('.').lowercase() in setOf("pak", "utoc", "ucas", "sig") && '/' !in it }) {
                dirs.firstOrNull { it.endsWith("Content/Paks", ignoreCase = true) && !it.startsWith("Engine/", ignoreCase = true) }?.let { return listOf("$it/~mods", it, "") }
            }
            val tops = paths.filter { '/' in it }.map { it.substringBefore('/').lowercase() }.toSet()
            val loose = paths.filter { '/' !in it }.map { it.lowercase() }.toSet()
            val scored = dirs.associateWith { dir ->
                val names = File(game, dir).list().orEmpty().mapTo(HashSet()) { it.lowercase() }
                tops.count { it in names } * 3 + loose.count { it in names } * 2
            }
            val best = scored.filterValues { it > 0 }.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.count { c -> c == '/' } }).map { it.key }
            // A mod whose own folder has the name of the one it goes into.
            return (best.take(4) + "").distinct()
        }

        private val LOADERS = setOf("ddraw", "winhttp", "version", "winmm", "dinput8", "dinput", "dsound", "xinput1_3", "xinput1_4", "xinput9_1_0", "wininet", "wsock32", "msimg32", "d3dcompiler_47", "bink2w64", "dbghelp", "msvfw32", "powrprof", "userenv", "iphlpapi", "dwmapi", "msacm32")

        /** The libraries of [paths] that stand in for one of Windows' own beside the program, which Wine would use instead. */
        fun standIns(paths: Collection<String>): List<String> = paths.filter { it.endsWith(".dll", ignoreCase = true) }
            .map { it.substringAfterLast('/').lowercase().removeSuffix(".dll") }.filter { it in LOADERS }.distinct().sorted()

        /**
         * The libraries beside a program, in [folder], that are taken before Wine's own even when no mod of ours put
         * them there. A game brings a `ddraw.dll` to draw with it, as copies with Verok's wrapper already in them do.
         * A copy that comes with a mod loader (BepInEx, MelonLoader, UE4SS, ASI plugins) is loaded through one of
         * [LOADER_LIBRARIES], which Wine would otherwise answer with its own, and the mods never start.
         */
        fun brought(folder: File): List<String> {
            // Unreal's program that starts is often only a door to the one further in.
            val folders = listOf(folder) + folder.listFiles().orEmpty().filter { it.isDirectory && !it.name.equals("Engine", true) }
                .map { find(it, "Binaries/Win64") }.filter { it.list()?.any { name -> name.endsWith(".exe", true) } == true }
            return folders.flatMap { here ->
                val names = here.list().orEmpty().toList()
                val all = standIns(names)
                all.filter { it == "ddraw" || it in LOADER_LIBRARIES && loads(here, names) }
            }.distinct().sorted()
        }

        /** Whether what is in [folder] shows a mod loader. */
        private fun loads(folder: File, names: List<String>): Boolean {
            if (names.any { it.lowercase() in LOADER_MARKS }) return true
            if (find(folder, "ue4ss/UE4SS.dll").isFile) return true
            val plugins = names + names.filter { it.lowercase() in PLUGIN_FOLDERS }.flatMap { File(folder, it).list().orEmpty().toList() }
            return plugins.any { it.endsWith(".asi", true) }
        }

        private val LOADER_MARKS = setOf("doorstop_config.ini", "melonloader", "ue4ss.dll")
        private val PLUGIN_FOLDERS = setOf("scripts", "plugins", "update")
        private val LOADER_LIBRARIES = setOf("winhttp", "version", "winmm", "dinput8", "dinput", "dsound", "wininet", "msvfw32", "msacm32", "dwmapi")
    }

    /** Those of the mods that are on. */
    fun standIns(): List<String> = standIns(book.placed.map { it.path })
}
