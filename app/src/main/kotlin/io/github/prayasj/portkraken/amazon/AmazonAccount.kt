package io.github.prayasj.portkraken.amazon

import android.content.Context
import androidx.core.content.edit
import io.github.prayasj.portkraken.core.amazon.AmazonAnswers
import io.github.prayasj.portkraken.core.amazon.AmazonBuild
import io.github.prayasj.portkraken.core.amazon.AmazonGame
import io.github.prayasj.portkraken.core.amazon.AmazonSignIn
import io.github.prayasj.portkraken.data.SecureStore
import io.github.prayasj.portkraken.data.downloadClient
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/** Why talking to Amazon failed, in the player's terms. */
class AmazonException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { UNREACHABLE, SIGNED_OUT, NOT_OWNED, FAILED }
}

data class AmazonLogin(val name: String, val expired: Boolean = false)

/**
 * The player's Amazon Games account in PortKraken: signed in on Amazon's own page, as a device of the account, the way
 * Amazon's launcher is. The refresh token is in [SecureStore] "amazon" with the device's number and the first name
 * (never the password), the games on the device. Nothing is logged or sent to PortKraken.
 */
class AmazonAccount(val context: Context) {
    private val store = SecureStore.file(context, SOURCE)
    private val prefs = context.getSharedPreferences("amazon_library", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private var access: String? = null
    private var accessUntil = 0L

    val client: OkHttpClient = downloadClient().newBuilder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    private val _login = MutableStateFlow(store.read()?.get("refresh")?.let { AmazonLogin(store.read()?.get("name").orEmpty().ifEmpty { "Amazon" }, prefs.getBoolean(EXPIRED, false)) })
    val login: StateFlow<AmazonLogin?> = _login.asStateFlow()
    private val _library = MutableStateFlow(readGames())
    val library: StateFlow<List<AmazonGame>> = _library.asStateFlow()

    /** Takes the code the sign-in page ended with, and looks up the games. */
    suspend fun finishLogin(signIn: AmazonSignIn, url: String) = withContext(Dispatchers.IO) {
        val code = AmazonAnswers.code(url) ?: throw AmazonException(AmazonException.Reason.FAILED)
        val tokens = read { AmazonAnswers.registered(post("$API/auth/register", signIn.register(code))) }
        store.write(mapOf("refresh" to tokens.refresh, "serial" to signIn.serial, "name" to tokens.name))
        access = tokens.access
        accessUntil = System.currentTimeMillis() + tokens.expiresIn * 1000 - 60_000
        prefs.edit { putBoolean(EXPIRED, false) }
        _login.value = AmazonLogin(tokens.name.ifEmpty { "Amazon" })
        refreshLibrary()
    }

    private suspend fun accessToken(): String = mutex.withLock {
        access?.takeIf { System.currentTimeMillis() < accessUntil }?.let { return it }
        val refresh = store.read()?.get("refresh") ?: throw AmazonException(AmazonException.Reason.SIGNED_OUT)
        val (token, seconds) = try {
            read { AmazonAnswers.refreshed(post("$API/auth/token", AmazonAnswers.refreshRequest(refresh))) }
        } catch (e: AmazonException) {
            if (e.reason == AmazonException.Reason.SIGNED_OUT) {
                prefs.edit { putBoolean(EXPIRED, true) }
                _login.value = _login.value?.copy(expired = true)
            }
            throw e
        }
        access = token
        accessUntil = System.currentTimeMillis() + seconds * 1000 - 60_000
        token
    }

    suspend fun refreshLibrary(): Int = withContext(Dispatchers.IO) {
        val serial = store.read()?.get("serial") ?: throw AmazonException(AmazonException.Reason.SIGNED_OUT)
        val games = LinkedHashMap<String, AmazonGame>()
        var next: String? = null
        var pages = 0
        do {
            val answer = ask("$DISTRIBUTION/entitlements", "$SERVICE.entitlement.AnimusEntitlementsService.GetEntitlements", AmazonAnswers.entitlementsRequest(serial, next))
            val (found, more) = read { AmazonAnswers.games(answer) }
            found.forEach { games.putIfAbsent(it.id, it) }
            next = more
        } while (next != null && ++pages < MOST_PAGES)
        val all = games.values.toList()
        prefs.edit { putString(GAMES, JSONArray(all.map { JSONObject().put("i", it.id).put("e", it.entitlement).put("t", it.title).put("c", it.cover) }).toString()) }
        _library.value = all
        all.size
    }

    /** Where the files of [game] are now. */
    suspend fun build(game: AmazonGame): AmazonBuild = withContext(Dispatchers.IO) {
        val answer = ask("$DISTRIBUTION/v2/public", "$SERVICE.external.AnimusDistributionService.GetGameDownload", AmazonAnswers.buildRequest(game.entitlement))
        read { AmazonAnswers.build(answer) }
    }

    /** What a build's address gives; it needs no account. */
    suspend fun bytes(url: String): ByteArray = withContext(Dispatchers.IO) { send(Request.Builder().url(url).build()) }

    private suspend fun ask(url: String, target: String, body: String): String = send(
        Request.Builder().url(url).header("X-Amz-Target", target).header("x-amzn-token", accessToken()).header("User-Agent", AGENT)
            .header("Content-Encoding", "amz-1.0").post(body.toRequestBody(JSON)).build(),
    ).decodeToString()

    private fun post(url: String, body: String): String = send(Request.Builder().url(url).header("User-Agent", AGENT).post(body.toRequestBody(JSON)).build()).decodeToString()

    private fun send(request: Request): ByteArray = try {
        client.newCall(request).execute().use { r ->
            when {
                r.isSuccessful -> r.body?.bytes() ?: ByteArray(0)
                r.code == 401 || r.code == 400 && request.url.encodedPath == "/auth/token" -> throw AmazonException(AmazonException.Reason.SIGNED_OUT)
                r.code == 403 || r.code == 404 -> throw AmazonException(AmazonException.Reason.NOT_OWNED)
                else -> throw AmazonException(AmazonException.Reason.FAILED)
            }
        }
    } catch (e: IOException) {
        throw AmazonException(AmazonException.Reason.UNREACHABLE)
    }

    /** An answer that isn't what was expected is a failure like any other. */
    private inline fun <T> read(block: () -> T): T = try {
        block()
    } catch (e: IllegalArgumentException) {
        throw AmazonException(AmazonException.Reason.FAILED)
    }

    private fun readGames(): List<AmazonGame> = try {
        val all = JSONArray(prefs.getString(GAMES, null) ?: "[]")
        (0 until all.length()).map { all.getJSONObject(it).run { AmazonGame(getString("i"), getString("e"), getString("t"), optString("c")) } }
    } catch (_: org.json.JSONException) {
        emptyList()
    }

    /** Takes this device off the account, as far as Amazon can be reached, and forgets it here. */
    suspend fun signOut() = withContext(Dispatchers.IO) {
        try {
            send(Request.Builder().url("$API/auth/deregister").header("Authorization", "bearer ${accessToken()}").header("User-Agent", AGENT)
                .post("""{"request_metadata":{"app_name":"${AmazonSignIn.APP_NAME}","app_version":"${AmazonSignIn.APP_VERSION}"}}""".toRequestBody(JSON)).build())
        } catch (_: AmazonException) {
            // Still forgotten here; the account's page on Amazon lists its devices.
        }
        SecureStore.forget(context, SOURCE)
        prefs.edit { clear() }
        access = null
        _login.value = null
        _library.value = emptyList()
    }

    private companion object {
        const val SOURCE = "amazon"
        const val GAMES = "games"
        const val EXPIRED = "expired"
        const val API = "https://api.amazon.com"
        const val DISTRIBUTION = "https://gaming.amazon.com/api/distribution"
        const val SERVICE = "com.amazon.animusdistributionservice"
        const val AGENT = "com.amazon.agslauncher.win/3.0.9202.1"
        const val MOST_PAGES = 200
        val JSON = "application/json".toMediaType()
    }
}
