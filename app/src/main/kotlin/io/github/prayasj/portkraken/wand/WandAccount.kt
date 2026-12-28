package io.github.prayasj.portkraken.wand

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import io.github.prayasj.portkraken.core.wand.WandAnswers
import io.github.prayasj.portkraken.core.wand.WandAnswers.Refusal
import io.github.prayasj.portkraken.core.wand.WandGoogle
import io.github.prayasj.portkraken.data.Http
import io.github.prayasj.portkraken.data.SecureStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import io.github.prayasj.portkraken.BuildConfig
import okhttp3.FormBody
import okhttp3.Request
import java.io.IOException

/** Why talking to Wand failed, in the player's terms. */
class WandException(val reason: Refusal) : Exception(reason.name)

data class WandLogin(val name: String, val expired: Boolean = false)

/** A sign-in with Google, which goes on in the browser. */
sealed interface Google {
    data object Idle : Google
    data object Waiting : Google
    /** Google said yes; Wand wants its human check answered as well. */
    data object Checking : Google
    data object Sending : Google
    class Failed(val reason: Refusal) : Google
}

/**
 * The player's own Wand account, for Wand's trainers. The name and password go to Wand once and are not kept;
 * what Wand gives for them is, in [SecureStore] "wand". Nothing is logged or sent to PortKraken.
 */
class WandAccount(private val context: Context) {
    private val store = SecureStore.file(context, SOURCE)
    private val prefs = context.getSharedPreferences("wand", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val pending = SecureStore.file(context, PENDING)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _login = MutableStateFlow(store.read()?.get(NAME)?.let { WandLogin(it, prefs.getBoolean(EXPIRED, false)) })
    val login: StateFlow<WandLogin?> = _login.asStateFlow()

    /** Signs in with what the player typed and the [check] their own answer to Wand's human check gave. */
    suspend fun signIn(name: String, password: String, check: String) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val form = FormBody.Builder().add("grant_type", "app_password").add("client_id", CLIENT)
                .add("username", name).add("password", password).checked(check).build()
            begin(form, name)
        }
    }

    private fun begin(form: FormBody, name: String) {
        val tokens = token(form, signingIn = true)
        val known = runCatching { WandAnswers.name(ask(Request.Builder().url("$API/v3/account"), tokens.access)) }.getOrNull() ?: name
        keep(tokens, known)
        prefs.edit { putBoolean(EXPIRED, false) }
        _login.value = WandLogin(known)
    }

    private val _google = MutableStateFlow<Google>(Google.Idle)
    val google: StateFlow<Google> = _google.asStateFlow()

    /** The page to open in the browser to sign in with Google. What it has to be answered with is kept: Android may close PortKraken meanwhile. */
    fun askGoogle(): String {
        val asked = WandGoogle.ask()
        pending.write(mapOf("verifier" to asked.verifier, "state" to asked.state, "until" to "${System.currentTimeMillis() + WandGoogle.PATIENCE}"))
        _google.value = Google.Waiting
        return WandGoogle.page(asked, CLIENT)
    }

    fun forgetGoogle(reason: Refusal? = null) {
        SecureStore.forget(context, PENDING)
        allowed = null
        _google.value = reason?.let(Google::Failed) ?: Google.Idle
    }

    /** Takes a [link] the browser opened, when it is the answer to [askGoogle]. Any app can send one, so nothing else in it is believed. */
    fun returned(link: String) {
        if (!WandGoogle.isReturn(link)) return
        scope.launch {
            mutex.withLock {
                val asked = pending.read() ?: return@launch
                val verifier = asked["verifier"] ?: return@launch
                val late = System.currentTimeMillis() > (asked["until"]?.toLongOrNull() ?: 0)
                when (val answer = WandGoogle.answer(link, asked["state"] ?: return@launch)) {
                    WandGoogle.Answer.Unasked -> return@launch
                    WandGoogle.Answer.Refused -> forgetGoogle(Refusal.CHECK)
                    is WandGoogle.Answer.Code -> if (late) forgetGoogle(Refusal.CHECK) else {
                        // A code is good once.
                        SecureStore.forget(context, PENDING)
                        allowed = answer.code to verifier
                        _google.value = Google.Checking
                    }
                }
            }
        }
    }

    /** What Google's yes is worth, until the human check is answered. */
    private var allowed: Pair<String, String>? = null

    /** Ends a sign-in with Google with the [check] the player's own answer to Wand's human check gave; empty when it failed. */
    fun checked(check: String) {
        scope.launch {
            mutex.withLock {
                val (code, verifier) = allowed ?: return@launch
                allowed = null
                if (check.isEmpty()) { _google.value = Google.Failed(Refusal.CHECK); return@launch }
                _google.value = Google.Sending
                val form = FormBody.Builder().add("grant_type", "authorization_code").add("client_id", CLIENT)
                    .add("code", code).add("redirect_uri", WandGoogle.RETURN).add("code_verifier", verifier).checked(check).build()
                _google.value = try {
                    begin(form, "Wand")
                    Google.Idle
                } catch (e: WandException) {
                    Google.Failed(if (e.reason == Refusal.UNREACHABLE || e.reason == Refusal.NOT_US) e.reason else Refusal.FAILED)
                }
            }
        }
    }

    /** GETs [path] of Wand's API as the signed-in player. */
    suspend fun get(path: String): String = withContext(Dispatchers.IO) {
        val access = mutex.withLock { access() }
        try {
            ask(Request.Builder().url(API + path), access)
        } catch (e: WandException) {
            if (e.reason != Refusal.SIGNED_OUT) throw e
            ask(Request.Builder().url(API + path), mutex.withLock { access(refused = access) })
        }
    }

    fun signOut() {
        SecureStore.forget(context, SOURCE)
        prefs.edit { clear() }
        _login.value = null
    }

    /** A token that is still good; one that Wand [refused] is not. */
    private fun access(refused: String? = null): String {
        val kept = store.read() ?: throw WandException(Refusal.SIGNED_OUT)
        val now = System.currentTimeMillis() / 1000
        kept[ACCESS]?.takeIf { it != refused && now < (kept[RENEW]?.toLongOrNull() ?: 0) }?.let { return it }
        val renewal = kept[REFRESH] ?: return expire()
        val form = FormBody.Builder().add("grant_type", "refresh_token").add("refresh_token", renewal).add("client_id", CLIENT).build()
        val tokens = try {
            token(form, signingIn = false)
        } catch (e: WandException) {
            if (e.reason == Refusal.SIGNED_OUT) expire() else throw e
        }
        keep(tokens.copy(refresh = tokens.refresh ?: renewal), kept[NAME].orEmpty())
        return tokens.access
    }

    private fun expire(): Nothing {
        prefs.edit { putBoolean(EXPIRED, true) }
        _login.value = _login.value?.copy(expired = true)
        throw WandException(Refusal.SIGNED_OUT)
    }

    private fun keep(tokens: WandAnswers.Tokens, name: String) = store.write(buildMap {
        put(ACCESS, tokens.access)
        tokens.refresh?.let { put(REFRESH, it) }
        put(RENEW, tokens.renewAt.toString())
        put(NAME, name)
    })

    private fun token(form: FormBody, signingIn: Boolean): WandAnswers.Tokens {
        val body = send(Request.Builder().url("$API/auth/token").post(form).build(), signingIn)
        return WandAnswers.tokens(body, System.currentTimeMillis() / 1000) ?: throw WandException(Refusal.FAILED)
    }

    private fun ask(request: Request.Builder, access: String): String =
        send(request.header("Authorization", "Bearer $access").build(), signingIn = false)

    private fun send(request: Request, signingIn: Boolean): String = try {
        client.newCall(request.newBuilder().header("Accept", "application/json").build()).execute().use { r ->
            val body = r.body?.string().orEmpty()
            WandAnswers.refusal(r.code, signingIn, body)?.let {
                Log.w("Wand", "${r.code} ${WandAnswers.reason(body)}")
                throw WandException(it)
            }
            body
        }
    } catch (e: IOException) {
        throw WandException(Refusal.UNREACHABLE)
    }

    companion object {
        private const val SOURCE = "wand"
        private const val PENDING = "wand_google"
        private const val API = "https://api.wemod.com"
        // Wand's own client, the only one that is given trainers. Used with Wand's permission.
        private const val CLIENT = "infinity"
        /** The human check, under the names Wand's own app, its answers and its web page (Cloudflare's own) have for it. */
        private fun FormBody.Builder.checked(check: String) = add("turnstile_token", check).add("cf_turnstile_token", check).add("cf-turnstile-response", check)
        private const val ACCESS = "access"
        private const val REFRESH = "refresh"
        private const val RENEW = "renew"
        private const val NAME = "name"
        private const val EXPIRED = "expired"
        // A redirect would carry the password on. Wand's developers gave written permission, 2026-12-28, to call
        // ourselves "Wand/<version>" here, which is theirs to grant: it is their own name, said only to their own
        // servers, for the trainers and catalogue that permission covers.
        private val client = Http.client.newBuilder().followRedirects(false)
            .addInterceptor { c -> c.proceed(c.request().newBuilder().header("User-Agent", "Wand/${BuildConfig.VERSION_NAME}").build()) }
            .build()
    }
}
