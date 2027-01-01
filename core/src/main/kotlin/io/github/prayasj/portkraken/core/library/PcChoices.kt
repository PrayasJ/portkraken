package io.github.prayasj.portkraken.core.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the player set for one PC game; the program to start is kept with the game itself. */
@Serializable
data class PcChoices(
    /** The picture's size, like "1688x1080"; empty for the one that fits the screen and the game's speed. */
    val size: String = "",
    /** Start options of the player's own, after the ones the app adds. */
    val args: String = "",
    /** Whether the known fix is applied, where there is one. */
    val fix: Boolean = true,
    /** The most pictures a second, 0 for as many as the screen shows, or [STEADY]. */
    val limit: Int = USUAL_LIMIT,
    /** How much a game made with Unreal Engine draws, see [UnrealDetails]. */
    val details: Int = UnrealDetails.AUTO,
    /** Whether a picture smaller than the screen is enlarged sharply. */
    val sharp: Boolean = true,
    /** Whether the graphics driver makes up a picture between every two. */
    val generate: Boolean = false,
    /** Whether Steam runs beside it: [STEAM_AUTO] for the games that ask for it. */
    val steam: Int = STEAM_AUTO,
    /** Whether an Epic game is told who plays it. */
    val epic: Boolean = true,
    /** Whether it starts with Wand's trainer, for its cheats. */
    val cheats: Boolean = false,
    /** How a controller works in it, as the engine writes it; empty when it is just a controller. */
    val pad: String = "",
    /** Whether the emulator stops watching for a game rewriting its own code, which some old games crash with. */
    val crashFix: Boolean = false,
    /** Whether the emulator stops keeping the order a PC processor reads and writes memory in: faster, and unsafe. */
    val fastCpu: Boolean = false,
    /** Where DXVK can't be the usual one: whether Wine translates Direct3D itself instead of an older DXVK. */
    val plainD3d: Boolean = false,
) {
    /** As Android's Battery game mode asks: no faster than 30 a second, and the smallest of [sizes] unless a size was picked. */
    fun saving(sizes: List<PcResolution>): PcChoices = copy(
        limit = if (limit in 1..SAVING_LIMIT) limit else SAVING_LIMIT,
        size = size.ifEmpty { sizes.lastOrNull()?.toString().orEmpty() },
    )

    fun write(): String = json.encodeToString(serializer(), this)

    /** These choices with what was picked while the game ran, as the engine noted it: "sharp=true steady=false generate=false". */
    fun with(note: String): PcChoices {
        val now = note.trim().split(' ').associate { it.substringBefore('=') to (it.substringAfter('=', "") == "true") }
        val steady = now["steady"]
        return copy(
            sharp = now["sharp"] ?: sharp, generate = now["generate"] ?: generate,
            limit = when { steady == true -> STEADY; steady == false && limit == STEADY -> 0; else -> limit },
        )
    }

    companion object {
        /** The fastest rate the game holds, evenly spaced. */
        const val STEADY = -1

        /** Smooth, and far less work than a screen that shows 120 or more asks for. */
        const val USUAL_LIMIT = 60

        private const val SAVING_LIMIT = 30

        const val STEAM_AUTO = -1
        const val STEAM_OFF = 0
        const val STEAM_ON = 1

        /** The limits offered: smooth enough to play at, and easier on battery and heat. */
        val LIMITS = listOf(30, 45, 60, 90, 120)

        /** Those that change something on a screen this fast. */
        fun limits(screen: Float): List<Int> = LIMITS.filter { it < screen - 1 }

        private val json = Json { ignoreUnknownKeys = true }

        fun read(text: String?): PcChoices = try {
            if (text == null) PcChoices() else json.decodeFromString(serializer(), text)
        } catch (_: IllegalArgumentException) {
            PcChoices()
        }
    }
}
