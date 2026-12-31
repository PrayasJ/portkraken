package io.github.prayasj.portkraken.core.wand

import io.github.prayasj.portkraken.core.wand.WandWire.Table
import io.github.prayasj.portkraken.core.wand.WandWire.longAt
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.Headers.Companion.headersOf
import okhttp3.internal.concurrent.TaskRunner
import okhttp3.internal.connection.asBufferedSocket
import okhttp3.internal.http2.ErrorCode
import okhttp3.internal.http2.Header
import okhttp3.internal.http2.Http2Connection
import okhttp3.internal.http2.Http2Stream
import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.buffer
import java.io.Closeable
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * PortKraken's end of a running trainer. Wand's service, loaded in the game, connects to [port] on this device and names
 * itself with [client]; it is then told to load the trainer, and what to switch on. Everything is told to [listener],
 * from other threads. One link is for one start of a game.
 */
class WandLink(private val listener: Listener) : Closeable {
    enum class State { WAITING, LOADING, READY, FAILED, CLOSED }
    enum class Outcome { SET, CHANGED, REFUSED }

    /** What the trainer is started with: the paths are Windows', [process] the game's number there. */
    data class Run(val plugin: String, val trainer: String, val process: Int, val build: Long, val variables: List<String>)

    interface Listener {
        /** The service is there. Null when the trainer can't be started. */
        fun run(): Run?
        fun state(state: State, why: String = "") {}
        /** The game's own report of a cheat. */
        fun value(name: String, value: Double) {}
    }

    /** An address no other app can guess its way to: only who knows it is listened to. */
    val client: String = UUID.randomUUID().toString()
    private val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
    val port: Int = server.localPort

    private val lock = Any()
    private var state = State.WAITING
    private var sink: BufferedSink? = null
    private var taken = false
    private var sequence = 0L
    private var requests = 0L
    private var beats = 0
    private var beatSent = 0L
    private var beatWaits = 0L
    private var deadline = 0L
    private var plugin = 0L
    private var stopping = false
    private val replies = HashMap<Long, (Table?) -> Unit>()
    private val verdicts = HashMap<Long, Verdict>()
    private val connections = ArrayList<Http2Connection>()
    private val clock: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { Thread(it, "wand-clock").apply { isDaemon = true } }

    private class Verdict(val name: String, val until: Long, val done: (Outcome) -> Unit)

    init {
        Thread({ accept() }, "wand-link").apply { isDaemon = true }.start()
        clock.scheduleWithFixedDelay({ runCatching { tick() } }, BEAT, BEAT, TimeUnit.MILLISECONDS)
    }

    /** What the service has to be started with; [dumps] is a Windows folder for its reports. */
    fun greeting(dumps: String): String = JsonObject(
        mapOf("wandPort" to JsonPrimitive(port), "clientId" to JsonPrimitive(client), "trainerSessionId" to JsonPrimitive(UUID.randomUUID().toString()), "dumpBaseDir" to JsonPrimitive(dumps)),
    ).toString()

    /** Sets a cheat. [done] is told what became of it. */
    fun set(name: String, value: Double, done: (Outcome) -> Unit = {}) {
        val id = synchronized(lock) {
            if (state != State.READY || stopping) null else (++requests).also { verdicts[it] = Verdict(name, now() + VERDICT, done) }
        } ?: return done(Outcome.REFUSED)
        command("trainer_push_client_req_from_json", JsonObject(mapOf("requestId" to JsonPrimitive(id), "name" to JsonPrimitive(name), "value" to JsonPrimitive(value))), 5_000) { reply ->
            if (reply == null || !reply.yes(0)) decide(id, Outcome.REFUSED)
        }
    }

    /** Has the trainer let go of the game, then closes. */
    fun stop() {
        synchronized(lock) {
            if (stopping) return
            if (state != State.READY && state != State.LOADING) return close()
            stopping = true
            deadline = now() + STOP
        }
        command("trainer_stop_mod", null, STOP.toInt()) {
            request("UnloadPlugin", WandWire.table(0 to plugin)) { request("Disconnect", WandWire.table()) { close() } }
        }
    }

    override fun close() = end(State.CLOSED, "")

    private fun end(how: State, why: String) {
        val (waiting, open) = synchronized(lock) {
            if (state == State.CLOSED || state == State.FAILED) return
            state = how
            sink = null
            replies.clear()
            val left = verdicts.values.toList()
            verdicts.clear()
            left to connections.toList()
        }
        clock.shutdown()
        runCatching { server.close() }
        waiting.forEach { it.done(Outcome.REFUSED) }
        listener.state(how, why)
        // Closing waits for the other side's socket: not on a thread that reads from it.
        Thread({ open.forEach { runCatching { it.close() } } }, "wand-close").apply { isDaemon = true }.start()
    }

    private fun accept() {
        while (!server.isClosed) {
            val socket = try { server.accept() } catch (_: IOException) { return }
            try {
                connect(socket)
            } catch (_: IOException) {
                runCatching { socket.close() }
            }
        }
    }

    private fun connect(socket: Socket) {
        socket.tcpNoDelay = true
        val connection = Http2Connection.Builder(false, TaskRunner.INSTANCE).socket(socket.asBufferedSocket(), "wand").listener(object : Http2Connection.Listener() {
            override fun onStream(stream: Http2Stream) = answer(stream)
        }).build()
        val full = synchronized(lock) {
            connections.removeAll { !it.isHealthy(System.nanoTime()) }
            (connections.size >= CONNECTIONS || state == State.CLOSED || state == State.FAILED).also { if (!it) connections += connection }
        }
        if (full) return socket.close()
        // Reads the greeting of HTTP/2, which someone else may never send.
        socket.soTimeout = GREET
        Thread({
            try {
                connection.start()
                socket.soTimeout = 0
            } catch (_: IOException) {
                synchronized(lock) { connections -= connection }
                runCatching { socket.close() }
            }
        }, "wand-greet").apply { isDaemon = true }.start()
    }

    private fun answer(stream: Http2Stream) {
        when (stream.takeHeaders()[":path"]) {
            SESSION -> session(stream)
            // What else the service tells isn't needed: it is let to, and not listened to.
            in ASIDE -> {
                stream.writeHeaders(HEAD, outFinished = false, flushHeaders = true)
                val source = stream.source
                val nowhere = Buffer()
                try {
                    while (source.read(nowhere, 8192) >= 0) nowhere.clear()
                    finish(stream, 0)
                } catch (_: IOException) {
                    stream.closeLater(ErrorCode.CANCEL)
                }
            }
            else -> refuse(stream, 12)
        }
    }

    private fun session(stream: Http2Stream) {
        val source = stream.source.buffer()
        stream.readTimeout().timeout(GREET.toLong(), TimeUnit.MILLISECONDS)
        stream.writeTimeout().timeout(STALL, TimeUnit.MILLISECONDS)
        val first = try { message(source, HELLO)?.let(Table::of) } catch (_: IOException) { null }
        if (first == null || first.text(0) != "register") return refuse(stream, 3)
        if (first.text(4) != client || synchronized(lock) { taken.also { if (first.text(4) == client) taken = true } }) return refuse(stream, 7)
        stream.readTimeout().clearTimeout()
        try {
            stream.writeHeaders(HEAD, outFinished = false, flushHeaders = true)
            synchronized(lock) {
                if (state != State.WAITING) return stream.closeLater(ErrorCode.CANCEL)
                state = State.LOADING
                deadline = now() + LOAD
                sink = stream.sink.buffer()
            }
            listener.state(State.LOADING)
            begin()
            while (true) take(message(source, BIG) ?: break)
            end(if (stopping) State.CLOSED else State.FAILED, "the trainer left")
        } catch (e: IOException) {
            end(if (stopping) State.CLOSED else State.FAILED, "the trainer left")
        }
        stream.closeLater(ErrorCode.NO_ERROR)
    }

    private fun begin() {
        val run = listener.run() ?: return end(State.FAILED, "nothing to run")
        request("LoadPlugin", WandWire.table(0 to "trainerlib", 1 to run.plugin)) { loaded ->
            if (loaded == null || !loaded.yes(0)) return@request end(State.FAILED, "plugin: ${loaded?.text(1).orEmpty()}")
            plugin = loaded.long(2)
            synchronized(lock) { deadline = now() + READY }
            val told = JsonObject(
                mapOf(
                    "processId" to JsonPrimitive(run.process), "gameVersion" to JsonPrimitive(run.build), "trainerDllPath" to JsonPrimitive(run.trainer),
                    "initialVars" to JsonArray(run.variables.map(::JsonPrimitive)),
                ),
            )
            command("trainer_run_mod_json", told, 5_000) { ran -> if (ran == null || !ran.yes(0)) end(State.FAILED, "trainer: ${ran?.text(1).orEmpty()}") }
        }
    }

    private fun take(raw: ByteArray) {
        val message = Table.of(raw) ?: return
        val body = message.bytes(1)
        val at = ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN)
        when (message.text(0)) {
            "command_response" -> {
                val number = message.long(2)
                val waits = synchronized(lock) {
                    if (number == beatWaits) beatWaits = 0
                    replies.remove(number)
                }
                waits?.invoke(Table.of(body))
            }
            "trainer_ready" -> {
                val now = synchronized(lock) { (state == State.LOADING && !stopping).also { if (it) { state = State.READY; deadline = 0 } } }
                if (now) listener.state(State.READY)
            }
            "trainer_value_response" -> {
                val id = at.longAt(8) ?: return
                decide(id, when (at.longAt(16)) { 0L -> Outcome.SET; 1L -> Outcome.CHANGED; else -> Outcome.REFUSED })
            }
            "trainer_value_request" -> {
                val value = at.longAt(48)?.let(Double::fromBits) ?: return
                val name = String(body, 16, 32, Charsets.ISO_8859_1).substringBefore('\u0000')
                if (value.isFinite() && !name.startsWith("wm_")) listener.value(name, value)
            }
        }
    }

    private fun decide(id: Long, outcome: Outcome) {
        synchronized(lock) { verdicts.remove(id) }?.done?.invoke(outcome)
    }

    private fun tick() {
        val now = now()
        val late = synchronized(lock) {
            if (state != State.LOADING && state != State.READY) return
            val old = verdicts.filterValues { it.until < now }
            old.keys.forEach(verdicts::remove)
            old.values.toList()
        }
        late.forEach { it.done(Outcome.REFUSED) }
        if (deadline in 1 until now) return end(if (stopping) State.CLOSED else State.FAILED, if (plugin == 0L) "no answer to loading the plugin" else "no answer from the trainer")
        if (beatWaits != 0L) {
            // The first one waits for the game to have loaded.
            if (now - beatSent > if (beats == 1) FIRST_BEAT else LATER_BEAT) end(State.FAILED, "no heartbeat")
            return
        }
        beats++
        beatSent = now
        request("Heartbeat", WandWire.table(0 to System.currentTimeMillis(), 1 to beats), beat = true) {}
    }

    /** [params] go as JSON with a zero at the end. */
    private fun command(name: String, params: JsonObject?, within: Int, done: (Table?) -> Unit) {
        val fields = arrayListOf<Pair<Int, Any>>(0 to name, 2 to 3.toByte(), 3 to within, 4 to client, 5 to UUID.randomUUID().toString())
        params?.let { fields += 1 to it.toString().toByteArray() + 0 }
        request("ExecuteCommand", WandWire.table(*fields.toTypedArray()), done = done)
    }

    // The socket write blocks, so it never runs on the caller's thread: the menu's own button calls this.
    private fun request(kind: String, body: ByteArray, beat: Boolean = false, done: (Table?) -> Unit) {
        try {
            clock.execute {
                val sent = synchronized(lock) {
                    val to = sink ?: return@synchronized false
                    val number = ++sequence
                    replies[number] = done
                    if (beat) beatWaits = number
                    val message = WandWire.table(0 to kind, 1 to body, 2 to number, 3 to System.currentTimeMillis(), 4 to "server", 5 to true)
                    try {
                        to.writeByte(0).writeInt(message.size).write(message).flush()
                        true
                    } catch (_: IOException) {
                        replies -= number
                        false
                    }
                }
                if (!sent) done(null)
            }
        } catch (_: RejectedExecutionException) {
            done(null)
        }
    }

    private fun refuse(stream: Http2Stream, code: Int) = try {
        stream.writeHeaders(HEAD + Header("grpc-status", "$code"), outFinished = true, flushHeaders = true)
    } catch (_: IOException) {
        stream.closeLater(ErrorCode.CANCEL)
    }

    private fun finish(stream: Http2Stream, code: Int) {
        stream.enqueueTrailers(headersOf("grpc-status", "$code"))
        stream.sink.close()
    }

    /** The next whole message, or null at the end. */
    private fun message(source: BufferedSource, most: Int): ByteArray? {
        if (source.exhausted()) return null
        if (source.readByte() != 0.toByte()) throw IOException("compressed")
        val size = source.readInt()
        if (size !in 0..most) throw IOException("too big")
        return source.readByteArray(size.toLong())
    }

    private fun now() = System.nanoTime() / 1_000_000

    private companion object {
        const val SESSION = "/tophat.TophatService/Session"
        val ASIDE = setOf("/tophat.TophatService/TelemetrySession", "/tophat.TophatService/EventsSession")
        val HEAD = listOf(Header(":status", "200"), Header("content-type", "application/grpc"))
        const val CONNECTIONS = 4
        const val HELLO = 4 shl 10
        const val BIG = 16 shl 20
        const val GREET = 30_000
        const val STALL = 30_000L
        const val BEAT = 5_000L
        const val FIRST_BEAT = 120_000L
        const val LATER_BEAT = 60_000L
        const val LOAD = 30_000L
        const val READY = 90_000L
        const val STOP = 30_000L
        const val VERDICT = 15_000L
    }
}
