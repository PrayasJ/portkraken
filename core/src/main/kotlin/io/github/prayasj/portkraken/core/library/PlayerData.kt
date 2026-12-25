package io.github.prayasj.portkraken.core.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A group of games the player made ("Couch co-op"), shown as a row in the library. */
@Serializable
data class PlayerCollection(val id: String, val name: String, val ports: List<String> = emptyList())

object PlayerCollections {
    const val MAX_NAME = 40
    private val json = Json { ignoreUnknownKeys = true }

    /** The name as it is kept, or null when it can't be: empty, or already another collection's. */
    fun cleanName(text: String, others: List<PlayerCollection>, id: String? = null): String? =
        text.trim().replace(Regex("\\s+"), " ").take(MAX_NAME).trim()
            .takeIf { name -> name.isNotEmpty() && others.none { it.id != id && it.name.equals(name, ignoreCase = true) } }

    fun toggle(all: List<PlayerCollection>, id: String, port: String): List<PlayerCollection> =
        all.map { c -> if (c.id != id) c else c.copy(ports = if (port in c.ports) c.ports - port else c.ports + port) }

    fun encode(all: List<PlayerCollection>): String = json.encodeToString(ListSerializer(PlayerCollection.serializer()), all)
    fun decode(text: String): List<PlayerCollection> = json.decodeFromString(ListSerializer(PlayerCollection.serializer()), text)
}

/** What each control of a gamepad does in a game, written by a player. */
@Serializable
data class ControlLayout(val port: String, val actions: Map<String, String> = emptyMap(), val notes: String = "", val by: String = "")

object ControlLayouts {
    /** The controls a layout may name, in the order they show. */
    val BUTTONS = listOf("a", "b", "x", "y", "l1", "r1", "l2", "r2", "l3", "r3", "dpad", "left_stick", "right_stick", "start", "select")
    const val MAX_TEXT = 60
    const val MAX_NOTES = 400
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    /** Without the empty ones, unknown controls or overlong texts. */
    fun clean(layout: ControlLayout): ControlLayout = layout.copy(
        actions = BUTTONS.mapNotNull { b -> layout.actions[b]?.trim()?.take(MAX_TEXT)?.takeIf { it.isNotEmpty() }?.let { b to it } }.toMap(),
        notes = layout.notes.trim().take(MAX_NOTES), by = layout.by.trim().take(MAX_TEXT),
    )

    fun encode(layout: ControlLayout): String = json.encodeToString(ControlLayout.serializer(), clean(layout))
    fun decode(text: String): ControlLayout = clean(json.decodeFromString(ControlLayout.serializer(), text))
    fun decodeAll(text: String): List<ControlLayout> = json.decodeFromString(ListSerializer(ControlLayout.serializer()), text).map(::clean)
}

/** A port that was installed: enough to install it again. */
@Serializable
data class InstalledPort(val id: String, val repo: String)

/**
 * PortKraken's own backup, one file the player keeps. No sign-ins or tokens, and no folders:
 * Android's permission to use a folder doesn't travel, so those are chosen again.
 */
@Serializable
data class AppBackup(
    val format: Int = FORMAT,
    val favorites: Set<String> = emptySet(),
    val played: Map<String, Long> = emptyMap(),
    val collections: List<PlayerCollection> = emptyList(),
    val controls: List<ControlLayout> = emptyList(),
    val installed: List<InstalledPort> = emptyList(),
    /** Look, order, start screen, download rules... by name. */
    val settings: Map<String, String> = emptyMap(),
) {
    companion object {
        const val FORMAT = 1
        /** Far more than any real backup: a bigger file is something else. */
        const val MAX_BYTES = 8L shl 20
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = true }

        fun encode(backup: AppBackup): String = json.encodeToString(serializer(), backup)

        /** The backup in [text], or null when it isn't one, or comes from a newer version. */
        fun decode(text: String): AppBackup? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
            ?.takeIf { it.format in 1..FORMAT && "\"format\"" in text }

        /** Both lists of collections: the ones with the same name become one. */
        fun merge(mine: List<PlayerCollection>, theirs: List<PlayerCollection>): List<PlayerCollection> {
            val out = mine.toMutableList()
            theirs.forEach { c ->
                val i = out.indexOfFirst { it.name.equals(c.name, ignoreCase = true) }
                if (i >= 0) out[i] = out[i].copy(ports = (out[i].ports + c.ports).distinct())
                else out += if (out.any { it.id == c.id }) c.copy(id = c.id + "-" + out.size) else c
            }
            return out
        }
    }
}
