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
) {
    fun write(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun read(text: String?): PcChoices = try {
            if (text == null) PcChoices() else json.decodeFromString(serializer(), text)
        } catch (_: IllegalArgumentException) {
            PcChoices()
        }
    }
}
