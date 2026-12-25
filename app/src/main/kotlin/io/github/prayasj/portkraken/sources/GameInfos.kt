package io.github.prayasj.portkraken.sources

import android.util.Log
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.GameInfo
import io.github.prayasj.portkraken.core.library.SavedInfos
import io.github.prayasj.portkraken.core.library.StoreInfo
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.data.Http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.CoroutineExceptionHandler
import java.util.concurrent.atomic.AtomicInteger
import okhttp3.Dispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * What the stores' public pages say of the player's PC games: what they are about, their genres and
 * tags, pictures, trailers, reviews and sizes. Asked once per game, without any account, and kept on
 * the device. Epic has no such pages, so a game bought there is looked up by its name on Steam's.
 */
class GameInfos(private val app: PortKrakenApplication) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = Http.client.newBuilder().dispatcher(Dispatcher().apply { maxRequestsPerHost = 8 }).build()
    private val file = File(app.noBackupFilesDir, "game_infos.json")
    private val _infos = MutableStateFlow<Map<String, GameInfo>>(emptyMap())
    private val _work = MutableStateFlow<PcLibrary.Work?>(null)
    @Volatile private var tags: Map<Int, String> = emptyMap()
    @Volatile private var loaded = false
    private var running = false
    private var next: List<PcGame>? = null

    /** By [PcGame.key]; an empty one for a game no store page was found of. */
    val infos: StateFlow<Map<String, GameInfo>> = _infos.asStateFlow()
    val work: StateFlow<PcLibrary.Work?> = _work.asStateFlow()

    /** Looks up those of [games] not known yet. Can be called again at any time. */
    fun refresh(games: List<PcGame>) {
        synchronized(this) {
            next = games
            if (running) return
            running = true
        }
        scope.launch {
            while (true) {
                val wanted = synchronized(this@GameInfos) { next.also { next = null } ?: run { running = false; null } } ?: break
                try {
                    lookUp(wanted)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // No network, or a store that asks to wait: the rest is asked the next time.
                    Log.w("GameInfos", "Stopped: ${e.javaClass.simpleName}")
                }
                _work.value = null
            }
        }
    }

    private suspend fun lookUp(games: List<PcGame>) {
        if (!loaded) {
            runCatching { file.readText() }.getOrNull()?.let(SavedInfos::decode)?.let { tags = it.tags; _infos.value = it.infos }
            loaded = true
        }
        val missing = games.filter { it.key !in _infos.value }
        if (missing.isNotEmpty() && tags.isEmpty()) tags = StoreInfo.tagNames(get(TAGS))
        val done = AtomicInteger()
        fun add(found: Map<String, GameInfo>, asked: Int) {
            _infos.update { it + found }
            _work.value = PcLibrary.Work(done.addAndGet(asked), missing.size)
            save()
        }
        // The stores side by side; one that fails doesn't stop the others.
        supervisorScope {
            missing.groupBy { it.source }.forEach { (source, list) ->
                launch(quiet) {
                    list.chunked(BATCH).forEach { batch -> add(ask(source, batch), batch.size) }
                }
            }
        }
        sizes(games)
    }

    /** Looks up a game whose page was opened before its turn came. */
    fun first(game: PcGame) {
        if (!loaded || tags.isEmpty() || game.key in _infos.value) return
        scope.launch(quiet) { val found = ask(game.source, listOf(game)); _infos.update { found + it } }
    }

    private val quiet = CoroutineExceptionHandler { _, e -> Log.w("GameInfos", "Stopped: ${e.javaClass.simpleName}") }
    private val slots = Semaphore(8)

    /** What the stores say of [batch], by key; those that didn't answer are left out. */
    private suspend fun ask(source: FileSource, batch: List<PcGame>): Map<String, GameInfo> = coroutineScope {
        when (source) {
            FileSource.STEAM -> steam(batch.map { it.id.toInt() }).let { found -> batch.associate { it.key to (found[it.id.toInt()] ?: GameInfo(steam = it.id.toInt())) } }
            FileSource.GOG -> batch.map { g -> async { slots.withPermit { g.key to gog(g.id) } } }.awaitAll()
                .mapNotNull { (key, info) -> info?.let { key to it } }.toMap()
            else -> {
                val ids = batch.map { g -> async { slots.withPermit { g to StoreInfo.sameGame(g.title, get(search(g.title))) } } }.awaitAll()
                val found = ids.mapNotNull { it.second }.distinct().takeIf { it.isNotEmpty() }?.let { steam(it) }.orEmpty()
                ids.associate { (g, id) -> g.key to (found[id] ?: GameInfo()) }
            }
        }
    }

    private fun search(title: String) = SEARCH.toHttpUrl().newBuilder().addQueryParameter("term", title)
        .addQueryParameter("l", "english").addQueryParameter("cc", "US").build().toString()

    /** Sizes come from Steam's own service, which needs the player's sign-in. */
    private suspend fun sizes(games: List<PcGame>) {
        if (app.steam.login.value?.expired != false) return
        val all = _infos.value
        val without = games.filter { g -> all[g.key]?.let { it.steam != 0 && it.bytes == 0L } == true }
        if (without.isEmpty()) return
        app.steam.withSession { s ->
            without.chunked(BATCH).forEach { batch ->
                val found = s.sizes(batch.map { all.getValue(it.key).steam }.distinct())
                _infos.update { now ->
                    now + batch.mapNotNull { g ->
                        val i = now[g.key] ?: return@mapNotNull null
                        // -1: asked, and Steam doesn't say.
                        if (i.bytes > 0) null else g.key to i.copy(bytes = found[i.steam]?.takeIf { it > 0 } ?: -1, roughSize = g.source != FileSource.STEAM)
                    }
                }
                save()
            }
        }
    }

    /** The real download size, known once its store was asked for the game's files. */
    fun sized(game: PcGame, bytes: Long) {
        if (bytes <= 0) return
        _infos.update { all -> all[game.key]?.let { all + (game.key to it.copy(bytes = bytes, roughSize = false)) } ?: all }
        scope.launch(quiet) { save() }
    }

    /** The long description, asked when a game's page opens; "" when there is none. */
    suspend fun description(game: PcGame): String = withContext(Dispatchers.IO) {
        try {
            val id = _infos.value[game.key]?.steam ?: 0
            when {
                game.source == FileSource.GOG -> StoreInfo.gogDescription(get(GOG + game.id + "?locale=en-US"))
                id != 0 -> StoreInfo.steamDescription(get(items(listOf(id), "\"include_full_description\":true")))
                game.source == FileSource.EPIC -> app.epic.about(game.id)
                else -> ""
            }
        } catch (e: IOException) {
            ""
        } catch (e: IllegalArgumentException) {
            ""
        }
    }

    private suspend fun steam(ids: List<Int>): Map<Int, GameInfo> = StoreInfo.steam(get(items(ids, "\"include_tag_count\":20,\"include_reviews\":true," +
        "\"include_release\":true,\"include_basic_info\":true,\"include_screenshots\":true,\"include_trailers\":true,\"include_assets\":true")), tags)

    /** Null when it didn't answer, to ask again another time. */
    private suspend fun gog(id: String): GameInfo? = try {
        StoreInfo.gog(get("$GOG$id?locale=en-US"))
    } catch (e: IOException) {
        null
    } catch (e: IllegalArgumentException) {
        GameInfo()
    }

    private fun items(ids: List<Int>, wanted: String): String = ITEMS.toHttpUrl().newBuilder().addQueryParameter(
        "input_json",
        "{\"ids\":[${ids.joinToString(",") { "{\"appid\":$it}" }}],\"context\":{\"language\":\"english\",\"country_code\":\"US\",\"steam_realm\":1},\"data_request\":{$wanted}}",
    ).build().toString()

    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body.string()
        }
    }

    @Synchronized
    private fun save() {
        val temp = File(file.path + ".tmp")
        runCatching { temp.writeText(SavedInfos(tags, _infos.value).encode()); temp.renameTo(file) }
    }

    private companion object {
        const val BATCH = 40
        const val ITEMS = "https://api.steampowered.com/IStoreBrowseService/GetItems/v1/"
        const val TAGS = "https://store.steampowered.com/tagdata/populartags/english"
        const val SEARCH = "https://store.steampowered.com/api/storesearch/"
        const val GOG = "https://api.gog.com/v2/games/"
    }
}
