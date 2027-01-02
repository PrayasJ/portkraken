package io.github.prayasj.portkraken.core.library

import io.github.prayasj.portkraken.core.sources.GameNativeLayout
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.time.OffsetDateTime

/** A game's trailer: [video] is an MP4, [stream] an HLS playlist and [page] a page that plays it; any may be missing. */
@Serializable
data class Trailer(val name: String = "", val image: String = "", val video: String = "", val stream: String = "", val page: String = "")

/** What a store's public page says of a game. Everything may be missing. */
@Serializable
data class GameInfo(
    /** The game on Steam: itself, or the same game bought in another store. 0 when it isn't there. */
    val steam: Int = 0,
    /** Its name there. */
    val name: String = "",
    val about: String = "",
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
    val modes: List<String> = emptyList(),
    /** 2 full controller support, 1 partial, 0 none said. */
    val controller: Int = 0,
    val developer: String = "",
    val publisher: String = "",
    /** Seconds since 1970; 0 when unknown. */
    val released: Long = 0,
    /** Percentage of positive reviews, of [reviews]. */
    val score: Int = 0,
    val reviews: Int = 0,
    val shots: List<String> = emptyList(),
    val trailers: List<Trailer> = emptyList(),
    val hero: String = "",
    val bytes: Long = 0,
    /** [bytes] is that of the same game in another store. */
    val roughSize: Boolean = false,
    /** The game on GOG, when that is where it was found; "" otherwise. */
    val gog: String = "",
    /** Its cover, where the store names one that can't be told from the id. */
    val cover: String = "",
)

/** What is kept on the device: the names of Steam's tags and each game's information, by its key. */
@Serializable
data class SavedInfos(
    val tags: Map<Int, String> = emptyMap(),
    val infos: Map<String, GameInfo> = emptyMap(),
    /** How the sizes were read; those read an older way are asked again. */
    val sizesRead: Int = 0,
    /** The Steam game the player said one of theirs is, by its key. */
    val chosen: Map<String, Int> = emptyMap(),
    /** The same for a GOG game, for those Steam doesn't sell. */
    val chosenGog: Map<String, String> = emptyMap(),
) {
    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        /** 1: some of Steam's download sizes are far too big, and are no longer believed. */
        const val SIZES = 1

        fun decode(text: String): SavedInfos? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()?.let { s ->
            if (s.sizesRead >= SIZES) s
            else s.copy(infos = s.infos.mapValues { (_, i) -> if (i.steam != 0) i.copy(bytes = 0) else i }, sizesRead = SIZES)
        }
    }
}

/** Reads what Steam's and GOG's public pages answer. Neither needs an account. */
object StoreInfo {
    private val json = Json { ignoreUnknownKeys = true }
    private const val IMAGES = "https://shared.akamai.steamstatic.com/store_item_assets/"
    private const val VIDEOS = "https://video.akamai.steamstatic.com/store_trailers/"
    private const val OLD_VIDEOS = "https://cdn.akamai.steamstatic.com/steam/apps/"

    /** Steam has genres only as tags: these are the kinds of game. */
    val GENRES = setOf("Action", "Adventure", "RPG", "Strategy", "Simulation", "Sports", "Racing", "Casual", "Puzzle", "Platformer",
        "Shooter", "Fighting", "Horror", "Survival", "Roguelike", "Metroidvania", "Tower Defense", "Card Game", "Visual Novel",
        "Rhythm", "Stealth", "Sandbox", "Point & Click", "Hack and Slash", "Walking Simulator", "Arcade", "City Builder", "MOBA", "Battle Royale", "Education")
    private val SAME = mapOf("FPS" to "Shooter", "Third-Person Shooter" to "Shooter", "Roguelite" to "Roguelike", "Role-playing" to "RPG",
        "Survival Horror" to "Horror", "Beat 'em up" to "Fighting", "Card Battler" to "Card Game", "Driving" to "Racing", "Simulator" to "Simulation")

    private val MODES = linkedMapOf(2 to "Single-player", 1 to "Multiplayer", 38 to "Online co-op", 9 to "Co-op", 39 to "Local co-op", 24 to "Split screen", 49 to "PvP", 20 to "MMO")
    private val GOG_MODES = mapOf("single" to "Single-player", "multi" to "Multiplayer", "coop" to "Co-op")

    /** The tags' names by id (`tagdata/populartags`). */
    fun tagNames(body: String): Map<Int, String> = (json.parseToJsonElement(body) as JsonArray).mapNotNull { t ->
        val o = t.o ?: return@mapNotNull null
        (o.int("tagid") ?: return@mapNotNull null) to (o.str("name") ?: return@mapNotNull null)
    }.toMap()

    /** The id of the game called [title] among the answers of Steam's search; null when none is. */
    fun sameGame(title: String, body: String): Int? {
        val wanted = GameNativeLayout.normalize(title).ifEmpty { return null }
        return json.parseToJsonElement(body).o?.arr("items").orEmpty().mapNotNull { it.o }
            .firstOrNull { it.str("type") == "app" && GameNativeLayout.normalize(it.str("name").orEmpty()) == wanted }?.int("id")
    }

    /** `IStoreBrowseService/GetItems`: the games it knows, by id. */
    fun steam(body: String, tagNames: Map<Int, String>): Map<Int, GameInfo> =
        json.parseToJsonElement(body).o?.obj("response")?.arr("store_items").orEmpty().mapNotNull { it.o }
            .filter { it.int("success") == 1 }.mapNotNull { item -> item.int("appid")?.let { it to steamGame(it, item, tagNames) } }.toMap()

    private fun steamGame(id: Int, item: JsonObject, tagNames: Map<Int, String>): GameInfo {
        val basic = item.obj("basic_info")
        val named = item.arr("tags").mapNotNull { it.o?.int("tagid")?.let(tagNames::get) }
        val categories = item.obj("categories")
        val players = categories?.arr("supported_player_categoryids").orEmpty().mapNotNull { it.int }.toSet()
        val pads = categories?.arr("controller_categoryids").orEmpty().mapNotNull { it.int }.toSet()
        val reviews = item.obj("reviews")?.obj("summary_filtered")
        val assets = item.obj("assets")
        fun asset(name: String?) = name?.let { IMAGES + (assets?.str("asset_url_format") ?: return@let null).replace("\${FILENAME}", it) }
        val trailers = item.obj("trailers")
        return GameInfo(
            steam = id,
            name = item.str("name").orEmpty(),
            about = plain(basic?.str("short_description").orEmpty()),
            genres = genresOf(named), tags = named,
            modes = MODES.filterKeys { it in players }.values.toList(),
            controller = if (28 in pads) 2 else if (18 in pads) 1 else 0,
            developer = names(basic?.arr("developers")), publisher = names(basic?.arr("publishers")),
            released = item.obj("release")?.let { it.long("original_release_date") ?: it.long("steam_release_date") } ?: 0,
            score = reviews?.int("percent_positive") ?: 0, reviews = reviews?.int("review_count") ?: 0,
            shots = item.obj("screenshots")?.arr("all_ages_screenshots").orEmpty().mapNotNull { it.o?.str("filename") }.map { IMAGES + it },
            trailers = (trailers?.arr("highlights").orEmpty() + trailers?.arr("other_trailers").orEmpty()).mapNotNull { it.o }
                .filter { it.bool("all_ages") != false }.mapNotNull(::steamTrailer).take(6),
            hero = asset(assets?.str("library_hero")).orEmpty(),
        )
    }

    private fun steamTrailer(t: JsonObject): Trailer? {
        val image = t.str("screenshot_medium").orEmpty()
        val stream = t.arr("adaptive_trailers").mapNotNull { it.o }.firstOrNull { it.str("encoding") == "hls_h264" }?.str("cdn_path")
        // Trailers from before the streams have an MP4 next to their picture.
        val old = image.substringBeforeLast('/').takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
        if (stream == null && old == null) return null
        return Trailer(
            t.str("trailer_name").orEmpty(),
            if (image.isEmpty()) "" else IMAGES + (t.str("trailer_url_format") ?: "steam/apps/\${FILENAME}").replace("\${FILENAME}", image),
            video = old?.let { "$OLD_VIDEOS$it/movie480.mp4" }.orEmpty(), stream = stream?.let { VIDEOS + it }.orEmpty(),
        )
    }

    /** The long description in an answer to [steam], as plain text. */
    fun steamDescription(body: String): String =
        plain(json.parseToJsonElement(body).o?.obj("response")?.arr("store_items")?.firstOrNull()?.o?.str("full_description_bbcode").orEmpty())

    /** One of the answers of a store's search: Steam's by [id], GOG's by [gog]. */
    data class Found(val id: Int, val name: String, val image: String, val gog: String = "")

    /** The games among the answers of Steam's search, in its order. */
    fun searched(body: String): List<Found> = json.parseToJsonElement(body).o?.arr("items").orEmpty().mapNotNull { it.o }
        .filter { it.str("type") == "app" }.mapNotNull { Found(it.int("id") ?: return@mapNotNull null, it.str("name") ?: return@mapNotNull null, it.str("tiny_image").orEmpty()) }

    /** The games among the answers of GOG's catalogue search, in its order. */
    fun gogSearched(body: String): List<Found> = json.parseToJsonElement(body).o?.arr("products").orEmpty().mapNotNull { it.o }
        .mapNotNull { Found(0, it.str("title") ?: return@mapNotNull null, it.str("coverHorizontal").orEmpty(), it.str("id") ?: return@mapNotNull null) }

    /** The id of the game called [title] among them; null when none is. */
    fun sameGogGame(title: String, body: String): String? {
        val wanted = GameNativeLayout.normalize(title).ifEmpty { return null }
        return gogSearched(body).firstOrNull { GameNativeLayout.normalize(it.name) == wanted }?.gog
    }

    /** `api.gog.com/v2/games/<id>`. */
    fun gog(body: String): GameInfo {
        val o = json.parseToJsonElement(body).o ?: return GameInfo()
        val e = o.obj("_embedded") ?: return GameInfo()
        val named = (e.arr("tags") + e.arr("properties")).mapNotNull { it.o?.str("name") }.distinct()
        val features = e.arr("features").mapNotNull { it.o?.str("id") }
        fun shot(s: JsonElement): String? {
            val self = s.o?.obj("_links")?.obj("self") ?: return null
            val sizes = self.arr("formatters").mapNotNull { (it as? JsonPrimitive)?.content }
            val size = sizes.firstOrNull { "1600" in it } ?: sizes.firstOrNull { "748" in it } ?: sizes.lastOrNull() ?: return null
            return self.str("href")?.replace("{formatter}", size)
        }
        return GameInfo(
            name = e.obj("product")?.str("title").orEmpty(),
            cover = o.obj("_links")?.obj("boxArtImage")?.str("href")?.takeIf { it.startsWith("https://") }.orEmpty(),
            about = "", genres = genresOf(named), tags = named,
            modes = features.mapNotNull(GOG_MODES::get).distinct(),
            controller = if ("controller_support" in features) 2 else 0,
            developer = names(e.arr("developers")), publisher = e.obj("publisher")?.str("name").orEmpty(),
            released = e.obj("product")?.str("globalReleaseDate")?.let(::seconds) ?: 0,
            shots = e.arr("screenshots").mapNotNull(::shot).filter { it.startsWith("https://") },
            trailers = e.arr("videos").mapNotNull { it.o }.mapNotNull { v ->
                val page = v.obj("_links")?.obj("self")?.str("href")?.takeIf { it.startsWith("https://") } ?: return@mapNotNull null
                Trailer(image = v.obj("_links")?.obj("thumbnail")?.str("href").orEmpty(), page = page)
            },
            hero = o.obj("_links")?.obj("galaxyBackgroundImage")?.str("href").orEmpty(),
            bytes = (o.long("size") ?: 0) * 1024 * 1024,
        )
    }

    fun gogDescription(body: String): String = plain(json.parseToJsonElement(body).o?.str("description").orEmpty())

    fun genresOf(tags: List<String>): List<String> = tags.map { SAME[it] ?: it }.filter { it in GENRES }.distinct()

    /** HTML or BBCode as plain text: paragraphs, bullets and nothing else. */
    fun plain(text: String): String = text
        .replace(Regex("(?is)<(script|style|video)[^>]*>.*?</\\1>"), "")
        .replace(Regex("(?is)\\[(img|video|previewyoutube)[^]]*].*?\\[/\\1]"), "")
        .replace(Regex("(?i)<li[^>]*>|\\[\\*]"), "\n• ")
        .replace(Regex("(?i)<(br|/?p|/?h\\d|/?ul|/?div|/?tr)[^>]*>|\\[/?(p|h\\d|list|olist|tr)[^]]*]"), "\n")
        .replace(Regex("<[^>]+>|\\[/?[a-zA-Z][a-zA-Z0-9]*(=[^]]*| [^]]*=[^]]*)?]"), "")
        .replace("&nbsp;", " ").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&")
        .replace('\u00a0', ' ').replace(Regex("[ \t\r]+"), " ").replace(Regex(" ?\n ?"), "\n").replace(Regex("\n•\\s+"), "\n• ")
        .replace(Regex("\n{3,}"), "\n\n").trim()

    private fun seconds(date: String): Long? = runCatching {
        OffsetDateTime.parse(date.replace(Regex("([+-]\\d\\d)(\\d\\d)$"), "$1:$2")).toEpochSecond()
    }.getOrNull()

    private fun names(list: List<JsonElement>?) = list.orEmpty().mapNotNull { it.o?.str("name") }.take(3).joinToString(", ")

    private val JsonElement.o get() = this as? JsonObject
    private val JsonElement.int get() = (this as? JsonPrimitive)?.content?.toIntOrNull()
    private fun JsonObject.obj(key: String) = this[key] as? JsonObject
    private fun JsonObject.arr(key: String): List<JsonElement> = (this[key] as? JsonArray).orEmpty()
    private fun JsonObject.str(key: String) = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun JsonObject.long(key: String) = (this[key] as? JsonPrimitive)?.content?.toDoubleOrNull()?.toLong()
    private fun JsonObject.int(key: String) = long(key)?.toInt()
    private fun JsonObject.bool(key: String) = (this[key] as? JsonPrimitive)?.content?.toBooleanStrictOrNull()
}
