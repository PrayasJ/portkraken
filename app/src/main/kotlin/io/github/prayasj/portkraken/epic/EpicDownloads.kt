package io.github.prayasj.portkraken.epic

import io.github.prayasj.portkraken.core.download.DownloadPick
import io.github.prayasj.portkraken.core.download.DownloadPart
import io.github.prayasj.portkraken.core.download.DownloadOptions
import io.github.prayasj.portkraken.core.catalog.Asset
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.download.ChunkSpan
import io.github.prayasj.portkraken.core.download.ChunkedFiles
import io.github.prayasj.portkraken.core.download.DownloadPlan
import io.github.prayasj.portkraken.core.download.ParallelChunkSource
import io.github.prayasj.portkraken.core.download.PlannedFile
import io.github.prayasj.portkraken.core.download.SharedChunks
import io.github.prayasj.portkraken.core.download.SourceException
import io.github.prayasj.portkraken.core.epic.EpicBuild
import io.github.prayasj.portkraken.core.epic.EpicContent
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.github.prayasj.portkraken.core.epic.EpicItem
import io.github.prayasj.portkraken.core.epic.EpicFile
import io.github.prayasj.portkraken.core.epic.EpicFormatException
import io.github.prayasj.portkraken.core.epic.EpicGame
import io.github.prayasj.portkraken.core.epic.EpicManifest
import kotlinx.coroutines.runBlocking
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * Downloads from the player's Epic Games account: [plan] turns a port's file into a [DownloadPlan]
 * (the current build of the game and of its DLC in the account, the files for the system's language, those pc_files takes), and
 * [byteSource] gives each file's bytes, cut from the build's chunks.
 *
 * Epic only tells about a game's current build, so the manifest a download was planned from is kept
 * on the device ([keep]): a paused one carries on with the same build after a new one is out.
 */
class EpicDownloads(private val account: EpicAccount) {
    private val folder = File(account.context.noBackupFilesDir, "epic")
    private val builds = ConcurrentHashMap<String, Pair<Long, EpicBuild>>()
    private val shared = SharedChunks()

    private class Opened(val manifest: EpicManifest) {
        val files: Map<String, EpicFile> = manifest.files.associateBy { it.path }
    }

    /** The manifests in use, by hash: a big game's takes room, so only the last few. */
    private val opened = object : LinkedHashMap<String, Opened>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Opened>) = size > 3
    }

    /** A build in a plan, with its manifest as downloaded. */
    class Build(val appName: String, val version: String, val hash: String, val manifest: ByteArray, val launchExe: String = "")

    class Planned(val plan: DownloadPlan, val folderName: String, val builds: List<Build>, val launchExe: String = "", val options: DownloadOptions = DownloadOptions())

    suspend fun plan(port: Port, asset: Asset, language: String): Planned {
        account.completeDlc()
        val game = account.match(port, asset)?.game ?: throw EpicException(EpicException.Reason.NOT_OWNED)
        // Epic has no Linux builds.
        if (asset.pcFiles?.build == "linux") throw EpicException(EpicException.Reason.NO_BUILD)
        return plan("${port.id}/${asset.id}", port.name, game, asset.pcFiles, language)
    }

    /** All of [game] and its DLC, to run it as the Windows game it is. */
    suspend fun planGame(key: String, appName: String, pick: DownloadPick): Planned {
        account.completeDlc()
        val game = account.library.value.firstOrNull { it.appName == appName } ?: throw EpicException(EpicException.Reason.NOT_OWNED)
        return plan(key, game.title, game, null, pick.language, pick.without)
    }

    private suspend fun plan(key: String, label: String, game: EpicGame, pcFiles: io.github.prayasj.portkraken.core.catalog.PcFiles?, language: String, without: Set<String> = emptySet()): Planned {
        val found = HashMap<String, Long>()
        val languages = sortedSetOf<String>()
        val told = { files: List<EpicFile> -> EpicContent.options(files).let { (spoken, parts) -> languages += spoken; found += parts }; Unit }
        val read = mutableListOf(read(game, language, without, told))
        val dlcs = EpicContent.dlcOf(game, account.library.value)
        val sizes = HashMap<String, Long>()
        for (dlc in dlcs) {
            if (dlc.appName in without) { sizes[dlc.appName] = 0; continue }
            try {
                read += read(dlc, language).also { (part, _) -> sizes[dlc.appName] = part.files.sumOf { it.size } }
            } catch (e: EpicException) {
                // A DLC with nothing to download (it only unlocks something): the game goes without it.
                if (e.reason != EpicException.Reason.NO_BUILD && e.reason != EpicException.Reason.NOT_OWNED) throw e
            }
        }
        val plan = when (val p = EpicContent.plan(key, label, read.map { it.first }, pcFiles)) {
            is EpicContent.Planned.Ok -> p.plan
            is EpicContent.Planned.WrongGame -> throw EpicException(EpicException.Reason.WRONG_GAME)
        }
        return Planned(plan, EpicContent.folderName(game.title).ifEmpty { game.appName }, read.map { it.second }, read.first().second.launchExe, DownloadOptions(
            languages.toList(),
            dlcs.mapNotNull { d -> sizes[d.appName]?.let { DownloadPart(d.appName, d.title.ifEmpty { "DLC" }, it) } }.sortedBy { it.name } + found.map { (tag, bytes) -> DownloadPart(tag, tag, bytes) }.sortedBy { it.name },
        ))
    }

    /** The files of [game]'s current build in [language]. */
    private suspend fun read(game: EpicGame, language: String, without: Set<String> = emptySet(), told: (List<EpicFile>) -> Unit = {}): Pair<EpicContent.Part, Build> {
        val build = build(game.namespace, game.itemId, game.appName, fresh = true)
        val bytes = download(build)
        val manifest = EpicManifest.parse(bytes, build.secrets)
        told(manifest.files)
        val files = EpicContent.leaveOut(EpicContent.chooseFiles(manifest.files, language), without)
        return EpicContent.Part(game, build.hash, files) to Build(game.appName, build.version, build.hash, bytes, manifest.launchExe)
    }

    /** What Epic says about running [appName], asked once for each of its builds. */
    suspend fun item(appName: String): EpicItem {
        val game = account.library.value.firstOrNull { it.appName == appName } ?: throw EpicException(EpicException.Reason.NOT_OWNED)
        EpicItem.read(account.keptItem(game))?.let { return it }
        val info = account.buildInfo(game.namespace, game.itemId, game.appName)
        val build = EpicContent.build(info)?.takeIf { HASH.matches(it.hash) } ?: throw EpicException(EpicException.Reason.NO_BUILD)
        val command = withContext(Dispatchers.IO) { EpicManifest.parse(file(build.hash).takeIf(File::isFile)?.readBytes() ?: download(build), build.secrets).launchCommand }
        return EpicItem.of(game.itemId, account.itemInfo(game), info, command).also { account.keepItem(game, it.write()) }
    }

    /** Keeps the manifests of a download about to start, and lets go of those no job in [plans] uses. */
    fun keep(planned: Planned, plans: Collection<DownloadPlan>) {
        val used = plans.filter { it.source == EpicContent.SOURCE }
            .flatMapTo(HashSet()) { p -> p.files.mapNotNull { EpicContent.parseRef(it.ref)?.hash } } + planned.builds.map { it.hash }
        folder.mkdirs()
        folder.listFiles().orEmpty().filter { it.name !in used }.forEach { it.delete() }
        planned.builds.forEach { file(it.hash).writeBytes(it.manifest) }
    }

    private fun file(hash: String) = File(folder, hash)

    private suspend fun build(namespace: String, itemId: String, appName: String, fresh: Boolean = false): EpicBuild {
        builds[appName]?.takeIf { !fresh && System.currentTimeMillis() - it.first < BUILD_MS }?.let { return it.second }
        val build = EpicContent.build(account.buildInfo(namespace, itemId, appName)) ?: throw EpicException(EpicException.Reason.NO_BUILD)
        // It names a file on the device too.
        if (!HASH.matches(build.hash)) throw EpicException(EpicException.Reason.FAILED)
        builds[appName] = System.currentTimeMillis() to build
        return build
    }

    /** The build's manifest from the first CDN that gives it whole. */
    private suspend fun download(build: EpicBuild): ByteArray {
        var last: EpicException? = null
        for (url in build.manifestUrls) {
            try {
                val bytes = account.getPublic(url)
                if (EpicManifest.sha1(bytes) == build.hash) return bytes
            } catch (e: EpicException) {
                last = e
            }
        }
        throw EpicException(if (last?.reason == EpicException.Reason.UNREACHABLE) last.reason else EpicException.Reason.FAILED)
    }

    /** The manifest [ref] was planned from: at hand, kept on the device, or Epic's when it is still the current one. */
    private fun open(ref: EpicContent.Ref): Opened = synchronized(opened) {
        opened[ref.hash]?.let { return it }
        val manifest = try {
            runBlocking {
                val saved = file(ref.hash).takeIf { it.exists() }?.readBytes()?.takeIf { EpicManifest.sha1(it) == ref.hash }
                // Only a build with hidden names or chunks has keys, and only the store gives them.
                saved?.let { runCatching { EpicManifest.parse(it) }.getOrNull() } ?: run {
                    val build = build(ref.namespace, ref.itemId, ref.appName)
                    val bytes = saved ?: if (build.hash == ref.hash) download(build) else throw SourceException(SourceException.Reason.NOT_FOUND)
                    EpicManifest.parse(bytes, build.secrets)
                }
            }
        } catch (e: EpicException) {
            throw SourceException(reason(e))
        } catch (e: EpicFormatException) {
            throw SourceException(SourceException.Reason.SERVER)
        }
        Opened(manifest).also { opened[ref.hash] = it }
    }

    private val chunked = object : ChunkedFiles {
        private fun find(file: PlannedFile): Triple<EpicContent.Ref, EpicManifest, EpicFile> {
            val ref = EpicContent.parseRef(file.ref) ?: throw SourceException(SourceException.Reason.NOT_FOUND)
            val build = open(ref)
            return Triple(ref, build.manifest, build.files[ref.path] ?: throw SourceException(SourceException.Reason.NOT_FOUND))
        }

        override fun spans(file: PlannedFile): List<ChunkSpan> {
            var position = 0L
            return find(file).third.parts.map { p -> ChunkSpan(position, p.size.toLong()).also { position += p.size } }
        }

        override fun fetch(file: PlannedFile, index: Int, received: (Long) -> Unit): ByteArray {
            val (ref, manifest, data) = find(file)
            val part = data.parts[index]
            val chunk = shared.get("${ref.hash}/${part.guid}") { runBlocking { chunk(ref, manifest, part.guid, received) } }
            if (part.offset < 0 || part.size < 0 || part.offset > chunk.size - part.size) throw SourceException(SourceException.Reason.SERVER)
            return chunk.copyOfRange(part.offset, part.offset + part.size)
        }
    }

    /** The bytes of a planned Epic file, from the first part not fully written. */
    val byteSource = ParallelChunkSource(chunked)

    private suspend fun chunk(ref: EpicContent.Ref, manifest: EpicManifest, guid: String, received: (Long) -> Unit): ByteArray {
        val chunk = manifest.chunks[guid] ?: throw SourceException(SourceException.Reason.NOT_FOUND)
        val build = try {
            build(ref.namespace, ref.itemId, ref.appName)
        } catch (e: EpicException) {
            // Without network: tried again, then paused.
            if (e.reason == EpicException.Reason.UNREACHABLE) throw IOException("build") else throw SourceException(reason(e))
        }
        var last: Exception? = null
        for (base in build.baseUrls) {
            try {
                return EpicManifest.openChunk(account.getPublic("$base/${manifest.chunkPath(chunk)}").also { received(it.size.toLong()) }, chunk, build.secrets)
            } catch (e: EpicException) {
                last = e
            } catch (e: EpicFormatException) {
                last = e
            }
        }
        builds.remove(ref.appName)
        throw IOException(last?.message ?: "chunk")
    }

    fun signOut() {
        builds.clear()
        folder.deleteRecursively()
    }

    private companion object {
        const val BUILD_MS = 30 * 60 * 1000L
        val HASH = Regex("[0-9a-f]{40}")

        fun reason(e: EpicException): SourceException.Reason = when (e.reason) {
            EpicException.Reason.SIGNED_OUT, EpicException.Reason.NOT_OWNED -> SourceException.Reason.UNAUTHORIZED
            EpicException.Reason.UNREACHABLE -> SourceException.Reason.UNREACHABLE
            else -> SourceException.Reason.SERVER
        }
    }
}
