package io.github.prayasj.portkraken.core.download

import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What the player wants of a game's files: one language, and none of the parts [without]. */
@Serializable
data class DownloadPick(val language: String = "en", val without: Set<String> = emptySet()) {
    fun write(): String = Json.encodeToString(serializer(), this)

    companion object {
        fun read(text: String?): DownloadPick = try { text?.let { Json.decodeFromString(serializer(), it) } } catch (_: SerializationException) { null } catch (_: IllegalArgumentException) { null } ?: DownloadPick()
    }
}

/** A DLC or another part of a game that can stay out. [bytes] is 0 when the store doesn't say. */
data class DownloadPart(val id: String, val name: String, val bytes: Long)

/** What there is to choose from: the [languages] by their code, when there is more than one, and the [parts]. */
data class DownloadOptions(val languages: List<String> = emptyList(), val parts: List<DownloadPart> = emptyList()) {
    val any: Boolean get() = languages.size > 1 || parts.isNotEmpty()
}
