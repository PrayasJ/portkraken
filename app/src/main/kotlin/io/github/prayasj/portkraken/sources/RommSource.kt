package io.github.prayasj.portkraken.sources

import io.github.prayasj.portkraken.core.catalog.Asset
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.romm.RommApi
import io.github.prayasj.portkraken.core.romm.RommLookup
import io.github.prayasj.portkraken.core.romm.RommMatch
import io.github.prayasj.portkraken.core.romm.RommMatcher
import io.github.prayasj.portkraken.core.romm.RommPlatform
import io.github.prayasj.portkraken.core.romm.RommResult
import io.github.prayasj.portkraken.core.romm.RommRom
import io.github.prayasj.portkraken.core.sources.AssetSource
import io.github.prayasj.portkraken.core.sources.SourceMatch
import io.github.prayasj.portkraken.data.RommAccount
import io.github.prayasj.portkraken.data.RommConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The player's RomM server as a source of files: [match] finds a port's file there (see
 * [RommMatcher]). Platforms are kept for 10 minutes. Nothing found is logged or sent anywhere.
 */
class RommSource(private val account: RommAccount, private val api: RommApi) : AssetSource {
    override val id: String = ID

    private var platformsCache: Pair<Long, List<RommPlatform>>? = null

    /** A lookup on the current connection, or null when PortKraken isn't connected. */
    fun lookup(): RommLookup? {
        val c = account.connection.value ?: return null
        return Lookup(c)
    }

    suspend fun match(port: Port, asset: Asset, platformSlugs: List<String>, platformName: String,
                      hashOnly: Boolean = false, term: String? = null): RommMatch = withContext(Dispatchers.IO) {
        val lookup = lookup() ?: return@withContext RommMatch.Error(RommResult.Unauthorized)
        RommMatcher.match(RommMatcher.Input(asset, port.game, platformSlugs, platformName, hashOnly, term), lookup)
    }

    override suspend fun find(port: Port, asset: Asset): List<SourceMatch> =
        when (val m = match(port, asset, emptyList(), port.originalPlatform, hashOnly = true)) {
            is RommMatch.Exact -> listOf(SourceMatch(m.pick.rom.title, "RomM", m.pick.sizeBytes, true, "${m.pick.rom.id}/${m.pick.file?.id ?: ""}"))
            else -> emptyList()
        }

    private inner class Lookup(private val c: RommConnection) : RommLookup {
        override fun platforms(): RommResult<List<RommPlatform>> {
            val now = System.currentTimeMillis()
            platformsCache?.takeIf { now - it.first < CACHE_MS }?.let { return RommResult.Ok(it.second) }
            val r = api.platforms(c.url, c.token)
            if (r is RommResult.Ok) platformsCache = now to r.value
            return r
        }

        override fun romByHash(sha1: String): RommResult<RommRom?> = api.romByHash(c.url, c.token, sha1)

        override fun searchRoms(platformIds: List<Long>, term: String): RommResult<List<RommRom>> =
            api.searchRoms(c.url, c.token, platformIds, term)
    }

    /** Where [pick] is downloaded from on the server at [baseUrl]. */
    fun contentUrl(baseUrl: String, pick: io.github.prayasj.portkraken.core.romm.RommPick): String =
        api.contentUrl(baseUrl, pick.rom, pick.file?.id, pick.fileName)

    /** Where a remembered choice is downloaded from. */
    fun contentUrl(baseUrl: String, choice: RommChoices.Choice): String =
        api.contentUrl(baseUrl, RommRom(id = choice.romId), choice.fileId, choice.fileName)

    companion object {
        const val ID = "romm"
        private const val CACHE_MS = 10 * 60 * 1000L
    }
}
