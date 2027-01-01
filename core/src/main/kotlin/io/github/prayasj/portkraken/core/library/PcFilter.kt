package io.github.prayasj.portkraken.core.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.ZoneOffset

enum class PcSort { NAME, SCORE, POPULAR, NEWEST, OLDEST, SMALLEST, BIGGEST }

/** Sizes to download, in GB: from [from] up to, not including, [until]. */
enum class PcSize(val from: Int, val until: Int) { TINY(0, 1), SMALL(1, 5), MEDIUM(5, 20), BIG(20, 60), HUGE(60, Int.MAX_VALUE) }

/** When a game came out. */
enum class PcAge(val from: Int, val until: Int) { OLD(0, 2000), Y2000(2000, 2010), Y2010(2010, 2015), Y2015(2015, 2020), Y2020(2020, 9999) }

/** A game as the filters see it. */
data class PcEntry(val key: String, val title: String, val store: String, val installed: Boolean, val info: GameInfo?,
    val favorite: Boolean = false, /** The ids of the player's collections it is in. */ val lists: Set<String> = emptySet(),
    /** Shared by the player's Steam family, not their own. */ val family: Boolean = false)

/**
 * What the player asked of their PC games. Several stores, sizes or years add up; every genre, tag
 * and mode picked must be there, and none of [without].
 */
@Serializable
data class PcFilter(
    val stores: Set<String> = emptySet(),
    val with: Set<String> = emptySet(),
    val without: Set<String> = emptySet(),
    val modes: Set<String> = emptySet(),
    val controller: Boolean = false,
    val installed: Boolean = false,
    val favorites: Boolean = false,
    /** Only the family's games (true), only the player's own (false), or both (null). */
    val family: Boolean? = null,
    /** One of the player's collections, by its id. */
    val list: String = "",
    val sizes: Set<PcSize> = emptySet(),
    val ages: Set<PcAge> = emptySet(),
    /** Lowest percentage of good reviews. */
    val score: Int = 0,
    val sort: PcSort = PcSort.NAME,
) {
    /** How many conditions are on. */
    val count: Int get() = stores.size + with.size + without.size + modes.size + sizes.size + ages.size +
        listOf(controller, installed, favorites, family != null, list.isNotEmpty(), score > 0).count { it }

    fun accepts(g: PcEntry): Boolean {
        if (stores.isNotEmpty() && g.store !in stores || installed && !g.installed) return false
        if (family != null && g.family != family) return false
        if (favorites && !g.favorite || list.isNotEmpty() && list !in g.lists) return false
        if (with.isEmpty() && without.isEmpty() && modes.isEmpty() && !controller && sizes.isEmpty() && ages.isEmpty() && score == 0) return true
        val i = g.info ?: return false
        val named = i.genres.toSet() + i.tags
        return named.containsAll(with) && without.none { it in named } && i.modes.containsAll(modes) && (!controller || i.controller > 0) &&
            (sizes.isEmpty() || i.bytes > 0 && sizes.any { (i.bytes / GB).toInt() in it.from until it.until }) &&
            (ages.isEmpty() || i.released != 0L && ages.any { yearOf(i.released) in it.from until it.until }) &&
            (score == 0 || i.reviews >= ENOUGH_REVIEWS && i.score >= score)
    }

    /** [games] that pass, in order; games that lack what they are sorted by go last. */
    fun apply(games: List<PcEntry>): List<PcEntry> = games.filter(::accepts).sortedWith(order().thenBy { it.title.lowercase() })

    private fun order(): Comparator<PcEntry> {
        fun by(down: Boolean, value: (GameInfo) -> Long): Comparator<PcEntry> = Comparator { a, b ->
            // Below 0: the store was asked and doesn't say, so it isn't known either.
            val x = a.info?.let(value)?.coerceAtLeast(0) ?: 0; val y = b.info?.let(value)?.coerceAtLeast(0) ?: 0
            when {
                x == y -> 0
                x == 0L -> 1
                y == 0L -> -1
                else -> if (down) y.compareTo(x) else x.compareTo(y)
            }
        }
        return when (sort) {
            PcSort.NAME -> Comparator { _, _ -> 0 }
            PcSort.SCORE -> by(true) { if (it.reviews >= ENOUGH_REVIEWS) it.score.toLong() else 0 }
            PcSort.POPULAR -> by(true) { it.reviews.toLong() }
            PcSort.NEWEST -> by(true) { it.released }
            PcSort.OLDEST -> by(false) { it.released }
            PcSort.SMALLEST -> by(false) { it.bytes }
            PcSort.BIGGEST -> by(true) { it.bytes }
        }
    }

    fun encode(): String = Json.encodeToString(serializer(), this)

    companion object {
        fun decode(text: String): PcFilter = runCatching { Json.decodeFromString(serializer(), text) }.getOrDefault(PcFilter())

        private const val GB = 1_000_000_000L
        /** Fewer reviews say little. */
        const val ENOUGH_REVIEWS = 10

        fun yearOf(seconds: Long): Int = Instant.ofEpochSecond(seconds).atZone(ZoneOffset.UTC).year

        /** The genres and the other tags among [games], the most common first, with how many have each. */
        fun genres(games: List<PcEntry>): List<Pair<String, Int>> = counted(games) { it.genres }
        fun tags(games: List<PcEntry>): List<Pair<String, Int>> = counted(games) { i -> i.tags.filter { it !in StoreInfo.GENRES } }
        fun modes(games: List<PcEntry>): List<Pair<String, Int>> = counted(games) { it.modes }

        private fun counted(games: List<PcEntry>, of: (GameInfo) -> List<String>) =
            games.flatMap { g -> g.info?.let(of).orEmpty() }.groupingBy { it }.eachCount().toList().sortedWith(compareBy({ -it.second }, { it.first }))
    }
}
