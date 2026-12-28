package io.github.prayasj.portkraken.gog

import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.HttpUrl.Companion.toHttpUrl
import io.github.prayasj.portkraken.core.gog.GogSaves
import io.github.prayasj.portkraken.core.gog.GogFolder
import io.github.prayasj.portkraken.core.gog.GogClient
import io.github.prayasj.portkraken.data.downloadClient
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.prayasj.portkraken.core.gog.GogContent
import io.github.prayasj.portkraken.data.Http
import io.github.prayasj.portkraken.data.SecureStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Why talking to GOG failed, in the player's terms. */
class GogException(val reason: Reason) : Exception(reason.name) {
    enum class Reason { UNREACHABLE, SIGNED_OUT, NOT_OWNED, OLD_BUILD, NO_BUILD, FAILED }
}

data class GogLogin(val name: String, val expired: Boolean = false)

/**
 * The player's GOG account in PortKraken: signed in with GOG Galaxy's own web login (OAuth), its
 * refresh token in [SecureStore] "gog" with the user id and name (never the password), the games
 * it owns kept on the device. Access tokens live in memory. Nothing is logged or sent to PortKraken.
 */
class GogAccount(val context: Context) {
    private val store = SecureStore.file(context, SOURCE)
    private val prefs = context.getSharedPreferences("gog_library", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private var access: String? = null
    private var accessUntil = 0L

    val client: OkHttpClient = downloadClient().newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", Http.userAgent).build()) }
        .build()

    private val _login = MutableStateFlow(store.read()?.get("name")?.let { GogLogin(it, prefs.getBoolean(EXPIRED, false)) })
    val login: StateFlow<GogLogin?> = _login.asStateFlow()
    private val _library = MutableStateFlow(prefs.getString(GAMES, null).orEmpty().split(',').filter { it.isNotEmpty() }.toSet())
    val library: StateFlow<Set<String>> = _library.asStateFlow()

    /** Whether a page the login is going to is GOG's "logged in" page, with the code. */
    fun isLoginRedirect(url: String) = url.startsWith(REDIRECT_PREFIX)

    /** Turns the login page's code into tokens, and looks up the account. */
    suspend fun finishLogin(redirectUrl: String) = withContext(Dispatchers.IO) {
        val code = redirectUrl.toUri().getQueryParameter("code") ?: throw GogException(GogException.Reason.FAILED)
        val tokens = token("grant_type=authorization_code&code=${Uri.encode(code)}&redirect_uri=${Uri.encode(REDIRECT)}")
        val name = runCatching { JSONObject(get("https://embed.gog.com/userData.json")).optString("username") }.getOrNull()
        store.write(mapOf("refresh" to tokens.getString("refresh_token"), "user" to tokens.optString("user_id"),
            "name" to (name?.takeIf { it.isNotEmpty() } ?: "GOG")))
        prefs.edit { putBoolean(EXPIRED, false) }
        _login.value = GogLogin(name ?: "GOG")
        refreshLibrary()
    }

    private fun token(grant: String): JSONObject {
        val url = "$AUTH/token?client_id=$CLIENT_ID&client_secret=$CLIENT_SECRET&$grant"
        val body = try {
            client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (r.code == 400 || r.code == 401) throw GogException(GogException.Reason.SIGNED_OUT)
                if (!r.isSuccessful) throw GogException(GogException.Reason.FAILED)
                r.body?.string().orEmpty()
            }
        } catch (e: IOException) {
            throw GogException(GogException.Reason.UNREACHABLE)
        }
        val o = JSONObject(body)
        access = o.getString("access_token")
        accessUntil = System.currentTimeMillis() + o.optLong("expires_in", 3600) * 1000 - 60_000
        return o
    }

    private suspend fun accessToken(): String = mutex.withLock {
        access?.takeIf { System.currentTimeMillis() < accessUntil }?.let { return it }
        val refresh = store.read()?.get("refresh") ?: throw GogException(GogException.Reason.SIGNED_OUT)
        try {
            val o = token("grant_type=refresh_token&refresh_token=${Uri.encode(refresh)}")
            o.optString("refresh_token").takeIf { it.isNotEmpty() && it != refresh }?.let { newRefresh ->
                store.write((store.read() ?: emptyMap()) + ("refresh" to newRefresh))
            }
        } catch (e: GogException) {
            if (e.reason == GogException.Reason.SIGNED_OUT) {
                prefs.edit { putBoolean(EXPIRED, true) }
                _login.value = _login.value?.copy(expired = true)
            }
            throw e
        }
        access!!
    }

    /** GETs [url] with the account's access token (or none when [auth] is false). */
    suspend fun get(url: String, auth: Boolean = true): String = String(getBytes(url, auth))

    suspend fun getBytes(url: String, auth: Boolean = true): ByteArray = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).apply { if (auth) header("Authorization", "Bearer ${accessToken()}") }.build()
        try {
            client.newCall(request).execute().use { r ->
                when {
                    r.code == 401 -> throw GogException(GogException.Reason.SIGNED_OUT)
                    r.code == 403 || r.code == 404 -> throw GogException(GogException.Reason.NOT_OWNED)
                    !r.isSuccessful -> throw GogException(GogException.Reason.FAILED)
                    else -> r.body?.bytes() ?: ByteArray(0)
                }
            }
        } catch (e: IOException) {
            throw GogException(GogException.Reason.UNREACHABLE)
        }
    }

    /** The account's own number with GOG. */
    fun userId(): String = store.read()?.get("user")?.takeIf(PLAIN::matches) ?: throw GogException(GogException.Reason.SIGNED_OUT)

    /** How the game of a build is known to GOG, and where it keeps its saves; without folders it has none in the cloud. */
    suspend fun saveFolders(manifestLink: String): Pair<GogClient, List<GogFolder>>? {
        val client = GogClient.of(GogContent.manifestText(getBytes(manifestLink, auth = false))) ?: return null
        return client to GogSaves.folders(get("$SETTINGS/${client.id}?component_version=2.0.45", auth = false), client.id)
    }

    /** A token for one game's saves; the account's own stays as it is. */
    suspend fun gameToken(game: GogClient): String = withContext(Dispatchers.IO) {
        // First, so that the one it is made from is fresh.
        accessToken()
        val refresh = store.read()?.get("refresh") ?: throw GogException(GogException.Reason.SIGNED_OUT)
        val url = "$AUTH/token".toHttpUrl().newBuilder().addQueryParameter("client_id", game.id).addQueryParameter("client_secret", game.key)
            .addQueryParameter("grant_type", "refresh_token").addQueryParameter("refresh_token", refresh).addQueryParameter("without_new_session", "1").build()
        val answer = answer(Request.Builder().url(url).build())
        try { JSONObject(answer.bytes.decodeToString()).getString("access_token") } catch (_: org.json.JSONException) { throw GogException(GogException.Reason.FAILED) }
    }

    class Answer(val bytes: ByteArray, val packed: Boolean)

    /** Asks for the files of [game] in the cloud, or for the one called [name]. */
    suspend fun cloud(game: GogClient, token: String, name: String? = null, change: Request.Builder.() -> Unit = {}): Answer = withContext(Dispatchers.IO) {
        val url = "$CLOUD/${userId()}/${game.id}".toHttpUrl().newBuilder().apply { name?.split('/')?.forEach(::addPathSegment) }.build()
        // Said by ourselves, or a packed file would be unpacked on the way without a word.
        answer(Request.Builder().url(url).header("Authorization", "Bearer $token").header("Accept-Encoding", if (name == null) "identity" else "gzip").apply(change).build())
    }

    /** GOG's count of the time played of [productId]. */
    suspend fun played(productId: String): String = get("$PLAYED/$productId/users/${userId()}/sessions")

    suspend fun tellPlayed(productId: String, body: String) {
        withContext(Dispatchers.IO) {
            answer(Request.Builder().url("$PLAYED/$productId/users/${userId()}/sessions").header("Authorization", "Bearer ${accessToken()}").post(body.toRequestBody("application/json".toMediaType())).build())
        }
    }

    private fun answer(request: Request): Answer = try {
        client.newCall(request).execute().use { r ->
            when {
                r.isSuccessful -> Answer(r.body?.bytes() ?: ByteArray(0), r.header("Content-Encoding") == "gzip")
                r.code == 401 -> throw GogException(GogException.Reason.SIGNED_OUT)
                r.code == 404 -> throw GogException(GogException.Reason.NOT_OWNED)
                r.code == 408 || r.code == 429 || r.code >= 500 -> throw GogException(GogException.Reason.UNREACHABLE)
                else -> throw GogException(GogException.Reason.FAILED)
            }
        }
    } catch (e: IOException) {
        throw GogException(GogException.Reason.UNREACHABLE)
    }

    /** The games the account owns, looked up again. Returns how many. */
    /** What GOG's public catalog calls a product; null when it doesn't say. */
    suspend fun productName(id: String): String? = try {
        JSONObject(get("https://api.gog.com/v2/games/$id", auth = false)).getJSONObject("_embedded").getJSONObject("product").optString("title").ifBlank { null }
    } catch (_: GogException) { null } catch (_: org.json.JSONException) { null }

    suspend fun refreshLibrary(): Int {
        val owned = GogContent.ownedGames(get("https://embed.gog.com/user/data/games"))
        prefs.edit { putString(GAMES, owned.joinToString(",")) }
        _library.value = owned
        return owned.size
    }

    fun signOut() {
        SecureStore.forget(context, SOURCE)
        prefs.edit { clear() }
        access = null
        _login.value = null
        _library.value = emptySet()
    }

    fun recordInstall(productId: String, buildId: String) = prefs.edit { putString("install_$productId", buildId) }

    /** The build downloaded of [productId], or null. */
    fun installedBuild(productId: String): String? = prefs.getString("install_$productId", null)

    companion object {
        private const val SOURCE = "gog"
        private const val GAMES = "games"
        private const val EXPIRED = "expired"
        // GOG Galaxy's public client (the one Heroic, Minigalaxy and lgogdownloader also use).
        private const val CLIENT_ID = "46899977096215655"
        private const val CLIENT_SECRET = "9d85c43b1482497dbbce61f6e4aa173a433796eeae2ca8c5f6129f2dc4de46d9"
        private const val AUTH = "https://auth.gog.com"
        private const val SETTINGS = "https://remote-config.gog.com/components/galaxy_client/clients"
        private const val CLOUD = "https://cloudstorage.gog.com/v1"
        private const val PLAYED = "https://gameplay.gog.com/games"
        private val PLAIN = Regex("[0-9A-Za-z_-]{1,64}")
        private const val REDIRECT = "https://embed.gog.com/on_login_success?origin=client"
        private const val REDIRECT_PREFIX = "https://embed.gog.com/on_login_success"
        const val LOGIN_URL = "$AUTH/auth?client_id=$CLIENT_ID&redirect_uri=https%3A%2F%2Fembed.gog.com%2Fon_login_success%3Forigin%3Dclient" +
            "&response_type=code&layout=client2"
    }
}
