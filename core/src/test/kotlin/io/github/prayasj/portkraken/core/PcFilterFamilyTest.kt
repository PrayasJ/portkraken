package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcEntry
import io.github.prayasj.portkraken.core.library.PcFilter
import org.junit.Assert.assertEquals
import org.junit.Test

class PcFilterFamilyTest {
    private val games = listOf(
        PcEntry("steam:1", "Own", "steam", false, null),
        PcEntry("steam:2", "Shared", "steam", false, null, family = true),
    )

    @Test fun familyGamesCanBeToldApart() {
        assertEquals(listOf("Own", "Shared"), PcFilter().apply(games).map { it.title })
        assertEquals(listOf("Own"), PcFilter(family = false).apply(games).map { it.title })
        assertEquals(listOf("Shared"), PcFilter.decode(PcFilter(family = true).encode()).apply(games).map { it.title })
        assertEquals(1, PcFilter(family = false).count)
    }
}
