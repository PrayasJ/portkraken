package io.github.prayasj.portkraken.core.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What one PC game is known to need to start: arguments, variables, and which of its libraries to use. */
@Serializable
data class PcSetting(
    val steam: Int,
    val game: String = "",
    val args: String = "",
    val env: Map<String, String> = emptyMap(),
    /** Library to order, as Wine takes it: "n,b" the game's own first, "b" Wine's, "" none. */
    val dlls: Map<String, String> = emptyMap(),
) {
    val envLines: String get() = env.entries.joinToString("\n") { "${it.key}=${it.value}" }
    val dllLine: String get() = dlls.entries.joinToString(";") { "${it.key}=${it.value}" }
}

/** The list that comes with the app (`pc-settings.json`), by the game's Steam number. */
@Serializable
class PcSettings(private val from: String = "", private val games: List<PcSetting> = emptyList()) {
    fun of(steam: Int): PcSetting? = if (steam == 0) null else games.firstOrNull { it.steam == steam }
    val size: Int get() = games.size

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): PcSettings = json.decodeFromString(serializer(), text)
    }
}
