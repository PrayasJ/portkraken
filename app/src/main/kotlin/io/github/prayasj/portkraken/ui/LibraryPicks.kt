package io.github.prayasj.portkraken.ui

import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.library.GameInfo
import io.github.prayasj.portkraken.core.library.PcEntry
import io.github.prayasj.portkraken.core.library.PcFilter
import io.github.prayasj.portkraken.core.library.PcSize
import io.github.prayasj.portkraken.core.library.PcSort

/**
 * What was picked in the library's Filters panel, for ports and PC games alike. Platforms, port
 * types, sizes and years add up among themselves; everything else must all hold.
 */
internal data class LibraryPicks(
    /** "" for every game, [PORTS] for the ports alone, or a store's id. */
    val store: String = "",
    val only: Set<Filter> = emptySet(),
    val types: Set<String> = emptySet(),
    val platforms: Set<String> = emptySet(),
    /** Genres, tags, players, sizes, reviews, years, family, collection, and the orders only PC games have. */
    val pc: PcFilter = PcFilter(),
) {
    /** Whether the whole library shows, in whatever order. */
    val none: Boolean get() = this == LibraryPicks(pc = PcFilter(sort = pc.sort))

    /**
     * Whether [port] passes everything but [only] and [platforms], which the library looks at itself.
     * [owned] are the ports the player has in [store], [listed] those of the picked collection.
     */
    fun accepts(port: Port, owned: Set<String>, genreNames: Map<String, String>, listed: Set<String>): Boolean {
        if (store.isNotEmpty() && store != PORTS && port.id !in owned) return false
        if (types.isNotEmpty() && port.type !in types) return false
        // What the catalog doesn't say of a port (players, reviews, year) leaves it out when asked for.
        val info = GameInfo(genres = port.genres.mapNotNull(genreNames::get), bytes = port.bytes)
        val list = pc.list
        return pc.copy(stores = emptySet()).accepts(
            PcEntry(port.id, port.name, "", false, info, lists = if (list.isNotEmpty() && port.id in listed) setOf(list) else emptySet()),
        )
    }

    /** Whether a PC game passes; [only] knows which games are on the device and which are favourites. */
    fun accepts(game: PcEntry): Boolean {
        if (types.isNotEmpty() || platforms.isNotEmpty() || store == PORTS || store.isNotEmpty() && game.store != store) return false
        val kept = only.all {
            when (it) {
                Filter.ALL -> true
                Filter.INSTALLED, Filter.READY -> game.installed
                Filter.FAVORITES -> game.favorite
                else -> false
            }
        }
        return kept && pc.copy(stores = emptySet()).accepts(game)
    }

    /** [games] that pass, in the order picked: as they came when it is by name. */
    fun apply(games: List<PcEntry>): List<PcEntry> {
        val kept = games.filter(::accepts)
        return if (pc.sort == PcSort.NAME) kept else PcFilter(sort = pc.sort).apply(kept)
    }

    fun sized(size: PcSize) = copy(pc = pc.copy(sizes = pc.sizes.flip(size)))

    /** A line for each kind; [pc] keeps its own form, which is one line. */
    fun encode(): String = listOf(store, only.joinToString(",") { it.name }, types.joinToString(","), platforms.joinToString(","), pc.encode()).joinToString("\n")

    companion object {
        const val PORTS = "ports"

        fun decode(text: String): LibraryPicks {
            val lines = text.split("\n", limit = 5)
            if (lines.size < 5) return LibraryPicks()
            fun names(line: String) = line.split(",").filter { it.isNotEmpty() }.toSet()
            val only = names(lines[1]).mapNotNull { name -> Filter.entries.firstOrNull { it.name == name } }.toSet()
            return LibraryPicks(lines[0], only, names(lines[2]), names(lines[3]), PcFilter.decode(lines[4]))
        }
    }
}

/** What there is to download for the version the port's page suggests; 0 when the catalog doesn't say. */
internal val Port.bytes: Long get() = recommendedFork?.release?.asset?.size ?: 0

internal fun <T> Set<T>.flip(item: T): Set<T> = if (item in this) this - item else this + item
