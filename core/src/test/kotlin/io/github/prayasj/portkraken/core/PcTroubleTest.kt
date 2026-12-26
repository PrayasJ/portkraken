package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcChoices
import io.github.prayasj.portkraken.core.library.PcRun
import io.github.prayasj.portkraken.core.library.PcRun.Cause
import io.github.prayasj.portkraken.core.library.PcTrouble
import io.github.prayasj.portkraken.core.library.PcTrouble.Way
import io.github.prayasj.portkraken.core.library.SteamCore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PcTroubleTest {
    private val fine = PcRun(window = true, picture = true, frozen = false, byPlayer = true, seconds = 600)

    @Test fun `a game that was played is left alone`() {
        assertNull(PcTrouble.of(fine))
        // It quit from its own menu, however soon.
        assertNull(PcTrouble.of(fine.copy(byPlayer = false, seconds = 20)))
        // The log names a missing library, and it ran without.
        assertNull(PcTrouble.of(fine.copy(cause = Cause.LIBRARY)))
        assertNull(PcTrouble.of(fine.copy(cause = Cause.GRAPHICS, byPlayer = false)))
        // Ending a game can look like a crash.
        assertNull(PcTrouble.of(fine.copy(cause = Cause.CRASH)))
    }

    @Test fun `a player who leaves at once changed their mind`() {
        assertNull(PcTrouble.of(PcRun(window = false, picture = false, frozen = false, byPlayer = true, seconds = 8)))
    }

    @Test fun `an old game without 3D graphics shows no frames, and is fine`() {
        assertNull(PcTrouble.of(fine.copy(picture = false)))
        assertNull(PcTrouble.of(fine.copy(picture = false, byPlayer = false)))
    }

    @Test fun `each kind of trouble is told apart`() {
        val none = PcRun(window = false, picture = false, frozen = false, byPlayer = false, seconds = 5)
        assertEquals(PcTrouble.NOT_OPENED, PcTrouble.of(none))
        assertEquals(PcTrouble.NOT_OPENED, PcTrouble.of(none.copy(byPlayer = true, seconds = 40)))
        assertEquals(PcTrouble.CLOSED, PcTrouble.of(none.copy(window = true)))
        assertEquals(PcTrouble.NET, PcTrouble.of(none.copy(cause = Cause.NET)))
        assertEquals(PcTrouble.LIBRARY, PcTrouble.of(none.copy(cause = Cause.LIBRARY)))
        assertEquals(PcTrouble.STEAM, PcTrouble.of(none.copy(steam = true)))
        assertEquals(PcTrouble.LIBRARY, PcTrouble.of(none.copy(steam = true, cause = Cause.LIBRARY)))
        assertNull(PcTrouble.of(fine.copy(steam = true)))
        assertEquals(PcTrouble.NO_PICTURE, PcTrouble.of(fine.copy(frozen = true)))
        assertEquals(PcTrouble.NO_PICTURE, PcTrouble.of(none.copy(window = true, byPlayer = true, cause = Cause.GRAPHICS)))
        assertEquals(PcTrouble.CRASHED, PcTrouble.of(fine.copy(byPlayer = false, cause = Cause.CRASH)))
        assertEquals(PcTrouble.MEMORY, PcTrouble.of(fine.copy(byPlayer = false, cause = Cause.MEMORY)))
    }

    @Test fun `Steam beside the game has its own troubles`() {
        val none = PcRun(window = false, picture = false, frozen = false, byPlayer = false, seconds = 70, steam = true)
        assertEquals(PcTrouble.STEAM_SILENT, PcTrouble.of(none.copy(beside = SteamCore.Said.NO_ANSWER)))
        assertEquals(PcTrouble.STEAM_NOT_OWNED, PcTrouble.of(none.copy(beside = SteamCore.Said.NOT_OWNED)))
        // It ran beside Steam, so Steam isn't what it missed.
        assertEquals(PcTrouble.CLOSED, PcTrouble.of(none.copy(window = true, seconds = 9, beside = SteamCore.Said.STARTED)))
        assertEquals(listOf(Way.WITH_STEAM, Way.AGAIN), PcTrouble.CLOSED.ways(smaller = false, otherProgram = false, fix = false, steam = true))
    }

    @Test fun `only what can be tried is offered`() {
        assertEquals(listOf(Way.SMALLER, Way.WITHOUT_FIX, Way.OTHER_PROGRAM, Way.AGAIN), PcTrouble.NO_PICTURE.ways(smaller = true, otherProgram = true, fix = true))
        assertEquals(listOf(Way.OTHER_PROGRAM, Way.SMALLER, Way.AGAIN), PcTrouble.CLOSED.ways(smaller = true, otherProgram = true, fix = false))
        assertEquals(listOf(Way.AGAIN), PcTrouble.NET.ways(smaller = true, otherProgram = false, fix = false))
        assertEquals(listOf(Way.AGAIN), PcTrouble.STEAM.ways(smaller = true, otherProgram = false, fix = true))
    }

    @Test fun `choices are kept, and nonsense is no choice`() {
        val mine = PcChoices(size = "1120x720", args = "-name \"a b\"", fix = false)
        assertEquals(mine, PcChoices.read(mine.write()))
        assertEquals(PcChoices(), PcChoices.read(null))
        assertEquals(PcChoices(), PcChoices.read("not json"))
    }
}
