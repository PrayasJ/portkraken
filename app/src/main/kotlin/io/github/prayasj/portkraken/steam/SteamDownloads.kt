package io.github.prayasj.portkraken.steam

import io.github.prayasj.portkraken.core.download.DownloadPick
import io.github.prayasj.portkraken.core.download.DownloadPart
import io.github.prayasj.portkraken.core.download.DownloadOptions
import `in`.dragonbra.javasteam.enums.EDepotFileFlag
import `in`.dragonbra.javasteam.types.DepotManifest
import io.github.prayasj.portkraken.core.catalog.Asset
import io.github.prayasj.portkraken.core.catalog.Fork
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.download.DownloadPlan
import io.github.prayasj.portkraken.core.download.ChunkSpan
import io.github.prayasj.portkraken.core.download.ChunkedFiles
import io.github.prayasj.portkraken.core.download.ParallelChunkSource
import io.github.prayasj.portkraken.core.download.PlannedFile
import io.github.prayasj.portkraken.core.download.SourceException
import io.github.prayasj.portkraken.core.sources.GameUpdates
import io.github.prayasj.portkraken.core.steam.DepotChoice
import io.github.prayasj.portkraken.core.steam.SteamDepots
import io.github.prayasj.portkraken.core.steam.SteamGrants
import io.github.prayasj.portkraken.core.steam.SteamManifestFile
import io.github.prayasj.portkraken.core.steam.SteamPlanner
import kotlinx.coroutines.runBlocking
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Downloads from the player's Steam: [plan] turns a port's file into a [DownloadPlan] (the depots
 * for its build and language, their manifests, the files pc_files takes), and [byteSource] gives
 * each file's bytes chunk by chunk from Steam's CDN (decrypted, decompressed and checked).
 */
class SteamDownloads(private val account: SteamAccount) {
    private val manifests = ConcurrentHashMap<String, DepotManifest>()

    /** What [plan] found: the plan, and where it goes (Steam's own folder name). */
    data class Planned(val plan: DownloadPlan, val installdir: String, val buildId: Long?, val manifests: Map<Int, Long>, val launchExe: String = "", val options: DownloadOptions = DownloadOptions())

    suspend fun plan(port: Port, fork: Fork?, asset: Asset, language: String): Planned {
        val steam = port.steamFor(fork) ?: throw SteamException(SteamException.Reason.NOT_OWNED)
        return plan("${port.id}/${asset.id}", port.name, steam.installdir, port.game, steam.appid.toInt(), steam.branch ?: "public",
            steam.depots?.map { it.toInt() }, asset.pcFiles, language)
    }

    /** All of a game, to run it as the Windows game it is. */
    suspend fun planGame(key: String, title: String, appId: Int, pick: DownloadPick): Planned =
        plan(key, title, null, title, appId, "public", null, null, pick.language, pick.without.mapNotNullTo(HashSet()) { it.toIntOrNull() }, choose = true)

    private suspend fun plan(
        key: String, label: String, dir: String?, folder: String, appId: Int, branch: String, depots: List<Int>?,
        pcFiles: io.github.prayasj.portkraken.core.catalog.PcFiles?, language: String, skip: Set<Int> = emptySet(), choose: Boolean = false,
    ): Planned = account.withSession { s ->
        if (appId !in account.library.value) throw SteamException(SteamException.Reason.NOT_OWNED)
        val info = s.appInfo(appId)
        val chosen = when (val c = SteamDepots.choose(info.depots, info.branches, pcFiles?.build,
            SteamDepots.steamLanguage(language), branch, depots, account.library.value, skip)) {
            is DepotChoice.Ok -> c.depots
            is DepotChoice.PasswordBranch -> throw SteamException(SteamException.Reason.PASSWORD_BRANCH)
            is DepotChoice.NoBranch, is DepotChoice.NoDepots -> throw SteamException(SteamException.Reason.NO_DEPOTS)
            is DepotChoice.MissingDlc -> throw SteamException(SteamException.Reason.MISSING_DLC)
        }
        // A port's catalog names its depots: it needs every one of them.
        val got = SteamGrants.granted(appId, chosen, required = !depots.isNullOrEmpty()) { app, depot, manifestId ->
            try {
                s.manifest(app, depot.id, manifestId, branch)
            } catch (e: SteamException) {
                if (e.reason != SteamException.Reason.NOT_OWNED) throw e
                null
            }
        } ?: throw SteamException(SteamException.Reason.NOT_OWNED)
        val files = got.flatMap { (app, depot, manifestId, m) ->
            manifests[key(depot.id, manifestId)] = m
            m.files.filter { EDepotFileFlag.Directory !in it.flags }.map {
                SteamManifestFile(depot.id, manifestId, it.fileName.replace('\\', '/'), it.totalSize, hex(it.fileHash).takeIf { h -> h.length == 40 && h.any { c -> c != '0' } })
            }
        }
        val installdir = dir ?: info.installdir ?: folder
        val plan = SteamPlanner.plan(key, label, appId, files, pcFiles, got.associate { it.depot.id to it.appId })
        val options = if (!choose) DownloadOptions() else {
            val (languages, dlc) = SteamDepots.options(info.depots, account.library.value)
            val names = if (dlc.isEmpty()) emptyMap() else s.appNames(dlc.keys.toList())
            DownloadOptions(languages, dlc.map { (id, bytes) -> DownloadPart("$id", names[id] ?: "DLC $id", bytes) }.sortedBy { it.name })
        }
        Planned(plan, installdir, info.buildId, got.associate { it.depot.id to it.manifest }, info.launchExe, options)
    }

    /** The files of a Workshop item, all of them. */
    suspend fun planWorkshop(key: String, item: WorkshopItem): DownloadPlan = account.withSession { s ->
        if (item.manifest == 0L) throw SteamException(SteamException.Reason.NO_DEPOTS)
        val depot = s.workshopDepot(item.appId)
        val m = s.manifest(item.appId, depot, item.manifest, "public")
        manifests[key(depot, item.manifest)] = m
        val files = m.files.filter { EDepotFileFlag.Directory !in it.flags }
            .map { f -> f to f.fileName.replace('\\', '/') }
        // The item's author chose these names.
        if (files.isEmpty() || files.any { io.github.prayasj.portkraken.core.library.SaveBackupRules.safePath(it.second) == null }) throw SteamException(SteamException.Reason.NO_DEPOTS)
        DownloadPlan(key, SteamPlanner.SOURCE, item.title, files.map { (f, path) ->
            PlannedFile(path, f.totalSize, hex(f.fileHash).takeIf { h -> h.length == 40 && h.any { c -> c != '0' } }, SteamPlanner.ref(item.appId, depot, item.manifest, f.fileName))
        })
    }

    /** Steam's files chunk by chunk, fetched several at a time ([ParallelChunkSource]). */
    private val chunked = object : ChunkedFiles {
        private val chunksOf = ConcurrentHashMap<String, List<`in`.dragonbra.javasteam.types.ChunkData>>()

        private fun chunks(file: PlannedFile): Pair<SteamPlanner.Ref, List<`in`.dragonbra.javasteam.types.ChunkData>> {
            val ref = SteamPlanner.parseRef(file.ref) ?: throw SourceException(SourceException.Reason.NOT_FOUND)
            val list = chunksOf.getOrPut(file.ref) {
                val manifest = manifests[key(ref.depotId, ref.manifestId)] ?: try {
                    runBlocking { account.withSession { it.manifest(ref.appId, ref.depotId, ref.manifestId, "public") } }
                        .also { manifests[key(ref.depotId, ref.manifestId)] = it }
                } catch (e: SteamException) {
                    throw SourceException(reason(e))
                }
                val wanted = ref.path.replace('\\', '/').lowercase(Locale.ROOT)
                val data = manifest.files.firstOrNull { it.fileName.replace('\\', '/').lowercase(Locale.ROOT) == wanted }
                    ?: throw SourceException(SourceException.Reason.NOT_FOUND)
                data.chunks.sortedBy { it.offset }
            }
            return ref to list
        }

        override fun spans(file: PlannedFile): List<ChunkSpan> = chunks(file).second.map { ChunkSpan(it.offset, it.uncompressedLength.toLong()) }

        override fun fetch(file: PlannedFile, index: Int, received: (Long) -> Unit): ByteArray {
            val (ref, list) = chunks(file)
            return try {
                runBlocking { account.withSession { it.chunk(ref.appId, ref.depotId, list[index]) } }.also { received(list[index].compressedLength.toLong()) }
            } catch (e: SteamException) {
                throw SourceException(reason(e))
            }
        }
    }

    /** The bytes of a planned Steam file, from the first chunk not fully written. */
    val byteSource = ParallelChunkSource(chunked)

    /** Steam's current build of [appId] on [branch], for the depots in [depots] (to tell an update). */
    suspend fun currentRecord(appId: Int, branch: String, depots: Set<Int>): GameUpdates.SteamRecord = account.withSession { s ->
        val info = s.appInfo(appId)
        GameUpdates.SteamRecord(info.buildId?.toString(), depots.mapNotNull { id ->
            info.depots.firstOrNull { it.id == id }?.manifests?.get(branch)?.let { id to it }
        }.toMap())
    }

    private fun key(depot: Int, manifest: Long) = "$depot/$manifest"

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }

    companion object {
        fun reason(e: SteamException): SourceException.Reason = when (e.reason) {
            SteamException.Reason.SIGNED_OUT, SteamException.Reason.NOT_OWNED -> SourceException.Reason.UNAUTHORIZED
            SteamException.Reason.UNREACHABLE, SteamException.Reason.RATE_LIMITED -> SourceException.Reason.UNREACHABLE
            else -> SourceException.Reason.SERVER
        }
    }
}
