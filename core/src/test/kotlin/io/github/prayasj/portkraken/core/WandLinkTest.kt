package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.wand.WandLink
import io.github.prayasj.portkraken.core.wand.WandLink.Outcome
import io.github.prayasj.portkraken.core.wand.WandLink.State
import io.github.prayasj.portkraken.core.wand.WandWire
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody
import okio.BufferedSink
import okio.BufferedSource
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CompletableFuture
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WandLinkTest {
    private val run = WandLink.Run("Z:\\w\\plugin.dll", "Z:\\w\\t.dll", 42, 4_000_000_000, listOf("hp", "wm_event_x"))

    /** Wand's service, as far as the link sees it. */
    private class Service(port: Int, client: String, path: String = "Session") : Closeable {
        private val http = OkHttpClient.Builder().protocols(listOf(Protocol.H2_PRIOR_KNOWLEDGE)).readTimeout(10, TimeUnit.SECONDS).build()
        private val to = CompletableFuture<BufferedSink>()
        private val body = object : RequestBody() {
            override fun contentType() = "application/grpc".toMediaType()
            override fun isDuplex() = true
            override fun writeTo(sink: BufferedSink) { to.complete(sink) }
        }
        private val call = http.newCall(Request.Builder().url("http://127.0.0.1:$port/tophat.TophatService/$path").post(body).build())
        private val answer = CompletableFuture.supplyAsync { call.execute() }
        init { send(WandWire.table(0 to "register", 4 to client)) }
        val response get() = answer.get(10, TimeUnit.SECONDS)!!
        private val from: BufferedSource get() = response.body.source()

        fun send(message: ByteArray) { to.get(10, TimeUnit.SECONDS).writeByte(0).writeInt(message.size).write(message).flush() }
        fun next(): WandWire.Table { from.readByte(); return WandWire.Table.of(from.readByteArray(from.readInt().toLong()))!! }
        fun reply(to: WandWire.Table, vararg fields: Pair<Int, Any>) = send(WandWire.table(0 to "command_response", 1 to WandWire.table(*fields), 2 to to.long(2)))
        fun tell(kind: String, body: ByteArray = ByteArray(0)) = send(WandWire.table(0 to kind, 1 to body))
        override fun close() { call.cancel(); http.dispatcher.executorService.shutdown(); http.connectionPool.evictAll() }
    }

    private class Told(private val run: WandLink.Run?) : WandLink.Listener {
        val states = LinkedBlockingQueue<State>()
        val values = LinkedBlockingQueue<Pair<String, Double>>()
        override fun run() = run
        override fun state(state: State, why: String) { states += state }
        override fun value(name: String, value: Double) { values += name to value }
        fun state(): State? = states.poll(10, TimeUnit.SECONDS)
    }

    private fun bytes(size: Int, fill: ByteBuffer.() -> Unit): ByteArray = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()

    @Test fun `a table is written as the service's own language has it`() {
        val table = WandWire.table(0 to "ExecuteCommand", 1 to byteArrayOf(1, 2, 3), 2 to 7L, 3 to 5000, 4 to "", 5 to true, 7 to 3.toByte())
        assertEquals("180000001400220004000800100018001c002000000021001400000020000000300000000000000007000000000000008813000024000000010300000e00000045786563757465436f6d6d616e64000003000000010203000000000000", table.joinToString("") { "%02x".format(it) })
        assertEquals("080000000400040004000000", WandWire.table().joinToString("") { "%02x".format(it) })
        val back = WandWire.Table.of(table)!!
        assertEquals("ExecuteCommand", back.text(0))
        assertContentEquals(byteArrayOf(1, 2, 3), back.bytes(1))
        assertEquals(7L to true, back.long(2) to back.yes(5))
        assertEquals("" to 0L, back.text(6) to back.long(9))
    }

    @Test fun `a damaged table reads as nothing`() {
        val table = WandWire.table(0 to "text", 1 to byteArrayOf(1, 2, 3), 2 to 7L)
        for (cut in table.indices) WandWire.Table.of(table.copyOf(cut))?.run { text(0); bytes(1); long(2) }
        for (at in table.indices) for (to in listOf(0x7F, 0x80, 0xFF)) WandWire.Table.of(table.copyOf().also { it[at] = to.toByte() })?.run { text(0); bytes(1); long(2); yes(3) }
        assertNull(WandWire.Table.of(ByteArray(3)))
    }

    @Test fun `a trainer is loaded, told what to do and let go`() {
        val told = Told(run)
        val link = WandLink(told)
        Service(link.port, link.client).use { service ->
            val load = service.next()
            assertEquals("LoadPlugin" to run.plugin, load.text(0) to WandWire.Table.of(load.bytes(1))!!.text(1))
            service.reply(load, 0 to true, 2 to 9L)
            val start = service.next()
            val order = WandWire.Table.of(start.bytes(1))!!
            assertEquals("trainer_run_mod_json" to link.client, order.text(0) to order.text(4))
            assertEquals("""{"processId":42,"gameVersion":4000000000,"trainerDllPath":"Z:\\w\\t.dll","initialVars":["hp","wm_event_x"]}""" + "\u0000", order.text(1))
            service.reply(start, 0 to true)
            var early: Outcome? = null
            link.set("hp", 1.0) { early = it }
            assertEquals(Outcome.REFUSED, early)
            service.tell("trainer_ready")
            assertEquals(listOf(State.LOADING, State.READY), listOf(told.state(), told.state()))

            val done = CompletableFuture<Outcome>()
            link.set("hp", 1.0) { done.complete(it) }
            val push = service.next()
            assertEquals("""{"requestId":1,"name":"hp","value":1.0}""" + "\u0000", WandWire.Table.of(push.bytes(1))!!.text(1))
            service.reply(push, 0 to true)
            service.tell("trainer_value_request", bytes(56) { position(16); put("hp".toByteArray()); putDouble(48, 1.0) })
            service.tell("trainer_value_response", bytes(24) { putLong(8, 1) })
            assertEquals(Outcome.SET, done.get(10, TimeUnit.SECONDS))
            assertEquals("hp" to 1.0, told.values.poll(10, TimeUnit.SECONDS))

            val refused = CompletableFuture<Outcome>()
            link.set("no", 1.0) { refused.complete(it) }
            service.reply(service.next(), 0 to false, 1 to "unknown")
            assertEquals(Outcome.REFUSED, refused.get(10, TimeUnit.SECONDS))

            link.stop()
            val stop = service.next()
            assertEquals("trainer_stop_mod", WandWire.Table.of(stop.bytes(1))!!.text(0))
            service.reply(stop, 0 to true)
            val unload = service.next()
            assertEquals("UnloadPlugin" to 9L, unload.text(0) to WandWire.Table.of(unload.bytes(1))!!.long(0))
            service.reply(unload, 0 to true)
            service.reply(service.next().also { assertEquals("Disconnect", it.text(0)) }, 0 to true)
            assertEquals(State.CLOSED, told.state())
        }
    }

    @Test fun `a stranger is turned away and the service still gets in`() {
        val told = Told(run)
        WandLink(told).use { link ->
            Service(link.port, "someone").use { assertEquals("7", it.response.header("grpc-status")) }
            Service(link.port, link.client, "Other").use { assertEquals("12", it.response.header("grpc-status")) }
            assertNull(told.states.poll())
            Service(link.port, link.client).use { service ->
                assertEquals("LoadPlugin", service.next().text(0))
                Service(link.port, link.client).use { assertEquals("7", it.response.header("grpc-status")) }
            }
            assertEquals(listOf(State.LOADING, State.FAILED), listOf(told.state(), told.state()))
        }
    }

    @Test fun `a trainer that can't be loaded is a failure`() {
        val told = Told(run)
        val link = WandLink(told)
        assertTrue(link.client in link.greeting("Z:\\d") && "\"wandPort\":${link.port}" in link.greeting("Z:\\d"))
        Service(link.port, link.client).use { service ->
            service.reply(service.next(), 0 to false, 1 to "bad file")
            assertEquals(listOf(State.LOADING, State.FAILED), listOf(told.state(), told.state()))
        }
    }
}
