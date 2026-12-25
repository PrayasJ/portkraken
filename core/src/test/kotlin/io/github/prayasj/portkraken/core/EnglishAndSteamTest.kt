package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.catalog.EnglishTexts
import io.github.prayasj.portkraken.core.steam.SteamIds
import kotlin.test.Test
import kotlin.test.assertEquals

class EnglishAndSteamTest {
    @Test fun spanishTextsOfTheCatalogComeInEnglish() {
        assertEquals("Outlast files for Windows (GOG or Steam)", EnglishTexts.of("Archivos de Outlast para Windows (GOG o Steam)"))
        assertEquals("Linux version files of Outlast", EnglishTexts.of("Linux version files of Outlast"))
    }

    @Test fun gamesTheCatalogDoesNotLinkAreKnownOnSteam() {
        assertEquals(391540L, SteamIds.GAMES["underdroid"])
        // Two ports may be of one game, but an id is never a leftover zero.
        assertEquals(emptyList(), SteamIds.GAMES.filterValues { it <= 0 }.keys.toList())
    }
}
