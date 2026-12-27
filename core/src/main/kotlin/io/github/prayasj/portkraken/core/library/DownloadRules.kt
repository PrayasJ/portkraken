package io.github.prayasj.portkraken.core.library

import java.time.Duration
import java.time.LocalDateTime

/** When game files may download by themselves. */
data class DownloadRules(val wifiOnly: Boolean = false, val charging: Boolean = false, val overnight: Boolean = false) {
    /** The device as it is now. */
    data class Now(val unmetered: Boolean, val charging: Boolean, val time: LocalDateTime)

    /** [NETWORK] is no rule of the player's: the connection is gone, or the store doesn't answer. */
    enum class Wait { WIFI, CHARGER, NIGHT, NETWORK }

    /** What a download has to wait for; null when it can go. */
    fun waitsFor(now: Now): Wait? = when {
        wifiOnly && !now.unmetered -> Wait.WIFI
        charging && !now.charging -> Wait.CHARGER
        overnight && !isNight(now.time) -> Wait.NIGHT
        else -> null
    }

    /** How long until the night starts: nothing during it, or when it doesn't matter. */
    fun untilNight(time: LocalDateTime): Duration {
        if (!overnight || isNight(time)) return Duration.ZERO
        return Duration.between(time, time.toLocalDate().atTime(FROM, 0))
    }

    private fun isNight(time: LocalDateTime) = time.hour >= FROM || time.hour < TO

    companion object {
        const val FROM = 23
        const val TO = 7
    }
}
