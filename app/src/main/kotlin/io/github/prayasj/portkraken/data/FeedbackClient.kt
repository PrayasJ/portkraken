package io.github.prayasj.portkraken.data

import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.core.net.Servers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

/** What happened to a report or suggestion sent without a GitHub account. */
sealed interface FeedbackResult {
    data object Sent : FeedbackResult
    data object TooMany : FeedbackResult
    data object RepoNotFound : FeedbackResult

    /** A 4xx the endpoint explained with `{"error": code}`: bad description, unknown port... */
    data class Rejected(val code: String) : FeedbackResult
    data object Failed : FeedbackResult
}

/** Where feedback goes; empty for a build without a server, which then offers GitHub instead. */
fun feedbackBases(server: String = BuildConfig.STATS_URL): List<String> =
    if (server.startsWith("https://")) listOf(Servers.url(server, "ports")) else emptyList()

/** The problem the player picked when reporting a bug (`POST /bug`), as the Worker names it. */
enum class BugCategory(val key: String) {
    CRASH_START("crash_start"),
    CRASH_PLAY("crash_play"),
    GRAPHICS("graphics"),
    AUDIO("audio"),
    CONTROLS("controls"),
    PERFORMANCE("performance"),
    SECOND_SCREEN("second_screen"),
    FILES("files"),
    INSTALL("install"),
    LISTING("listing"),
    LANGUAGE("language"),
    SCREEN("screen"),
    APP("recompa"),
    SAVES("saves"),
    OTHER("other"),
}

/** A private bug report; the optional device data is left null when the player opts out. */
data class BugReport(
    val port: String,
    val fork: String,
    val version: String? = null,
    val category: BugCategory,
    val description: String,
    val device: String? = null,
    val android: Int? = null,
    val abi: String? = null,
    val soc: String? = null,
    val ramGb: Int? = null,
)

/**
 * Sends compatibility reports, ratings, bug reports and port suggestions to PortKraken's own
 * server (`stats/`). The addresses a catalog lists are not used: they belong to the catalog's
 * maintainer. [baseUrls] comes from [feedbackBases].
 */
class FeedbackClient(
    private val baseUrls: List<String>,
    private val client: OkHttpClient = Http.client,
) {
    /**
     * [result] is `great`, `playable` or `broken`; [fork] is the repository of the version played;
     * [game], for a collection, the game the report is about (null: the app in general).
     */
    suspend fun sendReport(
        port: String,
        fork: String,
        device: String,
        version: String?,
        result: String,
        notes: String,
        game: String? = null,
    ) = post(
        "report",
        JSONObject()
            .put("port", port)
            .put("fork", fork)
            .put("device", device.take(80))
            .put("version", (version ?: "").take(60))
            .put("result", result)
            .put("notes", notes.take(500))
            .also { body -> game?.let { body.put("game", it) } },
    )

    suspend fun sendSuggestion(repo: String, game: String, notes: String) =
        post("suggestion", JSONObject().put("repo", repo).put("game", game.take(120)).put("notes", notes.take(500)))

    /** Votes [stars] (0 removes the vote) on a version; [token] is this phone's for that fork. */
    suspend fun sendRating(port: String, fork: String, token: String, stars: Int) =
        post(
            "rating",
            JSONObject()
                .put("port", port)
                .put("fork", fork)
                .put("token", token)
                .put("stars", stars.coerceIn(0, 5)),
        )

    suspend fun sendBug(report: BugReport): FeedbackResult {
        val body = JSONObject()
            .put("port", report.port)
            .put("fork", report.fork)
            .put("category", report.category.key)
            .put("description", report.description.take(1000))
        report.version?.let { body.put("version", it.take(60)) }
        report.device?.let { body.put("device", it.take(80)) }
        report.android?.let { body.put("android", it) }
        report.abi?.let { body.put("abi", it) }
        report.soc?.let { body.put("soc", it.take(60)) }
        report.ramGb?.let { body.put("ram_gb", it) }
        return post("bug", body)
    }

    private suspend fun post(path: String, body: JSONObject): FeedbackResult = withContext(Dispatchers.IO) {
        body.put("app", BuildConfig.VERSION_NAME)
        for (base in baseUrls) {
            val request = Request.Builder()
                .url(Servers.url(base, path))
                .post(body.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            val result = try {
                client.newCall(request).execute().use { response ->
                    when {
                        response.isSuccessful -> FeedbackResult.Sent
                        response.code == 429 -> FeedbackResult.TooMany
                        else -> {
                            val text = response.body?.string().orEmpty()
                            when {
                                response.code == 422 && "repo_not_found" in text -> FeedbackResult.RepoNotFound
                                response.code >= 500 -> null // this server's problem: try the next one
                                response.code in 400..499 -> errorCode(text)
                                    ?.let { FeedbackResult.Rejected(it) } ?: FeedbackResult.Failed
                                else -> FeedbackResult.Failed
                            }
                        }
                    }
                }
            } catch (e: IOException) {
                null // no answer: try the next server
            }
            if (result != null) {
                return@withContext result
            }
        }
        FeedbackResult.Failed
    }

    /** The `"error"` string of a failed answer, when it has one. */
    private fun errorCode(text: String): String? = try {
        JSONObject(text).optString("error").takeIf { it.isNotEmpty() }
    } catch (e: Exception) {
        null
    }
}
