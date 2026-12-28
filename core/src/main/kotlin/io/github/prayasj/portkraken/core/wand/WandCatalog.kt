package io.github.prayasj.portkraken.core.wand

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

/** A game Wand has a trainer for. [stores] are "steam:774361", in lower case; [builds] the builds of [program] the trainer was made for. */
@Serializable
data class WandGame(
    val id: String,
    val stores: List<String>,
    val cheats: Int = 0,
    val builds: List<Long> = emptyList(),
    val updated: String = "",
    val program: String = "",
)

/** Wand's public list of games, cut down to those with a trainer that a store's game can be matched to. */
@Serializable
data class WandCatalog(val games: List<WandGame> = emptyList()) {
    /** The trainer for [id] of [store], where one that knows [build] comes first. */
    fun find(store: String, id: String, build: Long = 0): WandGame? {
        val key = "$store:$id".lowercase()
        return games.filter { key in it.stores }.maxWithOrNull(compareBy({ build != 0L && build in it.builds }, { it.cheats }))
    }

    /** For [read]. */
    fun written(): String = json.encodeToString(serializer(), this)

    companion object {
        private const val RETIRED = 8L
        private val STORES = listOf("steam:", "epic:", "gog:")
        private val json = Json { ignoreUnknownKeys = true }

        fun read(text: String): WandCatalog? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()

        /** Null when [text] isn't Wand's list. A game of another shape is left out. */
        fun parse(text: String): WandCatalog? {
            val games = runCatching { json.parseToJsonElement(text).jsonObject["games"] as? JsonObject }.getOrNull() ?: return null
            return WandCatalog(games.values.mapNotNull { one ->
                val game = one as? JsonObject ?: return@mapNotNull null
                val trainer = game["trainer"] as? JsonObject ?: return@mapNotNull null
                val stores = game.list("correlationIds").mapNotNull { it.text()?.lowercase() }.filter { id -> STORES.any(id::startsWith) }
                val id = game["id"].text()?.takeIf(::safe)
                val cheats = trainer["cheatCount"].number()?.toInt() ?: 0
                if (id == null || stores.isEmpty() || cheats <= 0 || (game["flags"].number()?.toLong() ?: 0) and RETIRED != 0L) return@mapNotNull null
                WandGame(id, stores, cheats, trainer.list("supportedVersions").mapNotNull { it.number()?.toLong() }, trainer["updatedAt"].text().orEmpty(), game["versionPath"].text().orEmpty())
            })
        }

        /** The newest whole package in the [list] of Wand's versions, a line each: "SHA1 Wand-12.82.0-full.nupkg size". */
        fun newestPackage(list: String): String? = PACKAGE.findAll(list).maxWithOrNull(compareBy({ it.groupValues[2].toInt() }, { it.groupValues[3].toInt() }, { it.groupValues[4].toInt() }))?.groupValues?.get(1)

        private val PACKAGE = Regex("(?<=\\s)(Wand-(\\d{1,6})\\.(\\d{1,6})\\.(\\d{1,6})-full\\.nupkg)(?=\\s)")

        /** Ids go into addresses and file names. */
        internal fun safe(id: String) = id.length in 1..64 && id.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
    }
}
