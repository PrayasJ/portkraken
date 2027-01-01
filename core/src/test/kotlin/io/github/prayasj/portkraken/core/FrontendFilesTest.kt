package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.frontend.FrontendFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FrontendFilesTest {
    private fun count(text: String, part: String) = text.split(part).size - 1

    @Test
    fun fileNamesAreSafe() {
        assertEquals("Punch Club 2 Fast Forward", FrontendFiles.fileName("Punch Club 2: Fast Forward"))
        assertEquals("hack", FrontendFiles.fileName("../hack"))
        assertEquals("Game", FrontendFiles.fileName("???"))
    }

    @Test
    fun esSystemsKeepsThePlayersOwn() {
        val own = "<?xml version=\"1.0\"?>\n<systemList>\n    <system>\n        <name>mine</name>\n    </system>\n</systemList>\n"
        val once = FrontendFiles.esSystems(own, "/a/games")!!
        assertTrue("<name>mine</name>" in once)
        assertTrue("<path>/a/games</path>" in once)
        val twice = FrontendFiles.esSystems(once, "/b & c")!!
        assertEquals(1, count(twice, "<name>portkraken</name>"))
        assertTrue("<name>mine</name>" in twice)
        assertTrue("<path>/b &amp; c</path>" in twice)
    }

    @Test
    fun aFileWeCannotReadIsLeftAlone() {
        assertNull(FrontendFiles.esFindRules("not xml", "a/b"))
    }

    @Test
    fun findRulesAreReplacedNotRepeated() {
        val once = FrontendFiles.esFindRules(null, "old/Main")!!
        val twice = FrontendFiles.esFindRules(once, "new/Main")!!
        assertEquals(1, count(twice, "<emulator "))
        assertTrue("new/Main" in twice)
    }

    @Test
    fun pegasusKeepsOtherGames() {
        var text = FrontendFiles.pegasus(null, "One", "One.portkraken", "a/b", "portkraken://pc/steam:1")
        text = FrontendFiles.pegasus(text, "Two", "Two.portkraken", "a/b", "portkraken://pc/gog:2")
        text = FrontendFiles.pegasus(text, "One", "One.portkraken", "a/b", "portkraken://pc/steam:1")
        assertEquals(2, count(text, "game: "))
        assertEquals(1, count(text, "collection: "))
    }
}
