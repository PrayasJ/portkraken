package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.LibraryOrder
import io.github.prayasj.portkraken.core.library.LibraryOrder.Game
import io.github.prayasj.portkraken.core.library.LibraryOrder.Section
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LibraryOrderTest {
    private fun game(
        name: String, installed: Boolean = false, owned: Boolean = false, favorite: Boolean = false,
        played: Int? = null, popularity: Double = 0.0,
    ) = Game(name, name, installed, owned, favorite, played, popularity)

    @Test
    fun readyThenYoursThenPopularThenTheRest() {
        val sections = LibraryOrder.sections(
            listOf(
                game("Zed"), game("Known", popularity = 3.0), game("Bought", owned = true),
                game("Here", installed = true), game("Alpha"),
            ),
        )
        assertEquals(
            listOf(
                Section.READY to listOf("Here"), Section.YOURS to listOf("Bought"),
                Section.POPULAR to listOf("Known"), Section.REST to listOf("Alpha", "Zed"),
            ),
            sections,
        )
    }

    @Test
    fun whatWasPlayedLastLeadsAndFavouritesLeadTheRest() {
        val sections = LibraryOrder.sections(
            listOf(
                game("Never", installed = true, popularity = 9.0), game("Before", installed = true, played = 1),
                game("Latest", installed = true, played = 0), game("Liked", owned = true, popularity = 5.0),
                game("Starred", favorite = true),
            ),
        )
        assertEquals(listOf("Latest", "Before", "Never"), sections[0].second)
        assertEquals(listOf("Starred", "Liked"), sections[1].second)
    }

    @Test
    fun onlySoManyAreCalledPopular() {
        val many = (1..LibraryOrder.POPULAR_SHOWN + 5).map { game("G%02d".format(it), popularity = it.toDouble()) }
        val sections = LibraryOrder.sections(many)
        assertEquals(LibraryOrder.POPULAR_SHOWN, sections[0].second.size)
        assertEquals(listOf("G01", "G02", "G03", "G04", "G05"), sections[1].second)
    }

    @Test
    fun praiseAndCountBothMatter() {
        assertTrue(LibraryOrder.popularity(10_000, 0.9) > LibraryOrder.popularity(10_000, 0.4))
        assertTrue(LibraryOrder.popularity(100_000) > LibraryOrder.popularity(100))
        assertEquals(0.0, LibraryOrder.popularity(0))
    }
}
