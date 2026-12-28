package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.FolderMove
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FolderMoveTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var root: File
    private lateinit var card: File
    private lateinit var move: FolderMove
    private val game get() = File(root, "Game (1)")

    @Before fun put() {
        root = temp.newFolder("games")
        card = temp.newFolder("card")
        move = FolderMove(root)
        File(game, "data/empty").mkdirs()
        File(game, "game.exe").writeText("program")
        File(game, "data/a.pak").writeText("x".repeat(3_000_000))
        File(game, "data/a.pak").setLastModified(1_000_000_000_000)
    }

    private fun all(dir: File) = dir.walkTopDown().map { it.relativeTo(dir).path to if (it.isFile) it.length() else -1 }.toMap()

    @Test fun `there and back, always at the same path`() {
        val before = all(game)
        move.out(game.name, card) { true }
        assertEquals(before, all(game))
        assertEquals(File(card, game.name), move.away(game.name))
        assertEquals(1_000_000_000_000, File(game, "data/a.pak").lastModified())
        assertEquals(listOf(game.name), root.list()!!.toList())
        File(game, "save").writeText("later")
        move.back(game.name) { true }
        assertNull(move.away(game.name))
        assertEquals(before + ("save" to 5L), all(game))
        assertEquals(0, card.list()!!.size)
    }

    @Test fun `stopped on the way it stays where it was`() {
        val before = all(game)
        assertFailsWith<FolderMove.Stopped> { move.out(game.name, card) { it < 1_000_000 } }
        assertEquals(before, all(game))
        assertEquals(0, card.list()!!.size)
        move.out(game.name, card) { true }
        assertFailsWith<FolderMove.Stopped> { move.back(game.name) { it < 1_000_000 } }
        assertEquals(before, all(game))
        assertEquals(File(card, game.name), move.away(game.name))
    }

    @Test fun `deleting takes both, and without the card only the link`() {
        move.out(game.name, card) { true }
        move.delete(game.name)
        assertEquals(0, root.list()!!.size + card.list()!!.size)
        put2()
        move.out(game.name, card) { true }
        File(card, game.name).deleteRecursively()
        assertFalse(game.exists())
        assertFailsWith<IOException> { move.back(game.name) { true } }
        assertEquals(File(card, game.name), move.away(game.name))
        move.delete(game.name)
        assertEquals(0, root.list()!!.size)
    }

    private fun put2() { game.mkdirs(); File(game, "game.exe").writeText("program") }

    @Test fun `what was cut off is put right`() {
        game.renameTo(File(root, ".moved-${game.name}"))
        File(root, ".moving-Other").mkdirs()
        move.tidy()
        assertTrue(File(game, "game.exe").isFile)
        assertEquals(listOf(game.name), root.list()!!.toList())
        File(root, ".moved-${game.name}").mkdirs()
        move.tidy()
        assertEquals(listOf(game.name), root.list()!!.toList())
    }
}
