package io.github.prayasj.portkraken.core.steam

/** One achievement of a game on Steam. [unlockedAt] is in seconds, 0 while it is locked. */
data class SteamAchievement(
    val id: String,
    val title: String,
    val description: String,
    /** The picture's address for how it stands now: in color once unlocked. */
    val icon: String,
    val hidden: Boolean,
    val unlockedAt: Long,
) {
    val unlocked: Boolean get() = unlockedAt > 0
}

/** How far the player is in a game, as Steam knows it. [minutes] is null when Steam didn't say. */
data class SteamProgress(val minutes: Int?, val achievements: List<SteamAchievement>) {
    val unlocked: Int get() = achievements.count { it.unlocked }

    /** The newest first, then the locked ones; those a game keeps secret are only counted, in [secrets]. */
    val shown: List<SteamAchievement> = achievements.filter { it.unlocked }.sortedByDescending { it.unlockedAt } +
        achievements.filter { !it.unlocked && !it.hidden }

    val secrets: Int get() = achievements.count { !it.unlocked && it.hidden }

    companion object {
        private const val ICONS = "https://cdn.cloudflare.steamstatic.com/steamcommunity/public/images/apps"
        private val FILE = Regex("[0-9A-Za-z_-]+(\\.[a-z]+)?")

        /** The address of an achievement's picture, which the game's list names by its file; empty when it names none. */
        fun icon(appId: Int, file: String?): String {
            val name = file.orEmpty().trim()
            if (!FILE.matches(name)) return ""
            return "$ICONS/$appId/" + if ('.' in name) name else "$name.jpg"
        }

        /**
         * When the achievement at [bit] of a block was unlocked, 0 while it is locked. [now] has a bit for each
         * that is unlocked, or is null where Steam left it out; [times] also keeps those that were reset since.
         */
        fun unlockedAt(now: Int?, times: List<Int>?, bit: Int): Long {
            if (bit !in 0..31) return 0
            val at = (times?.getOrNull(bit)?.toLong() ?: 0L) and 0xffffffffL
            if (now == null) return at
            // Unlocked without a time still counts.
            return if (now ushr bit and 1 == 1) maxOf(at, 1) else 0
        }
    }
}
