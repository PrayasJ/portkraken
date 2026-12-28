package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.steam.SteamAchievement
import io.github.prayasj.portkraken.core.steam.SteamProgress
import kotlin.test.Test
import kotlin.test.assertEquals

class SteamProgressTest {
    private fun one(id: String, at: Long, hidden: Boolean = false) = SteamAchievement(id, id, "", "", hidden, at)

    @Test
    fun `the newest come first and locked secrets are only counted`() {
        val p = SteamProgress(90, listOf(one("locked", 0), one("old", 10), one("secret", 0, true), one("new", 20), one("found", 15, true)))
        assertEquals(listOf("new", "found", "old", "locked"), p.shown.map { it.id })
        assertEquals(3, p.unlocked)
        assertEquals(1, p.secrets)
    }

    @Test
    fun `what is unlocked now decides`() {
        assertEquals(0, SteamProgress.unlockedAt(null, null, 3))
        assertEquals(5, SteamProgress.unlockedAt(null, listOf(0, 5), 1))
        assertEquals(5, SteamProgress.unlockedAt(2, listOf(0, 5), 1))
        // Reset since: the time is still there.
        assertEquals(0, SteamProgress.unlockedAt(0, listOf(0, 5), 1))
        // Unlocked, but Steam has no time for it.
        assertEquals(1, SteamProgress.unlockedAt(8, listOf(0, 5), 3))
        assertEquals(1, SteamProgress.unlockedAt(Int.MIN_VALUE, null, 31))
        assertEquals(0, SteamProgress.unlockedAt(-1, null, 32))
        // After January 2038 the number no longer fits a signed one.
        assertEquals(4_294_967_295, SteamProgress.unlockedAt(1, listOf(-1), 0))
    }

    @Test
    fun `icons are only made from file names`() {
        assertEquals("https://cdn.cloudflare.steamstatic.com/steamcommunity/public/images/apps/7/ab12.jpg", SteamProgress.icon(7, "ab12.jpg"))
        assertEquals("https://cdn.cloudflare.steamstatic.com/steamcommunity/public/images/apps/7/ab12.jpg", SteamProgress.icon(7, "ab12"))
        assertEquals("", SteamProgress.icon(7, "../../x"))
        assertEquals("", SteamProgress.icon(7, null))
    }
}
