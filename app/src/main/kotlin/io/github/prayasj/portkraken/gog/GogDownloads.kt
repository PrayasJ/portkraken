package io.github.prayasj.portkraken.gog

import io.github.prayasj.portkraken.core.download.DownloadPick
import io.github.prayasj.portkraken.core.download.DownloadPart
import io.github.prayasj.portkraken.core.download.DownloadOptions
import io.github.prayasj.portkraken.core.catalog.Asset
import io.github.prayasj.portkraken.core.catalog.Fork
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.download.DownloadPlan
import io.github.prayasj.portkraken.core.download.ChunkSpan
import io.github.prayasj.portkraken.core.download.ChunkedFiles
import io.github.prayasj.portkraken.core.download.FileCheck
import io.github.prayasj.portkraken.core.download.ParallelChunkSource
import io.github.prayasj.portkraken.core.download.PlannedFile
import io.github.prayasj.portkraken.core.download.SourceException
import io.github.prayasj.portkraken.core.gog.GogBuildChoice
import io.github.prayasj.portkraken.core.gog.GogClient
import io.github.prayasj.portkraken.core.near.Pieces
import io.github.prayasj.portkraken.core.gog.GogContent
import io.github.prayasj.portkraken.core.gog.GogFolder
import io.github.prayasj.portkraken.core.gog.GogFile
import kotlinx.coroutines.runBlocking
import io.github.prayasj.portkraken.core.gog.GogEndpoint
import java.util.concurrent.ConcurrentHashMap

/**
 * Downloads from the player's GOG (content system v2): [plan] turns a port's file into a
 * [DownloadPlan] (the build, its depots for the system's language, the files pc_files takes), and
 * [byteSource] gives each file's bytes chunk by chunk (checked by MD5, inflated) through GOG's
 * secure links.
 */
class GogDownloads(private val account: GogAccount) {
    private val depotFiles = ConcurrentHashMap<String, List<GogFile>>()
    private val links = ConcurrentHashMap<String, Pair<Long, List<GogEndpoint>>>()

    data class Planned(val plan: DownloadPlan, val installDirectory: String, val buildId: String, val options: DownloadOptions = DownloadOptions())

    suspend fun plan(port: Port, fork: Fork?, asset: Asset, language: String): Planned {
        val productId = port.gogIdFor(fork) ?: throw GogException(GogException.Reason.NOT_OWNED)
        return plan("${port.id}/${asset.id}", port.name, port.game, productId, port.gogBuildFor(fork), asset.pcFiles, language)
    }

    /** All of a game, to run it as the Windows game it is. */
    suspend fun planGame(key: String, title: String, productId: String, pick: DownloadPick): Planned =
        plan(key, title, title, productId, null, null, pick.language, pick.without, choose = true)

    private suspend fun plan(
        key: String, label: String, folder: String, productId: String, fixedBuild: String?,
        pcFiles: io.github.prayasj.portkraken.core.catalog.PcFiles?, language: String, skip: Set<String> = emptySet(), choose: Boolean = false,
    ): Planned {
        if (productId !in account.library.value) throw GogException(GogException.Reason.NOT_OWNED)
        val os = if (pcFiles?.build == "linux") "linux" else "windows"
        val buildsBody = account.get("$CONTENT/products/$productId/os/$os/builds?generation=2")
        val build = when (val c = GogContent.chooseBuild(buildsBody, fixedBuild)) {
            is GogBuildChoice.Ok -> c.build
            GogBuildChoice.OnlyOld -> throw GogException(GogException.Reason.OLD_BUILD)
            GogBuildChoice.None -> throw GogException(GogException.Reason.NO_BUILD)
        }
        val manifest = GogContent.parseBuildManifest(GogContent.manifestText(account.getBytes(build.link, auth = false)))
        val depots = GogContent.chooseDepots(manifest, GogContent.gogLanguage(language), account.library.value - (skip - productId))
        val files = depots.associate { d -> d.manifest to depotFilesOf(d.manifest) }
        val plan = GogContent.plan(key, label, productId, files, pcFiles)
        val options = if (!choose) DownloadOptions() else {
            val (languages, dlc) = GogContent.options(manifest, account.library.value)
            DownloadOptions(languages, dlc.map { (id, bytes) -> DownloadPart(id, account.productName(id) ?: "DLC $id", bytes) }.sortedBy { it.name })
        }
        return Planned(plan, manifest.installDirectory.ifEmpty { folder }, build.id, options)
    }

    /** GOG's newest public build of [productId] for [os], or null when it has none (to tell an update). */
    suspend fun latestBuild(productId: String, os: String): String? =
        (GogContent.chooseBuild(account.get("$CONTENT/products/$productId/os/$os/builds?generation=2"), null) as? GogBuildChoice.Ok)?.build?.id

    /** [GogAccount.saveFolders] of [productId]'s newest build. */
    suspend fun saveFolders(productId: String): Pair<GogClient, List<GogFolder>>? {
        val build = (GogContent.chooseBuild(account.get("$CONTENT/products/$productId/os/windows/builds?generation=2"), null) as? GogBuildChoice.Ok)?.build ?: return null
        return account.saveFolders(build.link)
    }

    private suspend fun depotFilesOf(depotManifest: String): List<GogFile> = depotFiles[depotManifest]
        ?: GogContent.parseDepotManifest(GogContent.manifestText(account.getBytes("$META/${GogContent.galaxyPath(depotManifest)}", auth = false)))
            .also { depotFiles[depotManifest] = it }

    private suspend fun endpoints(productId: String): List<GogEndpoint> {
        links[productId]?.takeIf { System.currentTimeMillis() - it.first < LINK_MS }?.let { return it.second }
        val body = account.get("$CONTENT/products/$productId/secure_link?generation=2&_version=2&path=/")
        return GogContent.secureEndpoints(body).also { links[productId] = System.currentTimeMillis() to it }
    }

    /** GOG's files chunk by chunk, fetched several at a time ([ParallelChunkSource]). */
    private val chunked = object : ChunkedFiles {
        private val files = ConcurrentHashMap<String, Pair<GogContent.Ref, GogFile>>()

        fun fileOf(file: PlannedFile): Pair<GogContent.Ref, GogFile> = files.getOrPut(file.ref) {
            val ref = GogContent.parseRef(file.ref) ?: throw SourceException(SourceException.Reason.NOT_FOUND)
            val data = try {
                runBlocking { depotFilesOf(ref.depotManifest) }
            } catch (e: GogException) {
                throw SourceException(reason(e))
            }.firstOrNull { it.path.equals(ref.path, ignoreCase = true) } ?: throw SourceException(SourceException.Reason.NOT_FOUND)
            ref to data
        }

        override fun spans(file: PlannedFile): List<ChunkSpan> {
            var position = 0L
            return fileOf(file).second.chunks.map { c -> ChunkSpan(position, c.size).also { position += c.size } }
        }

        override fun fetch(file: PlannedFile, index: Int, received: (Long) -> Unit): ByteArray {
            val (ref, data) = fileOf(file)
            return runBlocking { fetch(ref.productId, data.chunks[index], received) }
        }
    }

    /** The bytes of a planned GOG file, from the first chunk not fully written. */
    val byteSource = ParallelChunkSource(chunked, check = { file, input ->
        FileCheck.matchesChunks(input, chunked.fileOf(file).second.chunks.map { it.size to it.md5 })
    })

    /** How to tell that a file, or a part of it, is whole. */
    val pieces = Pieces { file -> chunked.fileOf(file).second.chunks.map { it.size to it.md5 } }

    private suspend fun fetch(productId: String, chunk: io.github.prayasj.portkraken.core.gog.GogChunk, received: (Long) -> Unit): ByteArray {
        var last: Exception? = null
        for (endpoint in endpoints(productId).take(3)) {
            try {
                val bytes = account.getBytes(GogContent.chunkUrl(endpoint, chunk.compressedMd5), auth = false)
                received(bytes.size.toLong())
                return GogContent.openChunk(bytes, chunk)
            } catch (e: Exception) {
                last = e
            }
        }
        links.remove(productId)
        throw java.io.IOException(last?.javaClass?.simpleName ?: "chunk")
    }

    companion object {
        private const val CONTENT = "https://content-system.gog.com"
        private const val META = "https://cdn.gog.com/content-system/v2/meta"
        private const val LINK_MS = 30 * 60 * 1000L

        fun reason(e: GogException): SourceException.Reason = when (e.reason) {
            GogException.Reason.SIGNED_OUT, GogException.Reason.NOT_OWNED -> SourceException.Reason.UNAUTHORIZED
            GogException.Reason.UNREACHABLE -> SourceException.Reason.UNREACHABLE
            else -> SourceException.Reason.SERVER
        }
    }
}
