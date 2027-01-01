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
    /** False when the player says the game didn't work; there is no speed to tell then. */
    val worked: Boolean = true,
)

/** How one game went for others with the same chip. */
@Serializable
data class ChipGame(val reports: Int = 0, val failed: Int = 0, val fps: Int = 0)

@Serializable
private data class ChipGames(val games: Map<String, ChipGame> = emptyMap())

/** What a player says is wrong, with the end of a game's log if they added it. */
@Serializable
data class BugSent(val app: String, val device: String, val chip: String, val android: Int, val game: String, val text: String, val log: String)

/** The server in `stats/`, at [url]; empty for a build that has none, which sends nothing. */
class Stats(private val url: String, private val client: OkHttpClient) {
    val there: Boolean get() = url.startsWith("https://")

    fun ping(ping: StatsPing): Boolean = send("ping", json.encodeToString(StatsPing.serializer(), ping))

    fun report(report: StatsReport): Boolean = send("report", json.encodeToString(StatsReport.serializer(), report))

    fun bug(bug: BugSent): Boolean = send("bug", json.encodeToString(BugSent.serializer(), bug))

    /** A copy of what went to a port's catalog; [body] is the JSON that was sent there. */
    fun port(kind: String, body: String): Boolean = send("ports/$kind", body)

    /** What the server says at [path], or null when it can't be asked or says too much. */
    fun read(path: String): String? = if (!there) null else try {
        client.newCall(Request.Builder().url("${url.trimEnd('/')}/$path").build()).execute().use { r ->
            if (!r.isSuccessful) null else r.body?.source()?.run { if (request(MOST + 1)) null else readUtf8() }
        }
    } catch (_: IOException) {
        null
    }

    private fun send(path: String, body: String): Boolean = there && try {
        val request = Request.Builder().url("${url.trimEnd('/')}/$path").post(body.toRequestBody("application/json".toMediaType())).build()
        client.newCall(request).execute().use { it.isSuccessful }
    } catch (_: IOException) {
        false
    }

    companion object {
        private const val MOST = 2L shl 20

        fun chipGames(text: String): Map<String, ChipGame>? = try {
            json.decodeFromString(ChipGames.serializer(), text).games
        } catch (_: IllegalArgumentException) {
            null
        }

        private val json = Json { encodeDefaults = true; ignoreUnknownKeys = true }
    }
}
