package io.github.prayasj.portkraken.core.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Games with an anti-cheat that Wine can't satisfy (`pc-anticheat.json`). */
@Serializable
class PcAntiCheat(private val from: String = "", private val games: List<Game> = emptyList()) {
    @Serializable
    class Game(val name: String, val by: List<String>, val steam: Int = 0)

    private val byNumber: Map<Int, Game> by lazy { games.filter { it.steam != 0 }.associateBy { it.steam } }
    private val byName: Map<String, Game> by lazy { games.associateBy { plain(it.name) } }
    val size: Int get() = games.size

    /** The anti-cheats of a game, by its number on Steam. The title only counts for a game that has none. */
    fun of(steam: Int, title: String): List<String> = (if (steam != 0) byNumber[steam] else byName[plain(title)])?.by.orEmpty()

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): PcAntiCheat = json.decodeFromString(serializer(), text)
        private fun plain(title: String) = title.lowercase().filter { it.isLetterOrDigit() }
    }
}

/** What can be said about a PC game before it is downloaded; [names] are the anti-cheats, the parts it misses or those it gets, [bytes] what its fix still has to fetch. */
data class PcOutlook(val kind: Kind, val names: List<String> = emptyList(), val bytes: Long = 0) {
    enum class Kind { RAN, ANTI_CHEAT, PARTS, FIX, GETS }

    companion object {
        /** The one thing worth saying: what happened here counts most, then what stands in the way. */
        fun of(ran: Boolean, antiCheats: List<String>, known: PcSetting?, bytes: Long = 0, read: PcNeeds? = null): PcOutlook? = when {
            ran -> PcOutlook(Kind.RAN)
            antiCheats.isNotEmpty() -> PcOutlook(Kind.ANTI_CHEAT, antiCheats)
            known != null && known.parts.isNotEmpty() -> PcOutlook(Kind.PARTS, known.parts)
            read != null && read.missing.isNotEmpty() -> PcOutlook(Kind.PARTS, read.missing)
            known != null && known.helps -> PcOutlook(Kind.FIX, bytes = bytes)
            read != null && bytes > 0 -> PcOutlook(Kind.GETS, read.uses, bytes)
            else -> null
        }
    }
}
