package io.github.prayasj.portkraken.core.library

/** The rows over the library: what was played last, and what the player owns and has not installed. */
object Shelves {
    const val MAX = 12

    /** Installed ports opened from the app, the last one first. */
    fun recent(played: Map<String, Long>, installed: Set<String>, max: Int = MAX): List<String> =
        played.entries.filter { it.key in installed }.sortedByDescending { it.value }.take(max).map { it.key }

    /** [ids], in their order, that the player has in some store and could install now. */
    fun owned(ids: List<String>, have: (String) -> Boolean, installed: Set<String>, max: Int = MAX): List<String> =
        ids.asSequence().filter { it !in installed && have(it) }.take(max).toList()
}
