package io.github.prayasj.portkraken.core.stats

import java.io.IOException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** That the app is on a device, sent once a version by players who agreed. [install] is a random number, made for this alone. */
@Serializable
data class StatsPing(val install: String, val app: String, val device: String, val chip: String, val android: Int)

/** How a game ran, sent when the player asks to. It carries nothing that says who they are. */
@Serializable
data class StatsReport(
    val app: String, val device: String, val chip: String, val android: Int, val memory: Int, val gpu: Int,
    val id: String, val title: String, val height: Int, val limit: Int, val details: Int, val sharp: Boolean, val generate: Boolean,
    val fps: Int, val slowFps: Int, val heat: Float, val seconds: Long,
)

/** The server in `stats/`, at [url]; empty for a build that has none, which sends nothing. */
class Stats(private val url: String, private val client: OkHttpClient) {
    val there: Boolean get() = url.startsWith("https://")

    fun ping(ping: StatsPing): Boolean = send("ping", json.encodeToString(StatsPing.serializer(), ping))

    fun report(report: StatsReport): Boolean = send("report", json.encodeToString(StatsReport.serializer(), report))

    private fun send(path: String, body: String): Boolean = there && try {
        val request = Request.Builder().url("${url.trimEnd('/')}/$path").post(body.toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { it.isSuccessful }
    } catch (_: IOException) {
        false
    }

    private companion object {
        val json = Json { encodeDefaults = true }
    }
}
