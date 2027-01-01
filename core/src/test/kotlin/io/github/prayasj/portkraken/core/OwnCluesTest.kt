package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.OwnClues
import io.github.prayasj.portkraken.core.library.OwnGame
import io.github.prayasj.portkraken.core.library.OwnGames
import io.github.prayasj.portkraken.core.library.StoreInfo
import kotlin.test.Test
import kotlin.test.assertEquals

class OwnCluesTest {
    @Test
    fun `a folder's name is not the only name asked for`() {
        val files = listOf("Blasphemous.exe", "Blasphemous_Data/app.info")
        val clues = OwnClues.read(files, "Blasph v4.0.67 GOG", "Blasphemous.exe") { "TheGameKitchen\nBlasphemous" }
        assertEquals(0, clues.steam)
        assertEquals(listOf("Blasph v4.0.67 GOG", "Blasph", "Blasphemous"), clues.titles)
    }

    @Test
    fun `the stores' own files say which game it is`() {
        val files = mapOf(
            "steam_appid.txt" to "774361\n",
            "goggame-2.info" to """{"gameId":"2","rootGameId":"1","name":"Soundtrack"}""",
            "goggame-1.info" to """{"gameId":"1","rootGameId":"1","name":"Blasphemous"}""",
        )
        val clues = OwnClues.read(files.keys.toList(), "game", "bin/Game-Win64-Shipping.exe", files::get)
        assertEquals(774361, clues.steam)
        assertEquals("1", clues.gog)
        assertEquals(listOf("Blasphemous"), clues.titles)
    }

    @Test
    fun `the sample game's number says nothing`() {
        assertEquals(0, OwnClues.read(listOf("steam_appid.txt"), "Some Game", "a.exe") { "480" }.steam)
    }

    @Test
    fun `a search offers only games`() {
        val body = """{"items":[{"type":"app","id":774361,"name":"Blasphemous","tiny_image":"https://x/i.jpg"},{"type":"sub","id":1,"name":"Bundle"}]}"""
        assertEquals(listOf(StoreInfo.Found(774361, "Blasphemous", "https://x/i.jpg")), StoreInfo.searched(body))
    }

    @Test
    fun `a matched game takes its name, and gives it back`() {
        val game = OwnGame("1", "DB.Fighter Z", "DB.Fighter Z (1)")
        val found = OwnGames.named(game, "DRAGON BALL FighterZ™", renamed = false)
        assertEquals("DRAGON BALL FighterZ", found.title)
        assertEquals(game, OwnGames.named(found, "", renamed = true))
        assertEquals("Other", OwnGames.named(found, "Other", renamed = true).title)
        assertEquals(game, OwnGames.named(game, "Other", renamed = true))
    }
}
