package io.github.prayasj.portkraken.core.library

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What tells which game a folder the player brought holds: the numbers stores leave in it ([steam], 0 when none, and
 * [gog], ""), and the names to ask for, the likeliest first.
 */
data class OwnClues(val steam: Int, val gog: String, val titles: List<String>) {
    companion object {
        /**
         * [files] are paths from the game's folder, [text] reads one of the small ones, [title] is what the player sees
         * and [program] what starts the game.
         */
        fun read(files: List<String>, title: String, program: String, text: (String) -> String?): OwnClues {
            fun named(name: Regex) = files.filter { name.matches(it.substringAfterLast('/')) }.sortedBy { it.count { c -> c == '/' } }
            val steam = named(STEAM).firstNotNullOfOrNull { text(it)?.trim()?.toIntOrNull()?.takeIf { n -> n > 0 && n != SAMPLE } } ?: 0
            var gog = ""
            var sold = ""
            // Extras have a file like this as well; the game's own names itself as its root.
            for (path in named(GOG)) {
                val info = text(path)?.let { runCatching { Json.parseToJsonElement(it.removePrefix("\uFEFF")) as? JsonObject }.getOrNull() } ?: continue
                fun value(key: String) = (info[key] as? JsonPrimitive)?.content.orEmpty()
                val id = value("gameId")
                if (id.isEmpty() || !id.all(Char::isDigit) || value("rootGameId").let { it.isNotEmpty() && it != id }) continue
                gog = id
                sold = value("name")
                break
            }
            // Unity writes the maker's name and the game's.
            val made = files.firstOrNull { UNITY.containsMatchIn(it) }?.let(text)?.lines()?.getOrNull(1)?.trim().orEmpty()
            val run = program.substringAfterLast('/').substringBeforeLast('.').replace(SHIPPING, "")
            // A short program's name, such as an engine's project, is some other game's name as often as not.
            val named = OwnGames.title(run).takeIf { it.length >= SHORT }.orEmpty()
            val names = listOf(sold, title, made, named).flatMap { listOf(it, plain(it)) }
            return OwnClues(steam, gog, names.map { it.trim() }.filter { it.length > 1 && it.lowercase() !in EMPTY }.distinctBy { it.lowercase() })
        }

        /** [name] without what a copy's folder adds to a game's name. */
        fun plain(name: String): String = name.replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ").replace(Regex("[._]+"), " ")
            .replace(ADDED, " ").replace(Regex("[\\s\\-+]+$"), "").replace(Regex("\\s+"), " ").trim()

        /** The Steam id of Valve's sample game, which copies and tools put in place of their own. */
        private const val SAMPLE = 480
        private const val SHORT = 5
        private val STEAM = Regex("steam_appid\\.txt", RegexOption.IGNORE_CASE)
        private val GOG = Regex("goggame-\\d+\\.info", RegexOption.IGNORE_CASE)
        private val UNITY = Regex("_Data/app\\.info$", RegexOption.IGNORE_CASE)
        private val SHIPPING = Regex("-(win64|win32|wingdk)-(shipping|test)$", RegexOption.IGNORE_CASE)
        private val ADDED = Regex("\\b(v ?\\d+( \\d+)*[a-z]?|build ?\\d+|\\d+( \\d+){2,}|gog|steam(rip)?|repack|portable|multi ?\\d*|x64|x86|win(32|64))\\b", RegexOption.IGNORE_CASE)
        private val EMPTY = setOf("game", "launcher", "start", "play", "app", "application", "games")
    }
}
