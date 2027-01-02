package io.github.prayasj.portkraken.wand

import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.MutableStateFlow
import android.content.Context
import android.util.Log
import io.github.prayasj.portkraken.core.library.Helpers
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.ProgramBuild
import io.github.prayasj.portkraken.core.library.ProgramSignature
import io.github.prayasj.portkraken.core.library.RemoteZip
import io.github.prayasj.portkraken.core.wand.WandAnswers.Refusal
import io.github.prayasj.portkraken.core.wand.WandCatalog
import io.github.prayasj.portkraken.core.wand.WandGame
import io.github.prayasj.portkraken.core.wand.TrainerStep
import io.github.prayasj.portkraken.core.wand.WandTrainer
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.data.Http
import io.github.prayasj.portkraken.sources.PcGame
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * Which games Wand has a trainer for, and what those trainers do. The list of games is public and fetched once a day at
 * most, when a game's page is opened; a trainer only when the player asks for it, with their own account.
 */
class WandTrainers(private val app: PortKrakenApplication) {
    private val dir = File(app.noBackupFilesDir, "wand-trainers")
    private val list = File(dir, "games.json")
    private val mutex = Mutex()
    @Volatile private var catalog: WandCatalog? = null
    @Volatile private var tried = 0L

    // The trainers the player picked from the list, by game.
    private val picks = app.getSharedPreferences("wand-picks", Context.MODE_PRIVATE)
    private val _chosen = MutableStateFlow(picks.all.mapNotNull { (key, id) -> (id as? String)?.let { key to it } }.toMap())
    val chosen: StateFlow<Map<String, String>> = _chosen.asStateFlow()

    /** Has [game] use the trainer [id], whatever is found for it by itself; null to go back to that. */
    fun choose(game: PcGame, id: String?) {
        picks.edit().apply { if (id == null) remove(game.key) else putString(game.key, id) }.apply()
        _chosen.value = if (id == null) _chosen.value - game.key else _chosen.value + (game.key to id)
    }

    /** Whether a trainer has no place in [game]. */
    suspend fun barred(game: PcGame): Boolean = withContext(Dispatchers.IO) { app.windowsGames.guarded(game) || protects(game) }

    suspend fun search(query: String): List<WandGame> = withContext(Dispatchers.IO) { catalog().search(query) }

    /** The trainer for [game], or null: none, not known now, or a game with an anti-cheat, which a trainer has no place in. */
    suspend fun find(game: PcGame): WandGame? = withContext(Dispatchers.IO) {
        if (app.windowsGames.guarded(game) || protects(game)) return@withContext null
        val known = catalog()
        _chosen.value[game.key]?.let(known::byId)?.let { return@withContext it }
        val (store, id) = match(known, game) ?: return@withContext null
        // The build decides between two trainers of one game.
        val first = known.find(store, id) ?: return@withContext null
        known.find(store, id, build(game, first)) ?: first
    }

    /**
     * Under which store's number Wand lists [game]: its own store's, else GOG's or Steam's for the same game. One brought
     * by hand has no store, and few games are listed under more than Steam's.
     */
    private suspend fun match(known: WandCatalog, game: PcGame): Pair<String, String>? {
        if (game.source != FileSource.OWN && known.find(game.source.id, game.id) != null) return game.source.id to game.id
        if (game.source == FileSource.OWN && app.gameInfos.choice(game) == 0) {
            val gog = app.gameInfos.clues(game).gog
            if (gog.isNotEmpty() && known.find(FileSource.GOG.id, gog) != null) return FileSource.GOG.id to gog
        }
        val steam = app.gameInfos.steamNumber(game).takeIf { it != 0 } ?: return null
        // Asked again: the number may show that it has an anti-cheat.
        if (app.windowsGames.guarded(game, steam)) return null
        return (FileSource.STEAM.id to steam.toString()).takeIf { known.find(it.first, it.second) != null }
    }

    /** A copy brought by hand is known by its name only as well as that goes: an anti-cheat beside it says enough. */
    private fun protects(game: PcGame): Boolean {
        if (game.source != FileSource.OWN) return false
        val dir = app.windowsGames.games.value[game.key]?.dir ?: return false
        return dir.walkTopDown().maxDepth(4).any { it.isDirectory && ANTI_CHEAT.matches(it.name) }
    }

    /** What the trainer [of] a [game] does. Throws [WandException]. */
    suspend fun trainer(game: PcGame, of: WandGame): WandTrainer = withContext(Dispatchers.IO) {
        val build = build(game, of)
        // The id was checked when the list was read.
        val file = File(dir, "${of.id}.json")
        val stamp = "${of.updated} $build"
        kept(file, stamp)?.let { return@withContext it }
        val body = app.wand.get(WandTrainer.path(of, build))
        val trainer = WandTrainer.parse(body) ?: throw WandException(Refusal.FAILED)
        write(file, "$stamp\n$body")
        trainer
    }

    /** Why a game starts without its cheats. */
    enum class No { SIGNED_OUT, OFFLINE, NONE, KIND, FAILED }
    class Prepared(val starter: File?, val no: No? = null)

    /**
     * Has everything ready for [game] to start with its cheats: Wand's own files, fetched from Wand when they aren't here
     * and only used when Wand signed them, and the trainer. [beside] is a program that starts the game in its turn.
     */
    suspend fun prepare(game: PcGame, exe: File, beside: File?): Prepared = withContext(Dispatchers.IO) {
        val of = find(game) ?: return@withContext Prepared(null, No.NONE)
        val trainer = try {
            trainer(game, of)
        } catch (e: WandException) {
            return@withContext Prepared(null, when (e.reason) { Refusal.SIGNED_OUT -> No.SIGNED_OUT; Refusal.UNREACHABLE -> No.OFFLINE; Refusal.NOT_FOUND -> No.NONE; else -> No.FAILED })
        }
        // A trainer the player picked may name a program this copy calls something else: then the one that is started.
        val picked = _chosen.value[game.key] == of.id
        val program = program(game, of) ?: exe.takeIf { picked }
        // For a game made with Unity, Wand may name a .NET library, which tells its versions apart but is built for any machine: the program says what runs.
        val runs = if (program?.extension.equals("dll", ignoreCase = true)) exe else program
        if (!trainer.runs || program == null || runs == null || !ProgramBuild.isX64(runs)) return@withContext Prepared(null, No.KIND)
        val to = place(app)
        try {
            to.mkdirs()
            service(to)
            val dll = "${trainer.file!!.sha256.take(16)}.dll"
            fetch(trainer.file!!, File(to, dll))
            to.listFiles { f -> f.name.endsWith(".dll") && f.name !in setOf(dll, SERVICE, PLUGIN, ASSEMBLER) }.orEmpty().forEach(File::delete)
            for (program in listOf(Helpers.Program.STARTER, Helpers.Program.LINK)) app.helpers.get(program).copyTo(File(to, program.file), overwrite = true)
            File(dir, "${of.id}.json").readText().let { File(to, TRAINER).writeText(it.substringAfter('\n')) }
            File(to, START).writeText("${ProgramBuild.of(program)}\n$dll\n")
            val name = (if (picked && program(game, of) == null) "" else trainer.program).ifEmpty { runs.name }.filter { it.code in 32..126 }
            File(to, "starter.cfg").writeText("$name\n$SECONDS\n${beside?.relativeTo(to)?.path?.replace('/', '\\').orEmpty()}\n")
            Prepared(File(to, STARTER))
        } catch (e: IOException) {
            Log.w("WandTrainers", "the trainer isn't ready", e)
            Prepared(null, if (e is Untrusted) No.FAILED else No.OFFLINE)
        }
    }

    private class Untrusted(what: String) : IOException(what)

    /** Wand's service, plugin and assembler in [to]: all of one version. */
    private fun service(to: File) {
        val names = listOf(SERVICE, PLUGIN, ASSEMBLER)
        fun good(bytes: ByteArray) = ProgramSignature.signer(bytes) in MAKERS
        val mark = File(to, "version.txt")
        val here = names.all { File(to, it).run { isFile && good(readBytes()) } }
        if (here && System.currentTimeMillis() - mark.lastModified() in 0 until WEEK) return
        try {
            // Asked in a new way each time: Wand's servers keep an old answer for days otherwise.
            val list = get("$PACKAGES/RELEASES?id=Wand&t=${System.currentTimeMillis()}", 1 shl 20).toString(Charsets.UTF_8)
            val newest = WandCatalog.newestPackage(list) ?: throw IOException("no package")
            if (!here || mark.takeIf(File::isFile)?.readText() != newest) {
                val files = RemoteZip(Http.client, "$PACKAGES/$newest").files(names.toSet())
                files.forEach { (name, bytes) -> if (!good(bytes)) throw Untrusted("$name isn't Wand's") }
                files.forEach { (name, bytes) -> put(bytes, File(to, name)) }
            }
            mark.writeText(newest)
        } catch (e: IOException) {
            if (!here || e is Untrusted) throw e
            Log.i("WandTrainers", "Wand's files stay as they are", e)
        }
    }

    private fun fetch(what: WandTrainer.File, to: File) {
        fun good(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) } == what.sha256
        if (to.isFile && good(to.readBytes())) return
        val bytes = get(what.url, 64 shl 20)
        if (!good(bytes)) throw Untrusted("the trainer isn't the one Wand told of")
        put(bytes, to)
    }

    private fun get(url: String, most: Int): ByteArray = Http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
        if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
        r.body.source().run {
            if (request(most + 1L)) throw IOException("too big")
            readByteArray()
        }
    }

    private fun put(bytes: ByteArray, to: File) {
        val new = File(to.path + ".new")
        new.writeBytes(bytes)
        if (!new.renameTo(to)) throw IOException("${to.name} can't be put there")
    }

    /** The account is gone, and what it was given goes with it. */
    fun forget() {
        dir.listFiles().orEmpty().filter { it != list }.forEach(File::delete)
        place(app).deleteRecursively()
    }

    private fun kept(file: File, stamp: String): WandTrainer? = try {
        if (file.isFile) file.readText().takeIf { it.startsWith("$stamp\n") }?.let { WandTrainer.parse(it.substringAfter('\n')) } else null
    } catch (_: IOException) {
        null
    }

    private fun build(game: PcGame, of: WandGame): Long = program(game, of)?.let(ProgramBuild::of) ?: 0

    private fun program(game: PcGame, of: WandGame): File? {
        val here = app.windowsGames.games.value[game.key]?.dir ?: return null
        // A path from Wand's list stays inside the game's folder.
        val asked = of.program.replace('\\', '/').split('/').filter { it.isNotEmpty() }
        if (asked.isEmpty() || asked.any { it == ".." || it == "." }) return null
        // Windows doesn't mind the case of a name, Android does.
        val file = asked.fold(here as File?) { at, name -> at?.listFiles()?.let { all -> all.firstOrNull { it.name == name } ?: all.firstOrNull { it.name.equals(name, true) } } }
        // A copy brought by hand may have the game a folder further in, or laid out in another way.
        return file?.takeIf(File::isFile) ?: here.walkTopDown().maxDepth(4).firstOrNull { it.isFile && it.name.equals(asked.last(), true) }
    }

    private suspend fun catalog(): WandCatalog = mutex.withLock {
        val now = System.currentTimeMillis()
        val old = catalog ?: try {
            if (list.isFile) WandCatalog.read(list.readText()) else null
        } catch (_: IOException) {
            null
        }
        catalog = old
        val fresh = old != null && old.games.any { it.name.isNotEmpty() } && now - list.lastModified() in 0 until DAY
        if (!fresh && now - tried !in 0 until AGAIN) {
            tried = now
            fetch()?.let {
                catalog = it
                write(list, it.written())
            }
        }
        catalog ?: WandCatalog()
    }

    private fun fetch(): WandCatalog? = try {
        Http.client.newCall(Request.Builder().url(LIST).build()).execute().use { r ->
            if (r.isSuccessful) r.body?.string()?.let(WandCatalog::parse)?.takeIf { it.games.isNotEmpty() } else null
        }
    } catch (_: IOException) {
        null
    }

    private fun write(file: File, text: String) {
        try {
            dir.mkdirs()
            val new = File(dir, "${file.name}.new")
            new.writeText(text)
            if (!new.renameTo(file)) new.delete()
        } catch (_: IOException) {
            // Asked for again next time.
        }
    }

    companion object {
        /** What a game starts with, for [WandSession] and the two programs of tools/trainer-helper. */
        internal fun place(context: Context) = File(context.filesDir, "pc-trainer")
        private val LOGS = listOf("starter.log", "link.log")

        /** What the two programs wrote during the last start with a trainer, or nothing. */
        internal fun logs(context: Context): String = LOGS.mapNotNull { name ->
            val text = runCatching { File(place(context), name).readText().trim() }.getOrDefault("")
            text.takeIf { it.isNotEmpty() }?.let { "--- $name ---\n${it.takeLast(2000)}" }
        }.joinToString("\n")

        /** Before a game starts, so that an earlier one's logs aren't read as its own. */
        internal fun clearLogs(context: Context) = LOGS.forEach { File(place(context), it).delete() }

        /** How far the trainer has got in the game that runs now. */
        internal fun step(context: Context): TrainerStep {
            fun read(name: String) = runCatching { File(place(context), name).readText() }.getOrDefault("")
            return TrainerStep.of(read(LOGS[0]), read(LOGS[1]))
        }

        /** The name of the program the trainer waits for. */
        internal fun awaited(context: Context): String =
            runCatching { File(place(context), "starter.cfg").useLines { it.first() } }.getOrDefault("")

        internal const val TRAINER = "trainer.json"
        internal const val START = "start.txt"
        internal const val SERVICE = "tophat_service_x64.dll"
        internal const val PLUGIN = "TrainerLibPlugin_x64.dll"
        // Trainers that change a game's code, such as those for Unity games, write it with this.
        internal const val ASSEMBLER = "CELib_x64.dll"
        private val ANTI_CHEAT = Regex("EasyAntiCheat(_EOS)?|BattlEye", RegexOption.IGNORE_CASE)
        private const val STARTER = "starter.exe"
        // Wand leaves a game alone for as long.
        private const val SECONDS = 8
        private val MAKERS = setOf("WeMod LLC", "Daring Development Inc.")
        private const val PACKAGES = "https://storage-cdn.wemod.com/app/releases/stable"
        private const val WEEK = 7 * 86_400_000L
        private const val LIST = "https://storage-cdn.wemod.com/catalog.json"
        private const val DAY = 86_400_000L
        private const val AGAIN = 10 * 60_000L
    }
}
