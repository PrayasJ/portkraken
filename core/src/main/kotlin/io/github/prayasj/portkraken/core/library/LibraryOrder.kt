package io.github.prayasj.portkraken.core.library

import kotlin.math.log10

/**
 * The library's own way of showing games, instead of one list by name: what can be played now, then
 * what is the player's, then what many people like, then the rest.
 */
object LibraryOrder {
    enum class Section { READY, YOURS, POPULAR, REST }

    /** What the order knows of a game. [played] is its place among those played last, 0 the latest. */
    data class Game<T>(
        val item: T,
        val name: String,
        val installed: Boolean = false,
        val owned: Boolean = false,
        val favorite: Boolean = false,
        val played: Int? = null,
        val popularity: Double = 0.0,
    )

    /** How many of the games that aren't the player's are shown as popular. */
    const val POPULAR_SHOWN = 30

    /**
     * How liked a game is, from how often it was fetched or reviewed ([count]) and how good it was
     * found, 0 to 1 ([praise]; null when nobody said). Counts weigh by their size, not one by one.
     */
    fun popularity(count: Long, praise: Double? = null): Double = log10(count.coerceAtLeast(0) + 1.0) * (0.5 + (praise ?: 0.5))

    /** [games] by section, each section in its order; sections with nothing are left out. */
    fun <T> sections(games: List<Game<T>>): List<Pair<Section, List<T>>> {
        val name = compareBy<Game<T>, String>(String.CASE_INSENSITIVE_ORDER) { it.name }
        // Favourites lead, then the better liked.
        val liked = compareByDescending<Game<T>> { it.favorite }.thenByDescending { it.popularity }.then(name)
        val ready = games.filter { it.installed }
            .sortedWith(compareBy<Game<T>> { it.played ?: Int.MAX_VALUE }.then(liked))
        val yours = games.filter { !it.installed && (it.owned || it.favorite) }.sortedWith(liked)
        val others = games.filter { !it.installed && !it.owned && !it.favorite }
        val popular = others.filter { it.popularity > 0 }.sortedWith(liked).take(POPULAR_SHOWN)
        val shown = popular.mapTo(HashSet()) { it.item }
        val rest = others.filter { it.item !in shown }.sortedWith(name)
        return listOf(Section.READY to ready, Section.YOURS to yours, Section.POPULAR to popular, Section.REST to rest)
            .filter { it.second.isNotEmpty() }
            .map { (section, of) -> section to of.map { it.item } }
    }
}
