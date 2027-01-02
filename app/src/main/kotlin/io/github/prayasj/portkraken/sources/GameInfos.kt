package io.github.prayasj.portkraken.sources

import android.util.Log
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.GameInfo
import io.github.prayasj.portkraken.core.library.OwnClues
import io.github.prayasj.portkraken.core.library.WindowsPrograms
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
import java.util.concurrent.ConcurrentHashMap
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
    /** What Steam said a game takes, by its id there; and those asked, so that none is asked twice. */
    private val told = ConcurrentHashMap<Int, Long>()
    private val asked: MutableSet<Int> = ConcurrentHashMap.newKeySet()
    private val sizeSlots = Semaphore(4)
    private val _sizing = MutableStateFlow(0)
    private var next: List<PcGame>? = null

    /** By [PcGame.key]; an empty one for a game no store page was found of. */
    val infos: StateFlow<Map<String, GameInfo>> = _infos.asStateFlow()
    val work: StateFlow<PcLibrary.Work?> = _work.asStateFlow()
    /** Above 0 while sizes are being asked. */
    val sizing: StateFlow<Int> = _sizing.asStateFlow()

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

    @Synchronized
    private fun load() {
        if (loaded) return
        runCatching { file.readText() }.getOrNull()?.let(SavedInfos::decode)?.let { tags = it.tags; _infos.value = it.infos; chosen.putAll(it.chosen); chosenGog.putAll(it.chosenGog) }
        loaded = true
    }

    /** Names asked for already in this run, of the games that weren't known by what their store says. */
    private val tried: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val numbers = ConcurrentHashMap<String, Int>()
    private val chosen = ConcurrentHashMap<String, Int>()
    private val chosenGog = ConcurrentHashMap<String, String>()

    /** The game on Steam the player said [game] is; 0 when they didn't. */
    fun choice(game: PcGame): Int = chosen[game.key] ?: 0

    /** Whether the player said which game [game] is. */
    fun choseOne(game: PcGame): Boolean = choice(game) != 0 || chosenGog.containsKey(game.key)

    /** Steam's and GOG's games for what the player typed; one store that doesn't answer leaves the other's. */
    suspend fun search(text: String): List<StoreInfo.Found> = withContext(Dispatchers.IO) {
        val steam = runCatching { StoreInfo.searched(get(address(text))) }
        val gog = runCatching { StoreInfo.gogSearched(get(gogAddress(text))) }
        if (steam.isFailure && gog.isFailure) throw steam.exceptionOrNull()!!
        steam.getOrDefault(emptyList()).take(SHOWN) + gog.getOrDefault(emptyList()).take(SHOWN)
    }

    /** [game] is [one] of a store's search; null goes back to what PortKraken finds by itself. */
    suspend fun choose(game: PcGame, one: StoreInfo.Found?) = withContext(Dispatchers.IO) {
        load()
        if (tags.isEmpty()) tags = StoreInfo.tagNames(get(TAGS))
        val old = _infos.value[game.key]
        chosen.remove(game.key)
        chosenGog.remove(game.key)
        numbers.remove(game.key)
        if (one != null) { if (one.gog.isEmpty()) chosen[game.key] = one.id else chosenGog[game.key] = one.gog }
        val found = when {
            one == null -> ask(game.source, listOf(game))[game.key] ?: GameInfo()
            one.gog.isEmpty() -> steam(listOf(one.id))[one.id] ?: GameInfo(steam = one.id)
            else -> gogGame(one.gog)
        }
        if (game.source == FileSource.OWN) app.ownGames.named(game, found.name)
        // The size is that of the player's own copy.
        _infos.update { it + (game.key to found.copy(bytes = old?.bytes ?: 0, roughSize = old?.roughSize ?: false)) }
        save()
    }

    /** What GOG says of [id], which it was found by; its size there isn't that of the player's copy. */
    private suspend fun gogGame(id: String): GameInfo = (gog(id) ?: GameInfo()).copy(gog = id, bytes = 0)

    /**
     * The game on Steam that [game] is, 0 when none is found: what Wand's list and others go by. A game the player brought,
     * or one from GOG, is looked up by what its folder says and by its name.
     */
    suspend fun steamNumber(game: PcGame): Int = withContext(Dispatchers.IO) {
        if (game.source == FileSource.STEAM) return@withContext game.id.toIntOrNull() ?: 0
        load()
        val known = chosen[game.key] ?: _infos.value[game.key]?.steam ?: 0
        if (known != 0) return@withContext known
        numbers[game.key]?.let { return@withContext it }
        try {
            if (game.source == FileSource.OWN) {
                if (tags.isEmpty()) tags = StoreInfo.tagNames(get(TAGS))
                val found = own(game)
                // Kept when nothing was found too: a page waits until it hears either way.
                _infos.update { it + (game.key to withSize(game.key, found)) }
                save()
                found.steam.also { numbers[game.key] = it }
            } else {
                find(listOf(game.title)).also { numbers[game.key] = it }
            }
        } catch (e: IOException) {
            0
        } catch (e: IllegalArgumentException) {
            0
        }
    }

    /** What the folder of a game the player brought says of which it is. */
    fun clues(game: PcGame): OwnClues {
        // By the name it was brought with: the one it was given since may be a wrong match's.
        val title = app.ownGames.of(game)?.brought?.ifEmpty { null } ?: game.title
        val dir = app.windowsGames.games.value[game.key]?.dir ?: return OwnClues(0, "", listOf(title, OwnClues.plain(title)).distinct())
        val files = dir.walkTopDown().maxDepth(4).filter { it.isFile }.associate { it.relativeTo(dir).path to it.length() }
        val program = WindowsPrograms.candidates(files, title).firstOrNull().orEmpty()
        return OwnClues.read(files.keys.toList(), title, program) { path ->
            try { File(dir, path).takeIf { it.length() < SMALL }?.readText() } catch (_: IOException) { null }
        }
    }

    private suspend fun find(titles: List<String>): Int {
        for (title in titles) StoreInfo.sameGame(title, get(address(title)))?.let { return it }
        return 0
    }

    private suspend fun findGog(titles: List<String>): String {
        for (title in titles) StoreInfo.sameGogGame(title, get(gogAddress(title)))?.let { return it }
        return ""
    }

    private suspend fun own(game: PcGame): GameInfo {
        val clues = clues(game)
        val picked = chosenGog[game.key]
        val id = if (picked != null) 0 else chosen[game.key] ?: clues.steam.takeIf { it != 0 } ?: find(clues.titles)
        // Not sold on Steam: the number GOG left in the folder, or its catalogue.
        val gog = picked ?: if (id != 0) "" else clues.gog.ifEmpty { findGog(clues.titles) }
        val found = when {
            id != 0 -> steam(listOf(id))[id] ?: GameInfo(steam = id)
            gog.isNotEmpty() -> gogGame(gog)
            else -> GameInfo()
        }
        if (found.name.isNotEmpty()) app.ownGames.named(game, found.name)
        return found
    }

    private suspend fun lookUp(games: List<PcGame>) {
        load()
        // A game brought in and not found then is asked for once more: its folder may say which it is.
        val missing = games.filter { it.key !in _infos.value || it.source == FileSource.OWN && _infos.value[it.key]?.name.isNullOrEmpty() && tried.add(it.key) }
        if (missing.isNotEmpty() && tags.isEmpty()) tags = StoreInfo.tagNames(get(TAGS))
        val done = AtomicInteger()
        fun add(found: Map<String, GameInfo>, asked: Int) {
            _infos.update { all -> all + found.mapValues { (key, i) -> withSize(key, i) } }
            _work.value = PcLibrary.Work(done.addAndGet(asked), missing.size)
            save()
        }
        // The stores side by side; one that fails doesn't stop the others.
        supervisorScope {
            // The sizes at the same time: a game from Steam is known by its id right away, others once found there.
            launch(quiet) {
                val now = _infos.value
                sizes(games.filter { (now[it.key]?.bytes ?: 0L) == 0L }.map { if (it.source == FileSource.STEAM) it.id.toInt() else now[it.key]?.steam ?: 0 }.distinct())
            }
            missing.groupBy { it.source }.forEach { (source, list) ->
                launch(quiet) {
                    list.chunked(BATCH).forEach { batch ->
                        val found = ask(source, batch)
                        add(found, batch.size)
                        if (source != FileSource.STEAM) this@supervisorScope.launch(quiet) { sizes(found.values.map { it.steam }.distinct()) }
                    }
                }
            }
        }
        save()
    }

    /** Looks up a game whose page was opened before its turn came. */
    fun first(game: PcGame) {
        if (game.source == FileSource.OWN) { scope.launch(quiet) { steamNumber(game) }; return }
        if (!loaded || tags.isEmpty() || game.key in _infos.value) return
        scope.launch(quiet) { val found = ask(game.source, listOf(game)); _infos.update { all -> found.mapValues { (key, i) -> withSize(key, i) } + all }; sizes(found.values.map { it.steam }) }
    }

    private val quiet = CoroutineExceptionHandler { _, e -> Log.w("GameInfos", "Stopped: ${e.javaClass.simpleName}") }
    private val slots = Semaphore(8)

    /** What the stores say of [batch], by key; those that didn't answer are left out. */
    private suspend fun ask(source: FileSource, batch: List<PcGame>): Map<String, GameInfo> = coroutineScope {
        when (source) {
            FileSource.STEAM -> steam(batch.map { it.id.toInt() }).let { found -> batch.associate { it.key to (found[it.id.toInt()] ?: GameInfo(steam = it.id.toInt())) } }
            FileSource.GOG -> batch.map { g -> async { slots.withPermit { g.key to gog(g.id) } } }.awaitAll()
                .mapNotNull { (key, info) -> info?.let { key to it } }.toMap()
            FileSource.OWN -> batch.map { g -> async { slots.withPermit { tried.add(g.key); g.key to own(g) } } }.awaitAll().toMap()
            else -> {
                val ids = batch.map { g -> async { slots.withPermit { g to StoreInfo.sameGame(g.title, get(address(g.title))) } } }.awaitAll()
                val found = ids.mapNotNull { it.second }.distinct().takeIf { it.isNotEmpty() }?.let { steam(it) }.orEmpty()
                ids.associate { (g, id) -> g.key to (found[id] ?: GameInfo()) }
            }
        }
    }

    private fun address(title: String) = SEARCH.toHttpUrl().newBuilder().addQueryParameter("term", title)
        .addQueryParameter("l", "english").addQueryParameter("cc", "US").build().toString()

    private fun gogAddress(title: String) = GOG_SEARCH.toHttpUrl().newBuilder().addQueryParameter("query", "like:$title")
        .addQueryParameter("limit", "$SHOWN").addQueryParameter("productType", "in:game,pack").addQueryParameter("order", "desc:score")
        .addQueryParameter("countryCode", "US").addQueryParameter("locale", "en-US").build().toString()

    /** [i] with its size, if Steam already told it. */
    private fun withSize(key: String, i: GameInfo): GameInfo = if (i.bytes != 0L || i.steam == 0) i else
        told[i.steam]?.let { i.copy(bytes = it, roughSize = !key.startsWith(FileSource.STEAM.id + ":")) } ?: i

    /** Asks the sizes of [ids]. They come from Steam's own service, which needs the player's sign-in. */
    private suspend fun sizes(ids: List<Int>) {
        val wanted = ids.filter { it != 0 && asked.add(it) }
        if (wanted.isEmpty()) return
        if (app.steam.login.value?.expired != false) { asked.removeAll(wanted.toSet()); return }
        _sizing.update { it + 1 }
        try {
            supervisorScope {
                wanted.chunked(SIZES).forEach { batch ->
                    launch(quiet) {
                        try {
                            val found = sizeSlots.withPermit { app.steam.withSession { it.sizes(batch) } }
                            // -1: asked, and Steam doesn't say.
                            batch.forEach { told[it] = found[it] ?: -1 }
                            _infos.update { all -> all.mapValues { (key, i) -> withSize(key, i) } }
                            save()
                        } finally {
                            // Asked again the next time when it didn't answer.
                            asked.removeAll(batch.filterNot(told::containsKey).toSet())
                        }
                    }
                }
            }
        } finally {
            _sizing.update { it - 1 }
        }
    }

    /** The real download size, known once its store was asked for the game's files. */
    fun sized(game: PcGame, bytes: Long) {
        if (bytes <= 0) return
        _infos.update { all -> all[game.key]?.let { all + (game.key to it.copy(bytes = bytes, roughSize = false)) } ?: all }
        scope.launch(quiet) { save() }
    }

    /** Looks [game] up anew the next time: it has another name now. */
    fun forget(game: PcGame) {
        _infos.update { it - game.key }
        numbers.remove(game.key)
        scope.launch(quiet) { save() }
    }

    /** The long description, asked when a game's page opens; "" when there is none. */
    suspend fun description(game: PcGame): String = withContext(Dispatchers.IO) {
        try {
            val id = _infos.value[game.key]?.steam ?: 0
            val gog = _infos.value[game.key]?.gog.orEmpty()
            when {
                gog.isNotEmpty() -> StoreInfo.gogDescription(get(GOG + gog + "?locale=en-US"))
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
        runCatching { temp.writeText(SavedInfos(tags, _infos.value, SavedInfos.SIZES, HashMap(chosen), chosenGog = HashMap(chosenGog)).encode()); temp.renameTo(file) }
    }

    private companion object {
        const val BATCH = 40
        const val SMALL = 64 * 1024
        const val SIZES = 100
        const val ITEMS = "https://api.steampowered.com/IStoreBrowseService/GetItems/v1/"
        const val TAGS = "https://store.steampowered.com/tagdata/populartags/english"
        const val SEARCH = "https://store.steampowered.com/api/storesearch/"
        const val GOG = "https://api.gog.com/v2/games/"
        const val GOG_SEARCH = "https://catalog.gog.com/v1/catalog"
        /** How many of each store's answers are shown. */
        const val SHOWN = 8
    }
}
