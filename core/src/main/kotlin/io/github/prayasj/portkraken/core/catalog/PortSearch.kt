package io.github.prayasj.portkraken.core.catalog

import java.text.Normalizer

object PortSearch {
    /**
     * True when every word of [query] appears in the port's name, game or id (or the name of one
     * of a collection's games), ignoring case and accents, so "pokemon esmeralda" finds "Pokémon Esmeralda".
     */
    fun matches(port: Port, query: String): Boolean = Query(query).matches(port, Names())

    /** The ports' names as they are searched, worked out once: the search runs at every letter typed. */
    class Names {
        private val known = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

        /** The port's own names first, then each of its games'. */
        internal fun of(port: Port): List<String> = known.getOrPut(port.id) {
            listOf(normalize("${port.name} ${port.game} ${port.id}")) + port.games.map { normalize("${port.name} ${it.name}") }
        }
    }

    class Query(text: String) {
        private val words = normalize(text).split(' ').filter { it.isNotEmpty() }

        // A collection is found by any one of its games (not by words spread over two of them).
        fun matches(port: Port, names: Names): Boolean = words.isEmpty() || names.of(port).any { name -> words.all { it in name } }
    }

    private val accents = Regex("\\p{Mn}+")
    private val quotes = Regex("['’]")
    private val others = Regex("[^a-z0-9]+")

    private fun normalize(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD)
            .replace(accents, "")
            .lowercase()
            .replace(quotes, "")
            .replace(others, " ")
}
