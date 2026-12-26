package io.github.prayasj.portkraken.core.download

/**
 * Spreads fetches over [servers], the ones a store named first: more to those that answer fast, and
 * hardly any to one that fails. Safe from any thread.
 */
class ServerPicker<T>(private val servers: List<T>) {
    private class Seen(var speed: Double = 0.0, var active: Int = 0)

    private val seen = servers.map { Seen() }

    /** The server for the next fetch, none of [tried]; null when there is no other. Give it back with [done] or [failed]. */
    @Synchronized
    fun take(tried: Set<T> = emptySet()): T? {
        // One that wasn't used yet counts as good as the best, so that each gets its turn.
        val best = seen.maxOfOrNull { it.speed }?.takeIf { it > 0 } ?: 1.0
        val i = servers.indices.filter { servers[it] !in tried }.minByOrNull { (seen[it].active + 1) / (seen[it].speed.takeIf { s -> s > 0 } ?: best) } ?: return null
        seen[i].active++
        return servers[i]
    }

    @Synchronized
    fun done(server: T, bytes: Long, ms: Long) {
        val s = seen[servers.indexOf(server)]
        s.active--
        val now = bytes.coerceAtLeast(1).toDouble() / ms.coerceAtLeast(1)
        s.speed = if (s.speed == 0.0) now else s.speed * 0.8 + now * 0.2
    }

    @Synchronized
    fun failed(server: T) {
        val s = seen[servers.indexOf(server)]
        s.active--
        s.speed = (s.speed.takeIf { it > 0 } ?: seen.maxOf { it.speed }.coerceAtLeast(1.0)) / 8
    }
}
