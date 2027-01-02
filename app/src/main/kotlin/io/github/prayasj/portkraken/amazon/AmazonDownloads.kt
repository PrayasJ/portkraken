package io.github.prayasj.portkraken.amazon

import io.github.prayasj.portkraken.core.amazon.AmazonBuild
import io.github.prayasj.portkraken.core.amazon.AmazonManifest
import io.github.prayasj.portkraken.core.download.ByteSource
import io.github.prayasj.portkraken.core.download.DownloadPlan
import io.github.prayasj.portkraken.core.download.HttpByteSource
import io.github.prayasj.portkraken.core.download.Opened
import io.github.prayasj.portkraken.core.download.PlannedFile
import io.github.prayasj.portkraken.core.download.SourceException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.runBlocking

/** Downloads a game of the player's Amazon account: one file per request, checked by its SHA-256. */
class AmazonDownloads(private val account: AmazonAccount) {
    private val builds = ConcurrentHashMap<String, Pair<Long, AmazonBuild>>()

    suspend fun plan(key: String, id: String): DownloadPlan {
        val game = account.library.value.firstOrNull { it.id == id } ?: throw AmazonException(AmazonException.Reason.NOT_OWNED)
        val build = account.build(game).also { builds[game.entitlement] = System.currentTimeMillis() to it }
        val files = try {
            AmazonManifest.files(account.bytes(build.manifest))
        } catch (e: IllegalArgumentException) {
            throw AmazonException(AmazonException.Reason.FAILED)
        } catch (e: java.io.IOException) {
            throw AmazonException(AmazonException.Reason.FAILED)
        }
        return AmazonManifest.plan(key, game.title, game.entitlement, files)
    }

    private fun build(entitlement: String): AmazonBuild {
        builds[entitlement]?.takeIf { System.currentTimeMillis() - it.first < LINK_MS }?.let { return it.second }
        val game = account.library.value.firstOrNull { it.entitlement == entitlement } ?: throw SourceException(SourceException.Reason.NOT_FOUND)
        return try {
            runBlocking { account.build(game) }.also { builds[entitlement] = System.currentTimeMillis() to it }
        } catch (e: AmazonException) {
            throw SourceException(
                when (e.reason) {
                    AmazonException.Reason.UNREACHABLE -> SourceException.Reason.UNREACHABLE
                    AmazonException.Reason.SIGNED_OUT, AmazonException.Reason.NOT_OWNED -> SourceException.Reason.UNAUTHORIZED
                    AmazonException.Reason.FAILED -> SourceException.Reason.SERVER
                },
            )
        }
    }

    /** The plan keeps no address, as Amazon's stop working: each file's is made when it is asked for. */
    val byteSource = object : ByteSource {
        private val http = HttpByteSource(account.client)

        override fun open(file: PlannedFile, offset: Long): Opened {
            val entitlement = file.ref.substringBefore(' ')
            val hash = file.ref.substringAfter(' ')
            fun get() = http.open(file.copy(ref = build(entitlement).file(hash)), offset)
            return try {
                get()
            } catch (e: SourceException) {
                if (e.reason != SourceException.Reason.UNAUTHORIZED) throw e
                builds.remove(entitlement)
                get()
            }
        }
    }

    private companion object {
        const val LINK_MS = 20 * 60 * 1000L
    }
}
