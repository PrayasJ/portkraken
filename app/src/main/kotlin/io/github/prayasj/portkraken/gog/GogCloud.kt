package io.github.prayasj.portkraken.gog

import io.github.prayasj.portkraken.core.cloud.CloudFile
import io.github.prayasj.portkraken.core.cloud.CloudPlan
import io.github.prayasj.portkraken.core.gog.GogClient
import io.github.prayasj.portkraken.core.gog.GogContent
import io.github.prayasj.portkraken.core.gog.GogFolder
import io.github.prayasj.portkraken.core.gog.GogPlaces
import io.github.prayasj.portkraken.core.gog.GogSaves
import io.github.prayasj.portkraken.sources.GameCloud
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/**
 * The cloud saves of a game with GOG, file by file. GOG only tells the hash of a file as it was packed, which
 * depends on who did it: what is inside is known once it was fetched, and remembered.
 */
class GogCloud(private val gog: GogAccount, private val game: GogClient?, private val folders: List<GogFolder>, install: File, user: File) : GameCloud {
    override val places = GogPlaces(folders, install, user)
    override val whole = false

    private var token: String? = null
    private var hashes: Map<String, String> = emptyMap()
    /** Fetched to look inside, and wanted again right after. */
    private val fetched = HashMap<String, ByteArray>()

    private suspend fun access(): String = token ?: gog.gameToken(game ?: throw IOException("no cloud")).also { token = it }

    override suspend fun files(): List<CloudFile> {
        if (game == null || folders.isEmpty()) return emptyList()
        val list = try {
            GogSaves.list(gog.cloud(game, access()).bytes.decodeToString())
        } catch (e: GogException) {
            // Nothing was ever sent there.
            if (e.reason == GogException.Reason.NOT_OWNED) emptyList() else throw e
        }.filter { it.name.substringBefore('/') in folders.map(GogFolder::name) }
        if (list.sumOf { it.size } > MOST) throw IOException("too big")
        hashes = list.associate { it.name to it.hash }
        return list.map { one -> CloudFile(one.name, inside[one.hash] ?: CloudPlan.sha1(fetch(one.name)), one.size, one.time) }
    }

    private suspend fun fetch(name: String): ByteArray {
        val hash = hashes[name] ?: throw IOException("no file")
        fetched[hash]?.let { return it }
        val answer = gog.cloud(game ?: throw IOException("no cloud"), access(), name)
        val packed = answer.packed || GogContent.md5(answer.bytes) == hash
        val bytes = if (packed) GogSaves.unpack(answer.bytes, MOST) else answer.bytes
        inside[hash] = CloudPlan.sha1(bytes)
        if (fetched.values.sumOf { it.size.toLong() } + bytes.size <= MOST) fetched[hash] = bytes
        return bytes
    }

    override suspend fun get(file: CloudFile): ByteArray = fetch(file.name).also { if (CloudPlan.sha1(it) != file.sha1) throw IOException("cloud file") }

    override suspend fun send(changed: Map<String, File>, all: Map<String, File>) {
        for ((name, file) in changed) {
            val bytes = file.readBytes()
            val packed = GogSaves.pack(bytes)
            val hash = GogContent.md5(packed)
            gog.cloud(game ?: throw IOException("no cloud"), access(), name) {
                header("X-Object-Meta-LocalLastModified", GogSaves.time(file.lastModified())).header("Etag", hash).header("Content-Encoding", "gzip").put(packed.toRequestBody(null))
            }
            inside[hash] = CloudPlan.sha1(bytes)
        }
    }

    private companion object {
        const val MOST = 96L shl 20
        /** What is in a packed file, by its hash. */
        val inside = ConcurrentHashMap<String, String>()
    }
}
