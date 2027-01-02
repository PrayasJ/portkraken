package io.github.prayasj.portkraken.core.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/*
 * "Game won't start?": the player's settings with one thing changed, for one start. Nothing of theirs is
 * written until they say that it worked, and then it can be taken back.
 */

/** One change to try. [value] is what it is set to: "true" or "false", a picture size or a program. */
@Serializable
data class PcStep(val change: Change, val value: String = "") {
    enum class Change { CPU, CRASH_FIX, D3D, SIZE, GENERATE, CHEATS, ARGS, FIX, STEAM, PROGRAM }

    /** [choices] with this change. Another program isn't one of the choices, so they stay. */
    fun apply(choices: PcChoices): PcChoices = when (change) {
        PcStep.Change.CPU -> choices.copy(fastCpu = false)
        PcStep.Change.CRASH_FIX -> choices.copy(crashFix = value.toBoolean())
        PcStep.Change.D3D -> choices.copy(plainD3d = value.toBoolean())
        PcStep.Change.SIZE -> choices.copy(size = value)
        PcStep.Change.GENERATE -> choices.copy(generate = false)
        PcStep.Change.CHEATS -> choices.copy(cheats = false)
        PcStep.Change.ARGS -> choices.copy(args = "")
        PcStep.Change.FIX -> choices.copy(fix = value.toBoolean())
        PcStep.Change.STEAM -> choices.copy(steam = PcChoices.STEAM_ON)
        PcStep.Change.PROGRAM -> choices
    }

    /** Whether it is about the picture, where others' shared settings may stand in for the player's. */
    val picture: Boolean get() = change == PcStep.Change.SIZE || change == PcStep.Change.GENERATE

    /** Whether this was tried when [other] was. A smaller size is one try, whatever the size. */
    fun same(other: PcStep): Boolean = change == other.change && (change != PcStep.Change.PROGRAM || value == other.value)
}

/** What can be changed for a game on this device. */
data class PcHelpFacts(
    /** The next smaller picture size, if there is one. */
    val smaller: String? = null,
    /** The programs that could start it in place of the one in use. */
    val programs: List<String> = emptyList(),
    /** There is a known fix for it. */
    val fix: Boolean = false,
    /** DXVK here is an older one, which the player can swap for Wine's own translation. */
    val olderDxvk: Boolean = false,
    /** Steam can run beside it and doesn't yet. */
    val steam: Boolean = false,
    /** It has an anti-cheat: nothing about how it is started is changed then. */
    val guarded: Boolean = false,
)

/** A change the player kept: their choices before it and after it, and the program they had chosen. */
@Serializable
data class PcKept(val step: PcStep, val before: PcChoices, val after: PcChoices, val programBefore: String = "") {
    /** [now] without this change. What the player has set differently since stays. */
    fun undo(now: PcChoices): PcChoices {
        fun fields(c: PcChoices) = whole.encodeToJsonElement(PcChoices.serializer(), c).jsonObject
        val old = fields(before)
        val new = fields(after)
        return whole.decodeFromJsonElement(PcChoices.serializer(), JsonObject(fields(now).mapValues { (key, v) -> if (v == new[key]) old.getValue(key) else v }))
    }

    private companion object {
        val whole = Json { encodeDefaults = true }
    }
}

/** How far the helper is with one game. */
@Serializable
data class PcHelp(
    /** What was tried or skipped since the last change that was kept. */
    val tried: List<PcStep> = emptyList(),
    /** The change of the last start, while the player hasn't said how it went. */
    val trying: PcStep? = null,
    val kept: List<PcKept> = emptyList(),
) {
    /** The game was started: with [step], or with the player's own settings, which ends the question. */
    fun started(step: PcStep?): PcHelp = if (step == null) copy(trying = null) else skip(step).copy(trying = step)

    fun skip(step: PcStep): PcHelp = copy(tried = if (tried.any(step::same)) tried else tried + step)

    fun keep(one: PcKept): PcHelp = PcHelp(kept = kept + one)

    /** Done for now, with nothing changed. */
    fun stop(): PcHelp = PcHelp(kept = kept)

    /** The first of [steps] that wasn't tried. */
    fun next(steps: List<PcStep>): PcStep? = steps.firstOrNull { step -> tried.none(step::same) }

    fun write(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun read(text: String?): PcHelp = try {
            if (text == null) PcHelp() else json.decodeFromString(serializer(), text)
        } catch (_: IllegalArgumentException) {
            PcHelp()
        }
    }
}

object PcHelper {
    /** Programs beyond this many are the player's to pick. */
    private const val PROGRAMS = 2

    /** Whether other settings can do anything about [trouble]. Memory and Steam's answers are not a matter of them. */
    fun helps(trouble: PcTrouble?): Boolean = trouble != PcTrouble.MEMORY && trouble != PcTrouble.STEAM_SILENT && trouble != PcTrouble.STEAM_NOT_OWNED

    /**
     * What to try for a game with [choices], the likeliest first for what went wrong; [trouble] is null when
     * only the player says that something did.
     */
    fun steps(choices: PcChoices, facts: PcHelpFacts, trouble: PcTrouble?): List<PcStep> {
        if (!helps(trouble)) return emptyList()
        fun of(change: PcStep.Change): List<PcStep> = when (change) {
            PcStep.Change.CPU -> listOfNotNull(PcStep(change, "false").takeIf { choices.fastCpu })
            PcStep.Change.CRASH_FIX -> listOf(PcStep(change, (!choices.crashFix).toString()))
            PcStep.Change.D3D -> listOfNotNull(PcStep(change, (!choices.plainD3d).toString()).takeIf { facts.olderDxvk })
            PcStep.Change.SIZE -> listOfNotNull(facts.smaller?.let { PcStep(change, it) })
            PcStep.Change.GENERATE -> listOfNotNull(PcStep(change, "false").takeIf { choices.generate })
            PcStep.Change.CHEATS -> listOfNotNull(PcStep(change, "false").takeIf { choices.cheats })
            PcStep.Change.ARGS -> listOfNotNull(PcStep(change).takeIf { choices.args.isNotBlank() })
            PcStep.Change.FIX -> listOfNotNull(PcStep(change, (!choices.fix).toString()).takeIf { facts.fix })
            PcStep.Change.STEAM -> listOfNotNull(PcStep(change).takeIf { facts.steam && !facts.guarded && choices.steam != PcChoices.STEAM_ON })
            // Another program may be the one that starts the game past its anti-cheat.
            PcStep.Change.PROGRAM -> if (facts.guarded) emptyList() else facts.programs.take(PROGRAMS).map { PcStep(change, it) }
        }
        return order(trouble).flatMap(::of)
    }

    private fun order(trouble: PcTrouble?): List<PcStep.Change> = when (trouble) {
        PcTrouble.NOT_OPENED, PcTrouble.CLOSED -> listOf(
            PcStep.Change.STEAM, PcStep.Change.PROGRAM, PcStep.Change.CRASH_FIX, PcStep.Change.FIX, PcStep.Change.CPU,
            PcStep.Change.D3D, PcStep.Change.ARGS, PcStep.Change.CHEATS, PcStep.Change.SIZE,
        )
        PcTrouble.NO_PICTURE -> listOf(
            PcStep.Change.D3D, PcStep.Change.SIZE, PcStep.Change.GENERATE, PcStep.Change.FIX, PcStep.Change.CRASH_FIX,
            PcStep.Change.CPU, PcStep.Change.ARGS, PcStep.Change.CHEATS, PcStep.Change.PROGRAM,
        )
        PcTrouble.LIBRARY, PcTrouble.NET -> listOf(PcStep.Change.PROGRAM, PcStep.Change.FIX)
        PcTrouble.STEAM -> listOf(PcStep.Change.STEAM, PcStep.Change.PROGRAM)
        // A crash, or only the player's word for it.
        else -> listOf(
            PcStep.Change.CPU, PcStep.Change.CRASH_FIX, PcStep.Change.D3D, PcStep.Change.CHEATS, PcStep.Change.GENERATE,
            PcStep.Change.ARGS, PcStep.Change.FIX, PcStep.Change.SIZE, PcStep.Change.STEAM, PcStep.Change.PROGRAM,
        )
    }
}
