package io.github.prayasj.portkraken.sources

import io.github.prayasj.portkraken.core.library.DownloadRules
import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import android.util.Log
import androidx.core.net.toUri
import io.github.prayasj.portkraken.core.download.ByteSource
import io.github.prayasj.portkraken.core.download.DownloadCodec
import io.github.prayasj.portkraken.core.download.DownloadJob
import io.github.prayasj.portkraken.core.download.DownloadMeter
import io.github.prayasj.portkraken.core.download.DownloadPace
import io.github.prayasj.portkraken.core.download.DownloadPlan
import io.github.prayasj.portkraken.core.download.DownloadRetry
import io.github.prayasj.portkraken.core.download.DownloadSpace
import io.github.prayasj.portkraken.core.download.DownloadState
import io.github.prayasj.portkraken.core.download.DownloadTuning
import io.github.prayasj.portkraken.core.download.ZipPack
import io.github.prayasj.portkraken.core.download.FileCheck
import io.github.prayasj.portkraken.core.download.GameFileWriter
import io.github.prayasj.portkraken.core.download.LocalFileWriter
import io.github.prayasj.portkraken.core.download.ParallelChunkSource
import io.github.prayasj.portkraken.core.download.SourceException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * PortKraken's queue for game files from the player's sources (RomM now; Steam and GOG next): each
 * job is a [DownloadPlan] written by a [GameFileWriter] (app storage or a folder the player chose),
 * two at a time, resumable, checked by hash, kept on disk so after PortKraken closes it shows paused
 * with Resume. Progress shows in the "copies" notification (PcCopyService). Nothing is logged.
 */
class GameDownloads(
    private val context: Context,
    private val gate: DownloadGate,
    /** Gives the bytes of each source ("romm", "steam"...), or null when it isn't connected. */
    private val sources: (String) -> ByteSource?,
    /** May have a plan's bytes come from somewhere nearer than its source. */
    private val nearer: (DownloadPlan, ByteSource) -> ByteSource = { _, source -> source },
) {
    /** Where a job writes. */
    sealed interface Target {
        data class Dir(val path: String) : Target
        data class Tree(val uri: String, val base: String) : Target
    }

    sealed interface Status {
        data object Queued : Status
        data class Running(val bytes: Long, val total: Long?, val pace: DownloadPace) : Status
        data class Paused(val bytes: Long, val total: Long?) : Status
        /** Stopped by the player's own rules (Wi-Fi only...): it goes on by itself. */
        data class Waiting(val reason: DownloadRules.Wait, val bytes: Long, val total: Long?) : Status
        /** The files are downloaded and being packed into the port's .zip. */
        data class Zipping(val bytes: Long, val total: Long?) : Status
        /** A finished download's files, being looked at again ([repair]). */
        data class Checking(val bytes: Long, val total: Long?) : Status
        data class NoSpace(val neededBytes: Long) : Status
        data class Failed(val reason: SourceException.Reason?, val badHash: Boolean = false) : Status
        data object Done : Status
    }

    data class Item(val plan: DownloadPlan, val target: Target, val status: Status, val spaceFactor: Int = 1, val zip: String? = null) {
        val key: String get() = plan.key
        val label: String get() = plan.label
        val fileName: String get() = plan.files.firstOrNull()?.path?.substringAfterLast('/') ?: plan.label

        /** The first file on disk, for jobs written to app storage (a RomM download to prepare). */
        val firstFile: File? get() = (target as? Target.Dir)?.let { File(it.path, plan.files.first().path) }

        /** The .zip the files were packed into, for a port that takes them so. */
        val zipFile: File? get() = zip?.let(::File)
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val slots = Semaphore(MAX_PARALLEL)
    private val jobs = HashMap<String, Job>()
    private val stopping = HashSet<String>()
    /** Jobs the player said to download now, whatever the rules. */
    private val hurried = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** Jobs that wait for the network, and that the player said to try now. */
    private val nudged = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val root = File(context.applicationContext.noBackupFilesDir, "downloads")
    private val _items = MutableStateFlow(restore())

    val items: StateFlow<Map<String, Item>> = _items.asStateFlow()

    init {
        // PortKraken was closed in the middle of them.
        if (_items.value.values.any { (it.status as? Status.Waiting)?.reason == DownloadRules.Wait.NETWORK }) runCatching { WaitingDownloadsWorker.schedule(context, gate.rules.value) }
    }

    private val _repairs = MutableStateFlow<Map<String, Repair>>(emptyMap())
    /** How the last [repair] of each job went, since PortKraken was opened. */
    val repairs: StateFlow<Map<String, Repair>> = _repairs.asStateFlow()

    /** [Found.files] had to be fetched again: 0 when all were whole. */
    sealed interface Repair {
        data class Found(val files: Int) : Repair
        data object CouldNotCheck : Repair
    }

    /**
     * Queues [plan] into [target]; [spaceFactor] 2 leaves room to prepare the file afterwards, and
     * [zip] packs the files into that .zip once downloaded (then the downloaded files go).
     */
    fun start(plan: DownloadPlan, target: Target, spaceFactor: Int = 1, zip: File? = null) {
        synchronized(jobs) {
            // Resume while a pause is still settling: the new run waits for the old one to stop.
            val previous = jobs[plan.key]?.takeIf { it.isActive }
            if (previous != null && plan.key !in stopping) return
            if (previous == null) stopping.remove(plan.key)
            // Another plan under the same key (a new build): what was done of the old one doesn't count.
            if (_items.value[plan.key]?.plan?.let { it != plan } == true) File(dir(plan.key), "state.json").delete()
            val item = Item(plan, target, Status.Queued, spaceFactor, zip?.path)
            _items.update { it + (plan.key to item) }
            persist(item)
            jobs[plan.key] = scope.launch {
                if (previous != null) {
                    previous.join()
                    synchronized(jobs) { stopping.remove(plan.key) }
                    set(plan.key, Status.Queued)
                }
                slots.withPermit { run(plan.key) }
            }
        }
        PcCopyService.start(context)
    }

    fun resume(key: String) {
        val item = _items.value[key] ?: return
        val waits = (item.status as? Status.Waiting)?.reason
        if (waits == DownloadRules.Wait.NETWORK) nudged += key
        // Asked for while it waits: the player knows better than the rules.
        else if (waits != null) hurried += key
        start(item.plan, item.target, item.spaceFactor, item.zipFile)
    }

    /**
     * Looks at every file of a finished download and fetches again those missing or damaged. While
     * it looks, the job is still finished on disk: stopping it, or closing PortKraken, changes nothing.
     */
    fun repair(key: String) {
        synchronized(jobs) {
            val item = _items.value[key] ?: return
            // Packed into a .zip, the files themselves are gone.
            if (item.status != Status.Done || item.zip != null || jobs[key]?.isActive == true) return
            stopping.remove(key)
            _repairs.update { it - key }
            set(key, Status.Checking(0, item.plan.totalBytes), save = false)
            jobs[key] = scope.launch { slots.withPermit { check(key, item) } }
        }
        PcCopyService.start(context)
    }

    /** Kept on disk while a repair fetches files, also if PortKraken closes: the rest of the game is whole, so it's never deleted. */
    private fun repairMark(key: String) = File(dir(key), "repair")

    /** Whether [key]'s download is of the files a [repair] found missing or damaged. */
    fun isRepairing(key: String): Boolean = repairMark(key).exists()

    private fun check(key: String, item: Item) {
        var last = 0L
        val good = try {
            val own = (sources(item.plan.source) as? ParallelChunkSource)?.check
            // Without its hashes (signed out of GOG), the sizes alone would call a damaged file whole.
            if (own == null && item.plan.files.any { it.sha1 == null && it.version != null }) throw SourceException(SourceException.Reason.UNAUTHORIZED)
            FileCheck(item.plan, writer(item.target), own, { bytes ->
                val now = System.currentTimeMillis()
                if (now - last >= 250) {
                    last = now
                    set(key, Status.Checking(bytes, item.plan.totalBytes), save = false)
                }
            }, { synchronized(jobs) { key in stopping } }).run()
        } catch (e: Exception) {
            _repairs.update { it + (key to Repair.CouldNotCheck) }
            null
        }
        if (good == null || good.size == item.plan.files.size) {
            if (good != null) _repairs.update { it + (key to Repair.Found(0)) }
            return set(key, Status.Done, save = false)
        }
        _repairs.update { it + (key to Repair.Found(item.plan.files.size - good.size)) }
        writeState(key, DownloadState(done = good))
        repairMark(key).createNewFile()
        set(key, Status.Queued)
        run(key)
    }

    /**
     * A new build of a downloaded game: [plan] is the whole new build, and only the files not in
     * [unchanged] are fetched (the rest are already there).
     */
    fun startUpdate(plan: DownloadPlan, target: Target, unchanged: Set<String>, zip: File? = null, spaceFactor: Int = 1) {
        synchronized(jobs) { if (jobs[plan.key]?.isActive == true) return }
        _items.update { it - plan.key }
        _repairs.update { it - plan.key }
        repairMark(plan.key).delete()
        dir(plan.key).deleteRecursively()
        writeState(plan.key, DownloadState(done = unchanged))
        start(plan, target, spaceFactor, zip)
    }

    /**
     * Deletes the files of a finished job (and its .zip, and the game's own folder in the games
     * folder), and forgets it. Returns about how many bytes were freed.
     */
    fun deleteFiles(key: String, keepFolder: Boolean): Long {
        val item = _items.value[key] ?: return 0
        var freed = 0L
        runCatching {
            item.zipFile?.let { z -> if (z.exists()) { freed += z.length(); z.delete() } }
            val target = item.target
            if (item.zip == null && !keepFolder && target is Target.Tree && target.base.isNotBlank()) {
                // The game's own folder in the games folder: gone in one go, not file by file.
                freed += item.plan.totalBytes ?: 0
                SafWriter(context, target.uri.toUri(), "").delete(target.base)
            } else if (item.zip == null) {
                val writer = writer(item.target)
                item.plan.files.forEach { f ->
                    val size = writer.size(f.path)
                    if (size != null) freed += size
                    writer.delete(f.path)
                    writer.delete(f.path + DownloadJob.PART)
                }
            }
        }
        forget(key)
        return freed
    }

    fun pause(key: String) = synchronized(jobs) { stopping += key }

    /** Stops and deletes what was downloaded for [key]. */
    fun cancel(key: String) {
        synchronized(jobs) {
            stopping += key
            jobs[key]?.cancel()
        }
        _items.value[key]?.let { item ->
            runCatching {
                val writer = writer(item.target)
                item.plan.files.forEach { f ->
                    writer.delete(f.path + DownloadJob.PART)
                    if (item.status != Status.Done && item.status !is Status.Checking && !isRepairing(key)) writer.delete(f.path)
                }
            }
        }
        forget(key)
    }

    /** Forgets a finished job (once its files were taken). */
    fun clear(key: String) = forget(key)

    private fun forget(key: String) {
        _items.update { it - key }
        _repairs.update { it - key }
        dir(key).deleteRecursively()
    }

    /** Downloads until it is done, stopped by the player, or can't go on; what is only a bad moment is waited out. */
    private fun run(key: String) {
        val retry = DownloadRetry()
        while (true) {
            val rest = attempt(key, retry) ?: return
            if (!rest(key, rest)) return
        }
    }

    /** Waits [ms], or until the connection is back or the player asks for it. False when the player stopped it. */
    private fun rest(key: String, ms: Long): Boolean {
        nudged -= key
        val until = SystemClock.elapsedRealtime() + ms
        var gone = !online()
        while (true) {
            val waiting = _items.value[key]?.status as? Status.Waiting ?: return false
            if (synchronized(jobs) { key in stopping }) {
                set(key, Status.Paused(waiting.bytes, waiting.total))
                return false
            }
            if (nudged.remove(key)) return true
            val online = online()
            // Back again: a moment for it to settle.
            if (online && gone) { Thread.sleep(1_000); return true }
            gone = !online
            if (online && SystemClock.elapsedRealtime() >= until) return true
            Thread.sleep(500)
        }
    }

    private fun online(): Boolean = context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null

    /** One go at it. How long to wait before the next one; null when there is none, and its status says why. */
    private fun attempt(key: String, retry: DownloadRetry): Long? {
        fun end(status: Status): Long? { set(key, status); return null }
        val item = _items.value[key] ?: return null
        val source = sources(item.plan.source)?.let { nearer(item.plan, it) } ?: return end(Status.Failed(SourceException.Reason.UNAUTHORIZED))
        val writer = runCatching { writer(item.target) }.getOrNull() ?: return end(Status.Failed(SourceException.Reason.SERVER))
        var state = readState(key)
        val has = item.plan.files.filter { it.path in state.done }.sumOf { it.size ?: 0 } + state.partial.values.sum()
        rule(key)?.let { waitFor(key, it, has, item.plan.totalBytes); return null }
        val missing = DownloadSpace.missing(item.plan, state, writer.freeBytes(), item.spaceFactor)
        if (missing > 0) return end(Status.NoSpace(missing + (writer.freeBytes() ?: 0) - DownloadSpace.MARGIN))
        val done = AtomicLong(has)
        val network = AtomicLong()
        // By the clock and not by what arrives, so that a download that hangs shows it.
        val ticker = scope.launch {
            val meter = DownloadMeter(item.plan.totalBytes)
            while (isActive) {
                val bytes = done.get()
                set(key, Status.Running(bytes, item.plan.totalBytes, meter.at(SystemClock.elapsedRealtime(), network.get(), bytes)), save = false)
                delay(TICK_MS)
            }
        }
        val parallel = if (item.plan.source in CHUNKED) DownloadTuning.FILES else 1
        val job = DownloadJob(item.plan, writer, source, state, { s -> state = s; writeState(key, s) }, { bytes -> done.set(bytes) }, { synchronized(jobs) { key in stopping } || rule(key) != null }, parallelFiles = parallel, received = { network.addAndGet(it) })
        val outcome = runCatching { job.run() }.getOrElse { DownloadJob.Outcome.Failed(SourceException.Reason.SERVER) }
        // It has the last word before what follows does.
        runBlocking { ticker.cancelAndJoin() }
        if (outcome == DownloadJob.Outcome.Done) {
            repairMark(key).delete()
            hurried -= key
        }
        when (outcome) {
            DownloadJob.Outcome.Done -> if (item.zip != null) pack(key, item) else set(key, Status.Done)
            DownloadJob.Outcome.Stopped -> if (_items.value.containsKey(key)) {
                val rule = if (synchronized(jobs) { key in stopping }) null else rule(key)
                if (rule != null) waitFor(key, rule, job.doneBytes(), item.plan.totalBytes) else set(key, Status.Paused(job.doneBytes(), item.plan.totalBytes))
            }
            is DownloadJob.Outcome.Failed, is DownloadJob.Outcome.BadHash -> if (_items.value.containsKey(key)) {
                val bytes = job.doneBytes()
                val wait = retry.after(outcome, bytes)
                Log.i("GameDownloads", "stopped by ${(outcome as? DownloadJob.Outcome.Failed)?.reason ?: "a damaged file, ${(outcome as? DownloadJob.Outcome.BadHash)?.path?.substringAfterLast('/')}"}, again in $wait ms")
                if (wait != null) {
                    set(key, Status.Waiting(DownloadRules.Wait.NETWORK, bytes, item.plan.totalBytes))
                    return wait
                }
                set(key, if (outcome is DownloadJob.Outcome.Failed) Status.Failed(outcome.reason) else Status.Failed(null, badHash = true))
            }
        }
        return null
    }

    private fun rule(key: String): DownloadRules.Wait? = if (key in hurried) null else gate.waitsFor()

    private fun waitFor(key: String, rule: DownloadRules.Wait, bytes: Long, total: Long?) {
        set(key, Status.Waiting(rule, bytes, total))
        WaitingDownloadsWorker.schedule(context, gate.rules.value)
    }

    /** Tries the waiting downloads again (the rules changed, or may be met now); whether there were any. */
    fun resumeWaiting(): Boolean {
        val waiting = _items.value.values.filter { it.status is Status.Waiting }
        waiting.forEach { start(it.plan, it.target, it.spaceFactor, it.zipFile) }
        return waiting.isNotEmpty()
    }

    /** Whether any is under way, or about to be. */
    fun busy(): Boolean = _items.value.values.any { it.status is Status.Running || it.status == Status.Queued }

    /** The time Android gave ran out: what still runs waits for the next turn. */
    fun backToWaiting() {
        if (busy() || _items.value.values.any { it.status is Status.Waiting }) WaitingDownloadsWorker.schedule(context, gate.rules.value)
    }

    /** The files of a finished job are somewhere else now (see [GameMover]). */
    fun retarget(key: String, target: Target) {
        val item = _items.value[key]?.copy(target = target) ?: return
        _items.update { it + (key to item) }
        persist(item)
    }

    /** Packs a finished job's files into its .zip, then deletes them. */
    private fun pack(key: String, item: Item) {
        val dir = File((item.target as? Target.Dir)?.path ?: return set(key, Status.Failed(SourceException.Reason.SERVER)))
        val total = item.plan.totalBytes
        var last = 0L
        val packed = runCatching {
            ZipPack.pack(dir, item.plan.files.map { it.path }, File(item.zip!!), progress = { bytes ->
                val now = System.currentTimeMillis()
                if (now - last >= 250) {
                    last = now
                    set(key, Status.Zipping(bytes, total), save = false)
                }
            }, shouldStop = { synchronized(jobs) { key in stopping } })
        }.getOrElse { false }
        if (packed) {
            dir.deleteRecursively()
            set(key, Status.Done)
        } else if (_items.value.containsKey(key)) {
            set(key, if (synchronized(jobs) { key in stopping }) Status.Paused(item.plan.totalBytes ?: 0, total) else Status.Failed(SourceException.Reason.SERVER))
        }
    }

    private fun writer(target: Target): GameFileWriter = when (target) {
        is Target.Dir -> LocalFileWriter(File(target.path).apply { mkdirs() })
        is Target.Tree -> SafWriter(context, target.uri.toUri(), target.base)
    }

    private fun set(key: String, status: Status, save: Boolean = true) {
        var updated: Item? = null
        _items.update { all ->
            val item = all[key] ?: return@update all
            updated = item.copy(status = status)
            all + (key to updated!!)
        }
        if (save) updated?.let(::persist)
    }

    // ---- on disk: one folder per job with its plan, target, status and progress

    private fun dir(key: String) = File(root, key.replace(Regex("[^A-Za-z0-9._-]"), "_"))

    private fun persist(item: Item) = runCatching {
        val d = dir(item.key).apply { mkdirs() }
        File(d, "plan.json").writeText(DownloadCodec.encodePlan(item.plan))
        val target = when (val t = item.target) {
            is Target.Dir -> JSONObject().put("dir", t.path)
            is Target.Tree -> JSONObject().put("tree", t.uri).put("base", t.base)
        }
        if (item.zip != null) target.put("zip", item.zip)
        // Under way, it goes on by itself after PortKraken was closed; only the player pauses it.
        val waits = (item.status as? Status.Waiting)?.reason ?: DownloadRules.Wait.NETWORK.takeIf { item.status == Status.Queued }
        File(d, "job.json").writeText(target.put("factor", item.spaceFactor).put("done", item.status == Status.Done).put("waits", waits?.name).toString())
    }

    private fun readState(key: String): DownloadState =
        runCatching { DownloadCodec.decodeState(File(dir(key), "state.json").readText()) }.getOrDefault(DownloadState())

    private fun writeState(key: String, state: DownloadState) = runCatching {
        // A download that was cancelled is still stopping: it must not leave its folder behind again.
        if (_items.value[key] == null) return@runCatching
        File(dir(key).apply { mkdirs() }, "state.json").writeText(DownloadCodec.encodeState(state))
    }

    /** After PortKraken restarts: finished jobs stay done, the rest come back paused. */
    private fun restore(): Map<String, Item> = root.listFiles().orEmpty().mapNotNull { d ->
        runCatching {
            val plan = DownloadCodec.decodePlan(File(d, "plan.json").readText())
            val job = JSONObject(File(d, "job.json").readText())
            val target = if (job.has("tree")) Target.Tree(job.getString("tree"), job.optString("base")) else Target.Dir(job.getString("dir"))
            val state = runCatching { DownloadCodec.decodeState(File(d, "state.json").readText()) }.getOrDefault(DownloadState())
            val bytes = plan.files.filter { it.path in state.done }.sumOf { it.size ?: 0 } + state.partial.values.sum()
            val waits = DownloadRules.Wait.entries.firstOrNull { it.name == job.optString("waits") }
            val status = if (job.optBoolean("done")) Status.Done else if (waits != null) Status.Waiting(waits, bytes, plan.totalBytes) else Status.Paused(bytes, plan.totalBytes)
            Item(plan, target, status, job.optInt("factor", 1), job.optString("zip").ifEmpty { null })
        }.getOrNull()
    }.associateBy { it.key }

    private companion object {
        const val MAX_PARALLEL = 2
        const val TICK_MS = 500L
        /** Sources whose files come in chunks: several files at a time. */
        val CHUNKED = setOf("steam", "gog", "epic", "amazon")
    }
}
