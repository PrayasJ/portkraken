package io.github.prayasj.portkraken.core.wand

/** How far a trainer got on its way into a game, as the logs of tools/trainer-helper tell it. */
enum class TrainerStep {
    STARTING, NO_GAME, NOT_ENTERED, ENTERED, NO_SERVICE, NO_ANSWER;

    companion object {
        /** [starter] and [link] are what starter.log and link.log say so far. */
        fun of(starter: String, link: String): TrainerStep {
            fun String.has(vararg starts: String) = lineSequence().any { line -> starts.any(line::startsWith) }
            return when {
                link.has("service not", "service refused", "service ended", "another service") -> NO_SERVICE
                link.has("service started") -> NO_ANSWER
                starter.has("game not opened", "game not entered", "link not loaded") -> NOT_ENTERED
                starter.has("entered") -> ENTERED
                starter.has("game started") -> NO_GAME
                else -> STARTING
            }
        }
    }
}
