package io.github.prayasj.portkraken.core.store

import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** A game a store gives away for a while. [claim] is the store's own page where the player takes it. */
data class Giveaway(val store: String, val id: String, val title: String, val cover: String, val from: Long, val until: Long, val claim: String, /** Epic's number for the game. */ val namespace: String = "") {
    val key: String get() = "$store:$id"
}

/** Reads what Epic and GOG say on their public pages about the games they give away now. */
object Giveaways {
    const val EPIC = "epic"
    const val GOG = "gog"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val SLUG = Regex("[0-9a-zA-Z][0-9a-zA-Z-]{0,127}")
    private val ID = Regex("[0-9a-zA-Z_-]{1,64}")

    /** Epic's `freeGamesPromotions`, at [now] (epoch ms). */
    fun epic(text: String, now: Long): List<Giveaway> = parse(text)?.path("data", "Catalog", "searchStore")?.list("elements").orEmpty().mapNotNull { element ->
        val game = element as? JsonObject ?: return@mapNotNull null
        val id = game.text("id").takeIf(ID::matches) ?: return@mapNotNull null
        val namespace = game.text("namespace").takeIf(ID::matches) ?: return@mapNotNull null
        val title = game.text("title").ifEmpty { return@mapNotNull null }
        val offer = game.path("promotions")?.list("promotionalOffers").orEmpty().flatMap { (it as? JsonObject)?.list("promotionalOffers").orEmpty() }.filterIsInstance<JsonObject>()
            .firstOrNull { o -> o.path("discountSetting")?.text("discountPercentage") == "0" && now >= time(o.text("startDate")) && now < time(o.text("endDate")) } ?: return@mapNotNull null
        // Zero with a discount of nothing is a game that always is free, or not on sale yet.
        if (game.path("price", "totalPrice")?.text("discountPrice") != "0") return@mapNotNull null
        val images = game.list("keyImages").filterIsInstance<JsonObject>().associate { it.text("type") to it.text("url") }
        val cover = listOf("OfferImageTall", "DieselStoreFrontTall", "Thumbnail", "OfferImageWide").firstNotNullOfOrNull { images[it]?.takeIf(::https) }.orEmpty()
        Giveaway(EPIC, id, title, cover, time(offer.text("startDate")), time(offer.text("endDate")), epicPage(game), namespace)
    }

    /** The game's own page in Epic's store. A surprise game may be listed without one: then the page with all free games. */
    private fun epicPage(game: JsonObject): String {
        fun first(mappings: List<kotlinx.serialization.json.JsonElement>) = mappings.filterIsInstance<JsonObject>().map { it.text("pageSlug") }
        val slug = (first(game.list("offerMappings")) + first(game.path("catalogNs")?.list("mappings").orEmpty()) + game.text("productSlug"))
            .map { it.removeSuffix("/home") }.firstOrNull(SLUG::matches)
        return "https://store.epicgames.com/en-US/" + if (slug != null) "p/$slug" else "free-games"
    }

    /** The place of the giveaway on GOG's front page (`sections.gog.com/v1/pages/2f`), or null while there is none. */
    fun gogSection(text: String): String? = parse(text)?.list("sections").orEmpty().filterIsInstance<JsonObject>()
        .firstOrNull { it.text("sectionType") == "GIVEAWAY_SECTION" }?.text("sectionId")?.takeIf(ID::matches)

    /** That section itself. */
    fun gog(text: String, now: Long): Giveaway? {
        val properties = parse(text)?.path("properties") ?: return null
        val product = properties.path("product") ?: return null
        val id = product.text("id").takeIf { it.isNotEmpty() && it.all(Char::isDigit) } ?: return null
        val until = time(properties.text("endDate"))
        if (until <= now) return null
        val title = product.text("title").ifEmpty { return null }
        return Giveaway(GOG, id, title, product.text("coverVertical").takeIf(::https).orEmpty(), 0, until, "https://www.gog.com/en#giveaway")
    }

    /** Those of [all] to tell of: not [told] yet, and not in the player's library. */
    fun news(all: List<Giveaway>, told: Set<String>, owned: (Giveaway) -> Boolean): List<Giveaway> = all.filter { it.key !in told && !owned(it) }

    private fun https(url: String) = url.startsWith("https://")
    private fun time(text: String): Long = try { Instant.parse(text).toEpochMilli() } catch (_: DateTimeParseException) {
        try { OffsetDateTime.parse(text).toInstant().toEpochMilli() } catch (_: DateTimeParseException) { 0 }
    }

    private fun parse(text: String): JsonObject? = try { json.parseToJsonElement(text) as? JsonObject } catch (_: SerializationException) { null }
    private fun JsonObject.path(vararg names: String): JsonObject? = names.fold(this as JsonObject?) { at, name -> at?.get(name) as? JsonObject }
    private fun JsonObject.list(name: String): List<kotlinx.serialization.json.JsonElement> = (this[name] as? JsonArray).orEmpty()
    private fun JsonObject.text(name: String): String = (this[name] as? JsonPrimitive)?.contentOrNull.orEmpty()
}
