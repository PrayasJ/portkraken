package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcChoices
import io.github.prayasj.portkraken.core.library.PcHelp
import io.github.prayasj.portkraken.core.library.PcHelpFacts
import io.github.prayasj.portkraken.core.library.PcHelper
import io.github.prayasj.portkraken.core.library.PcKept
import io.github.prayasj.portkraken.core.library.PcStep
import io.github.prayasj.portkraken.core.library.PcStep.Change
import io.github.prayasj.portkraken.core.library.PcTrouble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PcHelperTest {
    private val all = PcHelpFacts(smaller = "1280x720", programs = listOf("a.exe", "b.exe", "c.exe"), fix = true, olderDxvk = true, steam = true)
    private val odd = PcChoices(fastCpu = true, generate = true, cheats = true, args = "-x")

    private fun changes(steps: List<PcStep>) = steps.map { it.change }

    @Test fun eachStepChangesOneThing() {
        val steps = PcHelper.steps(odd, all, null)
        assertEquals(Change.entries.toSet(), changes(steps).toSet())
        for (step in steps) {
            val now = step.apply(odd)
            val differs = listOf(
                now.size != odd.size, now.args != odd.args, now.fix != odd.fix, now.generate != odd.generate, now.steam != odd.steam,
                now.cheats != odd.cheats, now.crashFix != odd.crashFix, now.fastCpu != odd.fastCpu, now.plainD3d != odd.plainD3d,
            ).count { it }
            assertEquals(step.toString(), if (step.change == Change.PROGRAM) 0 else 1, differs)
        }
    }

    @Test fun whatIsAlreadySafeIsNotOffered() {
        assertEquals(listOf(Change.CRASH_FIX), changes(PcHelper.steps(PcChoices(), PcHelpFacts(), null)))
        assertEquals("false", PcHelper.steps(PcChoices(crashFix = true), PcHelpFacts(), null).single().value)
    }

    @Test fun whatWentWrongDecidesTheOrder() {
        assertEquals(Change.STEAM, PcHelper.steps(odd, all, PcTrouble.CLOSED).first().change)
        assertEquals(Change.D3D, PcHelper.steps(odd, all, PcTrouble.NO_PICTURE).first().change)
        assertEquals(listOf(Change.PROGRAM, Change.PROGRAM, Change.FIX), changes(PcHelper.steps(odd, all, PcTrouble.NET)))
        for (none in listOf(PcTrouble.MEMORY, PcTrouble.STEAM_SILENT, PcTrouble.STEAM_NOT_OWNED)) assertTrue(PcHelper.steps(odd, all, none).isEmpty())
    }

    @Test fun anAntiCheatGameIsStartedAsItWas() {
        val steps = changes(PcHelper.steps(odd, all.copy(guarded = true), null))
        assertTrue(Change.PROGRAM !in steps && Change.STEAM !in steps)
    }

    @Test fun triedAndSkippedAreNotOfferedAgain() {
        val steps = PcHelper.steps(PcChoices(), PcHelpFacts(smaller = "1280x720", programs = listOf("a.exe", "b.exe")), null)
        var help = PcHelp().started(steps[0])
        assertEquals(steps[0], help.trying)
        assertEquals(steps[1], help.next(steps))
        // Another size is the same try; another program is not.
        help = help.skip(PcStep(Change.SIZE, "960x540")).skip(PcStep(Change.PROGRAM, "a.exe"))
        assertEquals("b.exe", help.next(steps)?.value)
        assertNull(help.skip(PcStep(Change.PROGRAM, "b.exe")).next(steps))
    }

    @Test fun aStartWithTheOwnSettingsEndsTheQuestion() {
        val step = PcStep(Change.CRASH_FIX, "true")
        val help = PcHelp().started(step).started(null)
        assertNull(help.trying)
        assertEquals(listOf(step), help.tried)
    }

    @Test fun keptChangesAreTakenBackAndLaterOnesStay() {
        val before = PcChoices(args = "-x")
        val step = PcStep(Change.ARGS)
        val kept = PcKept(step, before, step.apply(before))
        assertEquals(before, kept.undo(kept.after))
        assertEquals(before.copy(limit = 30), kept.undo(kept.after.copy(limit = 30)))
        // Set anew since: the player's word is the last.
        assertEquals("-y", kept.undo(kept.after.copy(args = "-y")).args)
    }

    @Test fun twoKeptChangesComeOffInTurn() {
        val first = PcStep(Change.CRASH_FIX, "true")
        val second = PcStep(Change.SIZE, "1280x720")
        val one = PcKept(first, PcChoices(), first.apply(PcChoices()))
        val two = PcKept(second, one.after, second.apply(one.after))
        assertEquals(PcChoices(), listOf(one, two).foldRight(two.after) { kept, now -> kept.undo(now) })
    }

    @Test fun whatIsWrittenIsReadBack() {
        val step = PcStep(Change.PROGRAM, "bin/game.exe")
        val help = PcHelp().started(step).keep(PcKept(step, PcChoices(), PcChoices(), "x.exe")).started(PcStep(Change.CRASH_FIX, "true"))
        assertEquals(help, PcHelp.read(help.write()))
        assertEquals(PcHelp(), PcHelp.read("nonsense"))
        assertEquals(PcHelp(), PcHelp.read(null))
    }
}
