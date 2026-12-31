package io.github.prayasj.portkraken.cheats

import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.cheats.CheatTable
import io.github.prayasj.portkraken.core.library.Helpers
import io.github.prayasj.portkraken.core.library.ModArchive
import io.github.prayasj.portkraken.sources.PcGame
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The player's own ways to change a game they play alone: a table made with Cheat Engine, a trainer, and a finder for values. */
class OwnCheats(private val app: PortKrakenApplication) {
    enum class Problem { TABLE, TRAINER, SPACE, RUNNING }

    data class Kept(
        val finder: Boolean = false, val table: String = "", val values: Int = 0, val scripts: Int = 0, val trainer: String = "",
        val busy: Boolean = false, val problem: Problem? = null,
    ) {
        val page: Boolean get() = finder || table.isNotEmpty()
    }

    private val root = File(app.filesDir, "pc-cheats")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _all = MutableStateFlow<Map<String, Kept>>(emptyMap())

    /** By [PcGame.key], once [look]ed at. */
    val all: StateFlow<Map<String, Kept>> = _all.asStateFlow()

    private fun store(key: String) = File(root, key.map { if (it.isLetterOrDigit() || it in "-_.") it else '_' }.joinToString(""))

    /** Only for games without an anti-cheat that can be played alone. */
    fun allowed(game: PcGame): Boolean {
        val modes = app.gameInfos.infos.value[game.key]?.modes.orEmpty()
        return !app.windowsGames.guarded(game) && (modes.isEmpty() || "Single-player" in modes)
    }

    fun look(game: PcGame) { scope.launch { _all.update { it + (game.key to read(game.key)) } } }

    private fun read(key: String): Kept = try {
        val dir = store(key)
        val table = File(dir, TABLE).takeIf(File::isFile)?.let { CheatTable.parse(it.readText()) }
        Kept(
            File(dir, FINDER).exists(), if (table == null) "" else File(dir, TABLE_NAME).takeIf(File::isFile)?.readText() ?: "table", table?.values ?: 0, table?.scripts ?: 0,
            trainer(dir)?.name.orEmpty(),
        )
    } catch (e: IOException) {
        Log.w("OwnCheats", "can't be read", e)
        Kept()
    }

    /** The trainer's program: the path in its folder is kept beside it. */
    private fun trainer(dir: File): File? = File(dir, TRAINER_NAME).takeIf(File::isFile)?.readText()?.let { File(File(dir, TRAINER), it) }?.takeIf(File::isFile)

    fun finder(game: PcGame, on: Boolean) = work(game) { dir -> if (on) File(dir, FINDER).createNewFile() else File(dir, FINDER).delete() }

    fun addTable(game: PcGame, uri: Uri) = work(game) { dir ->
        val text = (app.contentResolver.openInputStream(uri) ?: throw Unfit(Problem.TABLE)).use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MOST_TABLE) throw Unfit(Problem.TABLE)
            }
            out.toString("UTF-8")
        }
        CheatTable.parse(text) ?: throw Unfit(Problem.TABLE)
        File(dir, TABLE).writeText(text)
        File(dir, TABLE_NAME).writeText(nameOf(uri).take(120))
    }

    fun dropTable(game: PcGame) = work(game) { dir -> File(dir, TABLE).delete(); File(dir, TABLE_NAME).delete() }

    /** A trainer's program, or the archive it came in. */
    fun addTrainer(game: PcGame, uri: Uri) = work(game) { dir ->
        val name = nameOf(uri)
        val new = File(dir, "$TRAINER.new")
        val temp = File.createTempFile("trainer", null, app.cacheDir)
        val room = { root.usableSpace > MARGIN }
        try {
            new.deleteRecursively()
            new.mkdirs()
            (app.contentResolver.openInputStream(uri) ?: throw Unfit(Problem.TRAINER)).use { ModArchive.copy(it, temp, room) }
            if (name.endsWith(".exe", true)) temp.copyTo(File(new, name.map { if (it.isLetterOrDigit() || it in " -_.+()") it else '_' }.joinToString("").takeLast(100)))
            else ModArchive.unpack(temp, new, room)
            val program = new.walkTopDown().filter { it.isFile && it.name.endsWith(".exe", true) }.maxByOrNull(File::length) ?: throw Unfit(Problem.TRAINER)
            val to = File(dir, TRAINER)
            to.deleteRecursively()
            if (!new.renameTo(to)) throw Unfit(Problem.TRAINER)
            File(dir, TRAINER_NAME).writeText(program.relativeTo(new).path)
        } catch (_: ModArchive.Unfit) {
            throw Unfit(Problem.TRAINER)
        } finally {
            temp.delete()
            new.deleteRecursively()
        }
    }

    fun dropTrainer(game: PcGame) = work(game) { dir -> File(dir, TRAINER_NAME).delete(); File(dir, TRAINER).deleteRecursively() }

    fun forget(key: String) {
        _all.update { it - key }
        scope.launch { store(key).deleteRecursively() }
    }

    private class Unfit(val why: Problem) : IOException(why.name)

    private fun work(game: PcGame, block: (File) -> Unit) {
        if (_all.value[game.key]?.busy == true) return
        _all.update { it + (game.key to (it[game.key] ?: Kept()).copy(busy = true, problem = null)) }
        scope.launch {
            val problem = try {
                if (app.windowsGames.running()) Problem.RUNNING else { block(store(game.key).apply { mkdirs() }); null }
            } catch (e: Unfit) {
                e.why
            } catch (_: ModArchive.Full) {
                Problem.SPACE
            } catch (e: IOException) {
                Log.w("OwnCheats", "not added", e)
                if (root.usableSpace < MARGIN) Problem.SPACE else Problem.TRAINER
            } catch (_: SecurityException) {
                Problem.TRAINER
            }
            _all.update { it + (game.key to read(game.key).copy(problem = problem)) }
        }
    }

    /** What a game starts with: [starter] opens the trainer after the game, [page] is for the menu. */
    class Ready(val starter: File?, val page: Boolean, val missed: Boolean = false)

    /** Before [game] starts from [program] in [dir]. [beside] is a program that starts the game in its turn; [wand] whether Wand's cheats come too. */
    suspend fun prepare(game: PcGame, program: File, dir: File, beside: File?, wand: Boolean): Ready = withContext(Dispatchers.IO) {
        val here = store(game.key)
        val kept = if (allowed(game)) read(game.key) else Kept()
        try {
            if (kept.page) {
                root.mkdirs()
                File(root, NOW).writeText("${here.path}\n${program.path}\n${dir.path}\n${if (wand) "wand" else ""}\n")
            }
            // Wand comes with a starter of its own.
            val trainer = if (wand) null else trainer(here)
            if (trainer == null) return@withContext Ready(null, kept.page)
            val place = File(root, "start").apply { mkdirs() }
            val starter = try {
                app.helpers.get(Helpers.Program.STARTER)
            } catch (e: IOException) {
                // The table and the finder work without it.
                Log.w("OwnCheats", "no starter for the trainer", e)
                return@withContext Ready(null, kept.page, missed = true)
            }
            starter.copyTo(File(place, "starter.exe"), overwrite = true)
            fun told(f: File) = f.relativeTo(place).path.replace('/', '\\')
            val name = program.name.filter { it.code in 32..126 }
            File(place, "starter.cfg").writeText("$name\n$SECONDS\n${beside?.let(::told).orEmpty()}\n${told(trainer)}\n")
            Ready(File(place, "starter.exe"), kept.page)
        } catch (e: IOException) {
            Log.w("OwnCheats", "not ready", e)
            Ready(null, false)
        }
    }

    private fun nameOf(uri: Uri): String = app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"

    companion object {
        internal const val NOW = "now.txt"
        internal const val TABLE = "table.ct"
        private const val TABLE_NAME = "table.txt"
        private const val TRAINER = "trainer"
        private const val TRAINER_NAME = "trainer.txt"
        internal const val FINDER = "finder"
        private const val MOST_TABLE = 16 shl 20
        private const val MARGIN = 200L shl 20
        /** After the game: a trainer looks for it when it opens. */
        private const val SECONDS = 10
    }
}
