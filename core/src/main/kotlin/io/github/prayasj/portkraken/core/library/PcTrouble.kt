package io.github.prayasj.portkraken.core.library

/** One start of a PC game, as the engine saw it. */
data class PcRun(
    /** A window of the game opened. */
    val window: Boolean,
    /** It drew something. */
    val picture: Boolean,
    /** It stopped drawing, or its graphics failed before the first picture. */
    val frozen: Boolean,
    /** The player ended it, and not the game itself. */
    val byPlayer: Boolean,
    val seconds: Long,
    /** Its program ends itself when Steam isn't running ([WindowsPrograms.asksForSteam]). */
    val steam: Boolean = false,
    /** How far the Steam that runs beside it got, when it was wanted. */
    val beside: SteamCore.Said? = null,
    val cause: Cause? = null,
) {
    enum class Cause { MEMORY, GRAPHICS, CRASH, LIBRARY, NET }
}

/** What went wrong with a start. */
enum class PcTrouble {
    /** Nothing of the game opened. */
    NOT_OPENED,

    /** It closed by itself before it showed a picture. */
    CLOSED,
    NO_PICTURE,
    CRASHED,

    /** Android ended it for memory. */
    MEMORY,

    /** It needs a Windows library that isn't here. */
    LIBRARY,

    /** It needs Microsoft's .NET. */
    NET,

    /** Its copy protection needs Steam for Windows to run beside it. */
    STEAM,

    /** Steam didn't take the sign-in in time. */
    STEAM_SILENT,

    /** Steam says that the account doesn't own it. */
    STEAM_NOT_OWNED,
    ;

    /** What to try next. */
    enum class Way { SMALLER, OTHER_PROGRAM, WITHOUT_FIX, WITH_STEAM, AGAIN }

    /** The ways that are open for the game, the likeliest first. */
    fun ways(smaller: Boolean, otherProgram: Boolean, fix: Boolean, steam: Boolean = false): List<Way> {
        val order = when (this) {
            NO_PICTURE, CRASHED, MEMORY -> listOf(Way.SMALLER, Way.WITHOUT_FIX, Way.OTHER_PROGRAM)
            NOT_OPENED, CLOSED -> listOf(Way.WITH_STEAM, Way.OTHER_PROGRAM, Way.WITHOUT_FIX, Way.SMALLER)
            // The size of the picture has nothing to do with these.
            LIBRARY, NET -> listOf(Way.OTHER_PROGRAM, Way.WITHOUT_FIX)
            STEAM -> listOf(Way.WITH_STEAM, Way.OTHER_PROGRAM)
            STEAM_SILENT, STEAM_NOT_OWNED -> emptyList()
        }
        return order.filter {
            when (it) {
                Way.SMALLER -> smaller
                Way.OTHER_PROGRAM -> otherProgram
                Way.WITHOUT_FIX -> fix
                Way.WITH_STEAM -> steam
                Way.AGAIN -> true
            }
        } + Way.AGAIN
    }

    companion object {
        /** A player who leaves this soon only changed their mind. */
        private const val PATIENCE = 25L

        /** Quitting an old game from its menu takes longer than this. */
        private const val SOON = 60L

        /** What went wrong in [run]; null when nothing did, or when it can't be told from a player who quit. */
        fun of(run: PcRun): PcTrouble? {
            val gaveUp = !run.byPlayer || run.seconds >= PATIENCE
            return when {
                run.beside == SteamCore.Said.NO_ANSWER -> STEAM_SILENT
                run.beside == SteamCore.Said.NOT_OWNED -> STEAM_NOT_OWNED
                run.cause == PcRun.Cause.MEMORY && !run.byPlayer -> MEMORY
                // Games go on without many a library: only one that never drew was stopped by it.
                run.cause == PcRun.Cause.NET && !run.picture && gaveUp -> NET
                run.cause == PcRun.Cause.LIBRARY && !run.picture && gaveUp -> LIBRARY
                run.frozen || run.cause == PcRun.Cause.GRAPHICS && !run.picture -> NO_PICTURE
                run.cause == PcRun.Cause.CRASH && !run.byPlayer -> CRASHED
                run.steam && run.beside != SteamCore.Said.STARTED && !run.picture && !run.byPlayer && run.seconds < SOON -> STEAM
                !run.window && gaveUp -> NOT_OPENED
                !run.picture && !run.byPlayer && run.seconds < SOON -> CLOSED
                else -> null
            }
        }
    }
}
