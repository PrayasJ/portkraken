package io.github.prayasj.portkraken.sources

import android.util.Log
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.cloud.CloudFile
import io.github.prayasj.portkraken.core.cloud.CloudPlaces
import io.github.prayasj.portkraken.core.cloud.CloudPlan
import io.github.prayasj.portkraken.core.cloud.SteamPlaces
import io.github.prayasj.portkraken.core.epic.EpicFormatException
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.epic.EpicCloud
import io.github.prayasj.portkraken.epic.EpicException
import io.github.prayasj.portkraken.gog.GogCloud
import io.github.prayasj.portkraken.gog.GogException
import io.github.prayasj.portkraken.steam.SteamException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** A store's cloud for one game of the player's. */
interface GameCloud {
    val places: CloudPlaces
    suspend fun files(): List<CloudFile>
    suspend fun get(file: CloudFile): ByteArray

    /** Puts [changed] there; [all] are the files the game has here, for a cloud that keeps each save whole. */
    suspend fun send(changed: Map<String, File>, all: Map<String, File>)

    /** Whether a save sent takes the place of everything the cloud had. */
    val whole: Boolean
}

/**
 * A Steam, Epic or GOG game's saves, between this device and the store's cloud. By itself before a start and after the
 * game ends, whichever side alone went on; when both did, only the player says which. What would be replaced, here or
 * there, is kept first in a copy; nothing is deleted.
 */
class CloudSaves(private val app: PortKrakenApplication) {
    enum class Work { LOOKING, GETTING, SENDING, UNDOING, SYNCING }
    enum class Trouble { OFFLINE, SIGNED_OUT, RUNNING, FAILED }

    /** [state] is null until both sides were looked at. [copies] is how many copies there are to go back to. */
    data class Status(val state: CloudPlan.State? = null, val get: Int = 0, val send: Int = 0, val work: Work? = null, val trouble: Trouble? = null, val copies: Int = 0)

    private class Stop(val why: Trouble) : Exception()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    /** Of the account that is signed in: another one's saves are not this one's. */
    @Volatile private var root = File(app.noBackupFilesDir, "cloud-saves/none")
    private val _status = MutableStateFlow<Map<String, Status>>(emptyMap())
    val status: StateFlow<Map<String, Status>> = _status.asStateFlow()

    fun look(game: PcGame) = run(game, Work.LOOKING) { _, _, _ -> }

    /** Puts the cloud's saves here. */
    fun get(game: PcGame) = run(game, Work.GETTING, ::fetch)

    private suspend fun fetch(cloud: GameCloud, id: String, both: Both) {
        // All of it, and as Steam says it is, before anything here changes.
        val new = both.plan.get.keys.associateWith { cloud.get(it) }
        keep(id, both.plan.get.filterValues { it.isFile }.entries.associate { (one, file) -> one.name to file.readBytes() })
        new.forEach { (one, bytes) -> put(both.plan.get.getValue(one), bytes, one.time) }
    }

    /** Puts the saves that are here in the cloud. */
    fun send(game: PcGame) = run(game, Work.SENDING, ::put)

    private suspend fun put(cloud: GameCloud, id: String, both: Both) {
        val old = both.plan.get.keys.filter { cloud.whole || it.name in both.plan.send }
        keep(id, old.associate { it.name to cloud.get(it) })
        if (both.plan.send.isNotEmpty()) cloud.send(both.plan.send, both.places.here().orEmpty().filterValues { !it.name.startsWith(MARK) })
    }

    /** Puts the newest copy back here. What it replaces is kept as well, so this can be undone too. */
    fun undo(game: PcGame) = run(game, Work.UNDOING) { _, id, both ->
        val copy = copies(id).lastOrNull() ?: return@run
        val files = ZipFile(copy).use { zip -> zip.entries().toList().associate { it.name to zip.getInputStream(it).readBytes() } }
        val places = files.keys.mapNotNull { name -> both.places.file(name)?.let { name to it } }.toMap()
        keep(id, places.filterValues { it.isFile }.mapValues { it.value.readBytes() })
        places.forEach { (name, file) -> put(file, files.getValue(name), System.currentTimeMillis()) }
        copy.delete()
    }

    private class Both(val places: CloudPlaces, val plan: CloudPlan, val cloud: List<CloudFile>)

    /** Brings both sides together where only one went on. Returns how it stands then. */
    suspend fun sync(game: PcGame): Status? {
        if (!has(game)) return null
        _status.update { it + (game.key to (it[game.key] ?: Status()).copy(work = Work.SYNCING, trouble = null)) }
        try {
            perform(game, Work.SYNCING) { cloud, id, both ->
                when (both.plan.state) {
                    CloudPlan.State.CLOUD_NEWER -> fetch(cloud, id, both)
                    CloudPlan.State.HERE_NEWER -> put(cloud, id, both)
                    else -> {}
                }
            }
        } finally {
            _status.update { it + (game.key to (it[game.key] ?: Status()).copy(work = null)) }
        }
        return _status.value[game.key]
    }

    private fun run(game: PcGame, work: Work, block: suspend (GameCloud, String, Both) -> Unit) {
        // Its name for files here.
        val id = game.id.filter { it.isLetterOrDigit() || it in "-_" }.ifEmpty { return }
        if (_status.value[game.key]?.work != null) return
        _status.update { it + (game.key to (it[game.key] ?: Status()).copy(work = work, trouble = null)) }
        scope.launch { perform(game, work, block) }
    }

    private suspend fun perform(game: PcGame, work: Work, block: suspend (GameCloud, String, Both) -> Unit) {
        val id = game.id.filter { it.isLetterOrDigit() || it in "-_" }.ifEmpty { return }
        val trouble = mutex.withLock {
            try {
                val (install, user) = app.windowsGames.savePlaces(game) ?: throw Stop(Trouble.RUNNING)
                val seen = _status.value[game.key]?.state
                val now = open(game, install, user) { cloud ->
                    suspend fun both(): Both {
                        val files = cloud.files()
                        // By itself nothing taken away here is brought back; the player still can.
                        val plan = CloudPlan.of(files, cloud.places, met(id)) { work == Work.SYNCING && mark(it, id, install, user).isFile }
                        return Both(cloud.places, plan, files)
                    }
                    val before = both()
                    // Another device may have gone on since the player looked: then they are asked anew.
                    val asSeen = work == Work.UNDOING || work == Work.SYNCING || before.plan.state == seen
                    if (work == Work.LOOKING || !asSeen) before else {
                        // All of it is held in memory on the way.
                        if (before.plan.get.keys.sumOf { it.size } + (if (cloud.whole) cloud.places.here().orEmpty() else before.plan.send).values.sumOf { it.length() } > MOST) throw IOException("too big")
                        block(cloud, id, before)
                        both()
                    }
                }
                remember(id, now, install, user)
                val plan = now.plan
                _status.update { it + (game.key to Status(plan.state, plan.get.size, plan.send.size)) }
                null
            } catch (e: Stop) {
                e.why
            } catch (e: SteamException) {
                when (e.reason) { SteamException.Reason.UNREACHABLE -> Trouble.OFFLINE; SteamException.Reason.SIGNED_OUT -> Trouble.SIGNED_OUT; else -> Trouble.FAILED }
            } catch (e: EpicException) {
                when (e.reason) { EpicException.Reason.UNREACHABLE -> Trouble.OFFLINE; EpicException.Reason.SIGNED_OUT -> Trouble.SIGNED_OUT; else -> Trouble.FAILED }
            } catch (e: GogException) {
                when (e.reason) { GogException.Reason.UNREACHABLE -> Trouble.OFFLINE; GogException.Reason.SIGNED_OUT -> Trouble.SIGNED_OUT; else -> Trouble.FAILED }
            } catch (e: IOException) {
                failed(work, e)
            } catch (e: EpicFormatException) {
                failed(work, e)
            } catch (e: IllegalArgumentException) {
                // An answer that isn't what it should be.
                failed(work, e)
            }
        }
        _status.update { it + (game.key to (it[game.key] ?: Status()).copy(work = null, trouble = trouble, copies = copies(id).size)) }
    }

    private fun failed(work: Work, e: Exception): Trouble {
        Log.w("CloudSaves", "$work didn't work: ${e.javaClass.simpleName}")
        return Trouble.FAILED
    }

    /** Has [block] work with the game's cloud, and this class with the files of its account. */
    private suspend fun <T> open(game: PcGame, install: File, user: File, block: suspend (GameCloud) -> T): T = when (game.source) {
        FileSource.STEAM -> app.steam.withSession { s ->
            if (s.accountId == 0L) throw SteamException(SteamException.Reason.FAILED)
            root = File(app.noBackupFilesDir, "cloud-saves/steam-${s.accountId}")
            val number = game.id.toInt()
            val rules = s.cloudRules(number)
            block(object : GameCloud {
                override val places = SteamPlaces(install, user, STEAM_ID + s.accountId, s.accountId, rules)
                override val whole = false
                override suspend fun files() = s.cloudFiles(number)
                override suspend fun get(file: CloudFile) = s.cloudGet(number, file)
                override suspend fun send(changed: Map<String, File>, all: Map<String, File>) = s.cloudSend(number, changed)
            })
        }
        FileSource.EPIC -> {
            val account = app.epic.accountId()
            root = File(app.noBackupFilesDir, "cloud-saves/epic-$account")
            block(EpicCloud(app.epic, game.id, app.epicDownloads.item(game.id), install, user, account))
        }
        FileSource.GOG -> {
            root = File(app.noBackupFilesDir, "cloud-saves/gog-${app.gog.userId()}")
            val told = app.gogDownloads.saveFolders(game.id)
            block(GogCloud(app.gog, told?.first, told?.second.orEmpty(), install, user))
        }
        else -> throw IOException("no cloud")
    }

    /** Whether [game]'s store has a cloud PortKraken knows. */
    fun has(game: PcGame) = game.source == FileSource.STEAM || game.source == FileSource.EPIC || game.source == FileSource.GOG

    /** Notes what is the same on both sides, which tells the next time who went on from there. */
    private fun remember(id: String, both: Both, install: File, user: File) {
        val same = both.cloud.filter { one -> one !in both.plan.get && both.places.file(one.name)?.isFile == true }
        // In a folder without the mark, as after a new install, a file that isn't there was never taken away.
        val old = met(id).filterKeys { name -> both.places.file(name)?.let { it.isFile || mark(it, id, install, user).isFile } != false }
        val all = old + same.associate { it.name.lowercase() to it.sha1 }
        write(File(root, "$id.json"), JSONObject(all as Map<*, *>).toString().toByteArray())
        listOf(install, user).filter { it.isDirectory }.forEach { File(it, "$MARK$id").createNewFile() }
    }

    /** The note in the game's or the player's folder that says saves were synced with it; it is gone with the folder. */
    private fun mark(file: File, id: String, install: File, user: File) = File(if (file.startsWith(install)) install else user, "$MARK$id")

    private fun met(id: String): Map<String, String> = try {
        val o = JSONObject(File(root, "$id.json").readText())
        o.keys().asSequence().associateWith { o.getString(it) }
    } catch (_: IOException) {
        emptyMap()
    } catch (_: JSONException) {
        emptyMap()
    }

    private fun copies(id: String): List<File> = File(root, "$id").listFiles { f -> f.name.endsWith(".zip") }.orEmpty().sortedBy { it.name }

    private fun keep(id: String, files: Map<String, ByteArray>) {
        if (files.isEmpty()) return
        val dir = File(root, "$id").apply { mkdirs() }
        val part = File(dir, "new")
        ZipOutputStream(part.outputStream().buffered()).use { zip ->
            files.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        if (!part.renameTo(File(dir, "%015d.zip".format(System.currentTimeMillis())))) throw IOException("no copy")
        copies(id).dropLast(COPIES).forEach(File::delete)
    }

    private fun put(file: File, bytes: ByteArray, time: Long) {
        write(file, bytes)
        if (time > 0) file.setLastModified(time)
    }

    private fun write(file: File, bytes: ByteArray) {
        file.parentFile?.mkdirs()
        val new = File(file.path + ".pk-new")
        new.writeBytes(bytes)
        if (!new.renameTo(file)) {
            new.delete()
            throw IOException("can't be written")
        }
    }

    private companion object {
        const val STEAM_ID = 76561197960265728L
        const val COPIES = 10
        const val MARK = ".portkraken-synced-"
        const val MOST = 96L shl 20
    }
}
