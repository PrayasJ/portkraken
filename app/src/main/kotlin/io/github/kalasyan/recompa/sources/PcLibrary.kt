package io.github.kalasyan.recompa.sources

import android.content.Context
import android.content.Intent
import io.github.kalasyan.recompa.RecompaApplication
import io.github.kalasyan.recompa.core.catalog.Port
import io.github.kalasyan.recompa.core.sources.FileSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

/** A game of a store account. [title] is empty for what the store has that is not a game (a DLC, a tool, a demo). */
data class PcGame(val source: FileSource, val id: String, val title: String, val covers: List<String>) {
    val key: String get() = "${source.id}:$id"
}

/**
 * The names and covers of the PC games the player owns, asked to each store once per game and kept
 * on the device. The stores' libraries themselves are only ids ([io.github.kalasyan.recompa.steam.SteamAccount.library]...).
 */
class PcLibrary(private val app: RecompaApplication) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val file = File(app.noBackupFilesDir, "pc_games.json")
    private val _known = MutableStateFlow<Map<String, PcGame>>(emptyMap())
    private val _work = MutableStateFlow<Work?>(null)
    private var running = false

    /** Every game asked so far, by [PcGame.key]. */
    val known: StateFlow<Map<String, PcGame>> = _known.asStateFlow()

    /** Looking up names: [done] of [total]; [failed] when a store didn't answer. Null when there is nothing to do. */
    data class Work(val done: Int, val total: Int, val failed: Boolean = false)
    val work: StateFlow<Work?> = _work.asStateFlow()

    /** Asks the stores for what isn't known yet. Can be called again at any time. */
    fun refresh() {
        synchronized(this) {
            if (running) return
            running = true
        }
        scope.launch {
            var failed = false
            try {
                if (_known.value.isEmpty()) _known.value = read()
                fun missing(source: FileSource, ids: Collection<String>) = ids.filter { "${source.id}:$it" !in _known.value }
                val steam = if (app.steam.login.value?.expired == false) missing(FileSource.STEAM, app.steam.library.value.map { "$it" }) else emptyList()
                val gog = if (app.gog.login.value?.expired == false) missing(FileSource.GOG, app.gog.library.value) else emptyList()
                val total = steam.size + gog.size
                var done = 0
                fun add(games: List<PcGame>, asked: Int) {
                    _known.update { it + games.associateBy(PcGame::key) }
                    done += asked
                    _work.value = Work(done, total)
                }
                if (total > 0) _work.value = Work(0, total)
                if (steam.isNotEmpty()) failed = runCatching {
                    app.steam.withSession { s ->
                        steam.chunked(STEAM_BATCH).forEach { ids -> add(s.gameNames(ids.map(String::toInt)), ids.size) }
                    }
                }.isFailure
                if (gog.isNotEmpty()) failed = runCatching {
                    gog.chunked(GOG_BATCH).forEach { ids -> add(coroutineScope { ids.map { async { gogGame(it) } }.awaitAll() }.filterNotNull(), ids.size) }
                }.isFailure || failed
                if (total > 0) write()
                _work.value = if (failed) Work(done, total, failed = true) else null
            } finally {
                synchronized(this@PcLibrary) { running = false }
            }
        }
    }

    /** A game's page in GOG's public catalog; null when it doesn't answer, to ask again another time. */
    private suspend fun gogGame(id: String): PcGame? = try {
        val o = JSONObject(app.gog.get("https://api.gog.com/v2/games/$id", auth = false))
        val product = o.getJSONObject("_embedded").getJSONObject("product")
        val box = o.optJSONObject("_links")?.optJSONObject("boxArtImage")?.optString("href").orEmpty()
        val game = o.getJSONObject("_embedded").optString("productType", "GAME") == "GAME"
        PcGame(FileSource.GOG, id, if (game) product.getString("title") else "", listOf(box).filter { it.startsWith("https://") })
    } catch (e: io.github.kalasyan.recompa.gog.GogException) {
        // Not in the catalog (any more): a soundtrack, a removed product.
        if (e.reason == io.github.kalasyan.recompa.gog.GogException.Reason.NOT_OWNED) PcGame(FileSource.GOG, id, "", emptyList()) else null
    } catch (e: org.json.JSONException) {
        PcGame(FileSource.GOG, id, "", emptyList())
    }

    /** The games of [known] the player owns now that no port of [ports] is for, by name. */
    fun withoutPort(ports: List<Port>, known: Map<String, PcGame>): List<PcGame> {
        val steamPorts = ports.flatMapTo(HashSet()) { p -> (listOfNotNull(p.steamFor()) + p.forks.mapNotNull { it.steam }).map { "${it.appid}" } }
        val gogPorts = ports.flatMapTo(HashSet()) { p -> listOfNotNull(p.gogId) + p.forks.mapNotNull { it.gogId } }
        val epicPorts = app.sourceMatches.sources.value[FileSource.EPIC.id].orEmpty().let { ids ->
            ports.filter { it.id in ids }.flatMapTo(HashSet()) { listOf(plain(it.game), plain(it.name)) }
        }
        val steam = app.steam.library.value.map { "$it" }.filter { it !in steamPorts }.mapNotNull { known["${FileSource.STEAM.id}:$it"] }
        val gog = app.gog.library.value.filter { it !in gogPorts }.mapNotNull { known["${FileSource.GOG.id}:$it"] }
        val epic = app.epic.library.value.filter { !it.dlc && it.title.isNotEmpty() && plain(it.title) !in epicPorts }
            .map { PcGame(FileSource.EPIC, it.appName, it.title, emptyList()) }
        return (steam + gog + epic).filter { it.title.isNotEmpty() }.sortedBy { it.title.lowercase() }
    }

    private fun plain(title: String) = title.lowercase().filter { it.isLetterOrDigit() }

    private fun read(): Map<String, PcGame> = runCatching {
        val o = JSONObject(file.readText())
        o.keys().asSequence().mapNotNull { key ->
            val source = FileSource.entries.firstOrNull { it.id == key.substringBefore(':') } ?: return@mapNotNull null
            val g = o.getJSONObject(key)
            val covers = g.optJSONArray("c")
            PcGame(source, key.substringAfter(':'), g.optString("t"), (0 until (covers?.length() ?: 0)).map { covers!!.getString(it) })
        }.associateBy(PcGame::key)
    }.getOrDefault(emptyMap())

    private fun write() {
        val o = JSONObject()
        _known.value.values.forEach { g -> o.put(g.key, JSONObject().put("t", g.title).put("c", org.json.JSONArray(g.covers))) }
        val temp = File(file.path + ".tmp")
        runCatching { temp.writeText(o.toString()); temp.renameTo(file) }
    }

    private companion object {
        const val STEAM_BATCH = 60
        const val GOG_BATCH = 8
    }
}

/**
 * GameNative (GPL-3.0, github.com/utkarshdalal/GameNative) runs Windows games on Android. PortKraken
 * hands a game over with the action GameNative publishes for it; GameNative has its own sign-in,
 * downloads and settings.
 */
object GameNative {
    /** Its id among the catalog's tools, which PortKraken installs and updates. */
    const val TOOL = "gamenative"
    private const val PACKAGE = "app.gamenative"

    fun installed(context: Context): Boolean = context.packageManager.getLaunchIntentForPackage(PACKAGE) != null

    fun open(context: Context): Boolean = start(context, context.packageManager.getLaunchIntentForPackage(PACKAGE))

    /** Whether GameNative can be told which game to start: it numbers Epic's games in its own way. */
    fun takes(game: PcGame): Boolean = game.source != FileSource.EPIC && game.id.toIntOrNull() != null

    fun play(context: Context, game: PcGame): Boolean = if (!takes(game)) open(context) else start(
        context,
        Intent("$PACKAGE.LAUNCH_GAME").setPackage(PACKAGE).putExtra("app_id", game.id.toInt())
            .putExtra("game_source", if (game.source == FileSource.STEAM) "STEAM" else "GOG"),
    )

    private fun start(context: Context, intent: Intent?): Boolean = intent != null &&
        runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
}
