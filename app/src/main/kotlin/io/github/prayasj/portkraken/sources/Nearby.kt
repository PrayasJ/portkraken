package io.github.prayasj.portkraken.sources

import android.content.Context
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import androidx.core.content.edit
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.download.ByteSource
import io.github.prayasj.portkraken.core.download.DownloadPlan
import io.github.prayasj.portkraken.core.download.SourceException
import io.github.prayasj.portkraken.core.gog.GogContent
import io.github.prayasj.portkraken.core.near.NearOffer
import io.github.prayasj.portkraken.core.near.NearPeer
import io.github.prayasj.portkraken.core.near.NearServer
import io.github.prayasj.portkraken.core.near.NearSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.net.Inet4Address
import java.util.concurrent.ConcurrentHashMap

/**
 * Copies an installed PC game between the player's own devices over their Wi-Fi, with nothing in between. The
 * device that gets it downloads as always, with the plan of its own store account; only the bytes come from
 * the other device, checked like the store's.
 */
class Nearby(private val app: PortKrakenApplication) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsd = app.getSystemService(NsdManager::class.java)
    val ownName: String = Build.MODEL.ifBlank { "Android" }

    // ---- giving

    /** Another device asks for the game, and shows this [code] if it is the one it says. */
    data class Question(val name: String, val code: String)

    data class Giving(val key: String, val title: String, val address: String?, val question: Question? = null, val to: String? = null, val bytes: Long = 0)

    private val _giving = MutableStateFlow<Giving?>(null)
    val giving: StateFlow<Giving?> = _giving.asStateFlow()
    private var server: NearServer? = null
    private var watch: Job? = null
    private var answer: CompletableDeferred<Boolean>? = null
    private var registered: NsdManager.RegistrationListener? = null

    /** Whether all of [game] is here as its store gave it. */
    fun canGive(game: PcGame): Boolean =
        app.gameDownloads.items.value[app.windowsGames.jobKey(game)]?.let { it.status == GameDownloads.Status.Done && it.target is GameDownloads.Target.Dir } == true

    /** Offers [game] in this Wi-Fi until [stop], or until nobody wanted it for a while. False when that can't be. */
    fun give(game: PcGame): Boolean {
        stop()
        val item = app.gameDownloads.items.value[app.windowsGames.jobKey(game)]?.takeIf { canGive(game) } ?: return false
        val dir = File((item.target as GameDownloads.Target.Dir).path)
        return give(NearOffer(game.key, game.title, dir, item.plan.files.mapNotNull { f -> f.size?.let { f.path to it } }.toMap()))
    }

    /** Offers a copy of the saves of [game] the same way. */
    fun giveSaves(game: PcGame, copy: File): Boolean {
        stop()
        val given = File(app.cacheDir, "near/$SAVED")
        try { given.parentFile?.mkdirs(); copy.copyTo(given, overwrite = true) } catch (e: IOException) { return false }
        return give(NearOffer(SAVES + game.key, game.title, given.parentFile!!, mapOf(SAVED to given.length())))
    }

    private fun give(offer: NearOffer): Boolean {
        val made = try { NearServer(offer, ownName, ::ask) } catch (e: IOException) { return false }
        server = made
        _giving.value = Giving(offer.key, offer.title, address()?.let { "$it:${made.port}" })
        register(made.port)
        PcCopyService.start(app)
        watch = scope.launch {
            var idle = 0
            while (true) {
                delay(1_000)
                val sent = made.sent
                val before = _giving.value ?: return@launch
                idle = if (sent != before.bytes || before.question != null) 0 else idle + 1
                if (sent != before.bytes) _giving.update { it?.copy(bytes = sent) }
                if (idle >= IDLE_S) return@launch stop()
            }
        }
        return true
    }

    /** On a thread of the server: the player decides. */
    private fun ask(name: String, code: String): Boolean = runBlocking {
        val wait = CompletableDeferred<Boolean>()
        answer = wait
        _giving.update { it?.copy(question = Question(name, code)) }
        val yes = withTimeoutOrNull(THINKING_MS) { wait.await() } ?: false
        _giving.update { it?.copy(question = null, to = if (yes) name else it.to) }
        yes
    }

    fun answer(yes: Boolean) { answer?.complete(yes) }

    fun stop() {
        watch?.cancel()
        answer?.complete(false)
        registered?.let { runCatching { nsd?.unregisterService(it) } }
        registered = null
        server?.close()
        server = null
        _giving.value = null
    }

    private fun register(port: Int) {
        val info = NsdServiceInfo().apply { serviceName = ownName; serviceType = TYPE; setPort(port) }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            // The address can still be typed.
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) { Log.w("Nearby", "not announced: $error") }
        }
        registered = listener
        runCatching { nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
    }

    private fun address(): String? {
        val network = app.getSystemService(ConnectivityManager::class.java) ?: return null
        return network.getLinkProperties(network.activeNetwork ?: return null)?.linkAddresses?.map { it.address }?.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
    }

    // ---- getting

    data class Found(val name: String, val host: String, val port: Int)

    /** The devices that offer a game in this Wi-Fi now, while somebody listens. */
    @Suppress("DEPRECATION") // What replaces it is only there from Android 14 on.
    fun find(): Flow<List<Found>> = callbackFlow {
        val found = LinkedHashMap<String, Found>()
        val waiting = ArrayDeque<NsdServiceInfo>()
        var resolving = false
        // Android looks up one address at a time.
        fun next() {
            synchronized(found) {
                if (resolving) return
                val info = waiting.removeFirstOrNull() ?: return
                resolving = true
                fun done(now: Found?) {
                    synchronized(found) {
                        resolving = false
                        if (now != null && now.port != server?.port) found[info.serviceName] = now
                        trySend(found.values.toList())
                    }
                    next()
                }
                runCatching {
                    nsd?.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, error: Int) = done(null)
                        override fun onServiceResolved(info: NsdServiceInfo) = done(info.host?.hostAddress?.let { Found(info.serviceName, it, info.port) })
                    })
                }.onFailure { resolving = false }
            }
        }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) { Log.w("Nearby", "can't look around: $error") }
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) { synchronized(found) { waiting += info }; next() }
            override fun onServiceLost(info: NsdServiceInfo) { synchronized(found) { found -= info.serviceName; trySend(found.values.toList()) } }
        }
        trySend(emptyList())
        runCatching { nsd?.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
        awaitClose { runCatching { nsd?.stopServiceDiscovery(listener) } }
    }

    private val prefs = app.getSharedPreferences("nearby", Context.MODE_PRIVATE)
    private val peers = ConcurrentHashMap<String, NearPeer>()
    /** Kept from one try to the next: they know which files came damaged. */
    private val near = ConcurrentHashMap<String, NearSource>()
    private val _from = MutableStateFlow(prefs.all.mapNotNull { (key, name) -> (name as? String)?.let { key to it } }.toMap())

    /** The downloads that come from another device, by their key, with its name. */
    val from: StateFlow<Map<String, String>> = _from.asStateFlow()

    private val _lost = MutableStateFlow(_from.value.keys)
    /** Those whose device has to be asked again: this app or that one was closed since. */
    val lost: StateFlow<Set<String>> = _lost.asStateFlow()

    init {
        scope.launch {
            app.gameDownloads.items.collect { items -> for (key in _from.value.keys) if (items[key]?.status == GameDownloads.Status.Done) forget(key) }
        }
    }

    sealed interface Result {
        data object Yes : Result
        data object No : Result
        data object Unreachable : Result
        data class OtherGame(val title: String) : Result
    }

    /** Asks the device at [host] for [game]; after its yes, the game's download takes its files from there. Blocks. */
    fun ask(game: PcGame, host: String, port: Int, show: (String, java.io.Closeable) -> Unit): Result = try {
        when (val answer = NearPeer.ask(host, port, ownName, game.key, show)) {
            is NearPeer.Answer.Yes -> {
                val key = app.windowsGames.jobKey(game)
                peers.put(key, answer.peer)?.close()
                near.remove(key)
                prefs.edit { putString(key, answer.peer.name) }
                _from.update { it + (key to answer.peer.name) }
                _lost.update { it - key }
                Result.Yes
            }
            is NearPeer.Answer.OtherGame -> Result.OtherGame(answer.title)
            NearPeer.Answer.No -> Result.No
        }
    } catch (_: IOException) {
        Result.Unreachable
    } catch (_: IllegalArgumentException) {
        // No address.
        Result.Unreachable
    }

    /** Asks the device at [host] for its saves of [game], and gets them into [into]. Blocks. */
    fun askSaves(game: PcGame, host: String, port: Int, into: File, show: (String, java.io.Closeable) -> Unit): Result = try {
        when (val answer = NearPeer.ask(host, port, ownName, SAVES + game.key, show)) {
            is NearPeer.Answer.Yes -> answer.peer.use { peer ->
                val coming = peer.open(SAVED) ?: throw IOException("no saves")
                into.parentFile?.mkdirs()
                coming.use { input -> into.outputStream().use { input.copyTo(it) } }
                Result.Yes
            }
            is NearPeer.Answer.OtherGame -> Result.OtherGame(answer.title)
            NearPeer.Answer.No -> Result.No
        }
    } catch (_: IOException) {
        Result.Unreachable
    } catch (_: IllegalArgumentException) {
        Result.Unreachable
    }

    /** What is left of a download comes from its store. */
    fun forget(key: String) {
        peers.remove(key)?.close()
        near.remove(key)
        prefs.edit { remove(key) }
        _from.update { it - key }
        _lost.update { it - key }
    }

    /** Where [plan]'s bytes come from: its [store], or the device the player picked. Never the store without a word. */
    fun source(plan: DownloadPlan, store: ByteSource): ByteSource {
        if (plan.key !in _from.value) return store
        val peer = peers[plan.key]
        if (peer == null) {
            _lost.update { it + plan.key }
            return ByteSource { _, _ -> throw SourceException(SourceException.Reason.UNREACHABLE) }
        }
        val near = near.getOrPut(plan.key) { NearSource(store, peer, if (plan.source == GogContent.SOURCE) app.gogDownloads.pieces else null) }
        return ByteSource { file, offset ->
            try {
                near.open(file, offset)
            } catch (e: SourceException) {
                if (e.reason == SourceException.Reason.UNREACHABLE) _lost.update { it + plan.key }
                throw e
            }.also { _lost.update { lost -> lost - plan.key } }
        }
    }

    companion object {
        /** In front of a game's key where its saves are meant and not its files. */
        const val SAVES = "saves:"
        private const val SAVED = "saves.zip"
        private const val TYPE = "_portkraken._tcp"
        private const val IDLE_S = 15 * 60
        private const val THINKING_MS = 150_000L
    }
}
