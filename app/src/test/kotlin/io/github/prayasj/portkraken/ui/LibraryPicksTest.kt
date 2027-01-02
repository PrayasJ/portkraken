package io.github.prayasj.portkraken.ui

import io.github.prayasj.portkraken.core.library.GameInfo
import io.github.prayasj.portkraken.core.library.PcEntry
import io.github.prayasj.portkraken.core.library.PcFilter
import io.github.prayasj.portkraken.core.library.PcSort
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPicksTest {
    private val game = PcEntry("steam:1", "A", "steam", false, GameInfo(genres = listOf("Action"), score = 90, reviews = 100))

    @Test fun whatOnlyPortsHaveLeavesPcGamesOut() {
        assertTrue(LibraryPicks().accepts(game))
        assertTrue(LibraryPicks(store = "steam").accepts(game))
        assertFalse(LibraryPicks(store = LibraryPicks.PORTS).accepts(game))
        assertFalse(LibraryPicks(platforms = setOf("n64")).accepts(game))
        assertFalse(LibraryPicks(types = setOf("recomp")).accepts(game))
        assertFalse(LibraryPicks(only = setOf(Filter.DUAL_SCREEN)).accepts(game))
        assertFalse(LibraryPicks(only = setOf(Filter.INSTALLED)).accepts(game))
        assertTrue(LibraryPicks(only = setOf(Filter.INSTALLED)).accepts(game.copy(installed = true)))
    }

    @Test fun aPcOrderSortsAndKeepsTheRest() {
        val other = game.copy(key = "gog:2", title = "B", store = "gog", info = GameInfo(score = 95, reviews = 100))
        val picks = LibraryPicks(pc = PcFilter(sort = PcSort.SCORE))
        assertTrue(picks.none)
        assertEquals(listOf(other, game), picks.apply(listOf(game, other)))
        assertFalse(picks.copy(store = "gog").none)
    }

    @Test fun picksAreKept() {
        val picks = LibraryPicks(store = "gog", only = setOf(Filter.NEW), platforms = setOf("ps2"), pc = PcFilter(with = setOf("RPG")))
        assertEquals(picks, LibraryPicks.decode(picks.encode()))
        assertEquals(LibraryPicks(), LibraryPicks.decode(""))
    }
}
