package io.github.prayasj.portkraken.core.library

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** One copy of a port's saves: a .zip named after the port and the moment it was made. */
data class SaveCopy(val name: String, val portId: String, val at: LocalDateTime)

/** How save copies are named, which ones to keep, and what may come out of one. */
object SaveBackupRules {
    /** How many copies of each port stay; the oldest go first. */
    const val KEEP = 5

    /** Above this a folder holds more than saves (the whole game, most likely). */
    const val MAX_BYTES = 1L shl 30

    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")
    private val pattern = Regex("""(.+)_(\d{4}-\d{2}-\d{2}_\d{2}-\d{2}-\d{2})\.zip""")

    fun name(portId: String, at: LocalDateTime): String = "${portId}_${at.format(stamp)}.zip"

    fun parse(name: String): SaveCopy? {
        val (port, time) = pattern.matchEntire(name)?.destructured ?: return null
        return runCatching { SaveCopy(name, port, LocalDateTime.parse(time, stamp)) }.getOrNull()
    }

    /** [portId]'s copies among [names], newest first. */
    fun copies(names: Collection<String>, portId: String): List<SaveCopy> =
        names.mapNotNull(::parse).filter { it.portId == portId }.sortedByDescending { it.at }

    /** The copies of [portId] to delete so that [keep] stay. */
    fun expired(names: Collection<String>, portId: String, keep: Int = KEEP): List<SaveCopy> = copies(names, portId).drop(keep)

    /**
     * A .zip entry as a path inside the save folder, or null when it would land outside it:
     * a copy may have been edited, or come from somewhere else.
     */
    fun safePath(entry: String): String? {
        if (entry.isEmpty() || entry.startsWith("/") || '\\' in entry || ':' in entry || '\u0000' in entry) return null
        val parts = entry.split('/')
        return entry.takeIf { parts.none { it.isEmpty() || it == "." || it == ".." } }
    }
}
