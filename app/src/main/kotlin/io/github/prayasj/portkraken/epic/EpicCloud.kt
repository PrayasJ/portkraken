package io.github.prayasj.portkraken.epic

import io.github.prayasj.portkraken.core.cloud.CloudFile
import io.github.prayasj.portkraken.core.cloud.CloudPlan
import io.github.prayasj.portkraken.core.epic.EpicItem
import io.github.prayasj.portkraken.core.epic.EpicManifest
import io.github.prayasj.portkraken.core.epic.EpicPlaces
import io.github.prayasj.portkraken.core.epic.EpicSaves
import io.github.prayasj.portkraken.sources.GameCloud
import java.io.File
import java.io.IOException
import java.time.Instant

/** The cloud saves of the game [appName] with Epic, which keeps each save whole and the earlier ones beside it. */
class EpicCloud(
    private val epic: EpicAccount, private val appName: String, private val item: EpicItem, install: File, user: File, private val account: String,
) : GameCloud {
    override val places = EpicPlaces(item, install, user, account)
    override val whole = true

    private var links: Map<String, String> = emptyMap()
    private var base = ""
    private var save: EpicManifest? = null
    private val chunks = HashMap<String, ByteArray>()

    override suspend fun files(): List<CloudFile> {
        chunks.clear()
        save = null
        // Without a folder there is nothing to ask for.
        if (item.saves.isEmpty()) return emptyList()
        links = EpicSaves.links(epic.saves(appName))
        val newest = EpicSaves.newest(links) ?: return emptyList()
        val manifest = EpicManifest.parse(epic.take(links.getValue(newest)))
        save = manifest
        base = newest.substringBeforeLast("/manifests/")
        val time = EpicSaves.time(newest)
        return manifest.files.map { CloudFile(it.path, it.sha1, it.size, time) }
    }

    override suspend fun get(file: CloudFile): ByteArray {
        val manifest = save ?: throw IOException("no save")
        val one = manifest.files.firstOrNull { it.path == file.name } ?: throw IOException("no file")
        val whole = java.io.ByteArrayOutputStream()
        for (part in one.parts) {
            val chunk = manifest.chunks[part.guid] ?: throw IOException("no chunk")
            val bytes = chunks[part.guid] ?: EpicManifest.openChunk(epic.take(links["$base/${manifest.chunkPath(chunk)}"] ?: throw IOException("no chunk")), chunk).also { chunks[part.guid] = it }
            if (part.offset < 0 || part.size < 0 || part.offset + part.size > bytes.size) throw IOException("cloud file")
            whole.write(bytes, part.offset, part.size)
        }
        return whole.toByteArray().also { if (CloudPlan.sha1(it) != file.sha1) throw IOException("cloud file") }
    }

    override suspend fun send(changed: Map<String, File>, all: Map<String, File>) {
        val pack = EpicSaves.pack(appName, account, item.saves, all.mapValues { it.value.readBytes() }, Instant.now())
        val given = EpicSaves.links(epic.askSaves(appName, EpicSaves.ask(pack.keys)), "writeLink")
        // Every one has its place before the first is sent, and the manifest, which makes it a save, goes last.
        val places = pack.keys.associateWith { name -> given[name] ?: given.entries.firstOrNull { it.key.endsWith("/$name") }?.value ?: throw IOException("no place for it") }
        for ((name, bytes) in pack) epic.put(places.getValue(name), bytes)
    }
}
