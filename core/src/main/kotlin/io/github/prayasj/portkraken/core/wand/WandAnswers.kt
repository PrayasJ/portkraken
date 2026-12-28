package io.github.prayasj.portkraken.core.wand

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** What Wand's servers answer to a sign-in. */
object WandAnswers {
    /** [WRONG] is the name or password, [CHECK] the human check, [NOT_US] that Wand lets only its own app sign in. */
    enum class Refusal { UNREACHABLE, WRONG, CHECK, NOT_US, SIGNED_OUT, NOT_FOUND, FAILED }

    /** [renewAt] is when, in seconds, [access] should be renewed. */
    data class Tokens(val access: String, val refresh: String?, val renewAt: Long) {
        override fun toString() = "Tokens"
    }

    @Serializable
    private class Answer(
        @SerialName("access_token") val access: String,
        @SerialName("refresh_token") val refresh: String? = null,
        @SerialName("expires_in") val seconds: Long,
    )

    @Serializable
    private class Account(val username: String)

    private const val DAY = 86_400L
    private val json = Json { ignoreUnknownKeys = true }

    fun tokens(body: String, now: Long): Tokens? {
        val answer = runCatching { json.decodeFromString<Answer>(body) }.getOrNull()?.takeIf { it.access.isNotEmpty() } ?: return null
        val seconds = answer.seconds.coerceIn(0, 3650 * DAY)
        // A day before it ends, or halfway for a short one.
        return Tokens(answer.access, answer.refresh?.ifEmpty { null }, now + seconds - minOf(DAY, seconds / 2))
    }

    fun name(body: String): String? = runCatching { json.decodeFromString<Account>(body).username }.getOrNull()?.ifBlank { null }

    /** What Wand's [body] says was wrong, without anything of the player's: its own words for the kind and the part. */
    fun reason(body: String): String = listOf("error", "hint").mapNotNull { name ->
        Regex("\"$name\"\\s*:\\s*\"([^\"]{1,120})\"").find(body)?.groupValues?.get(1)
    }.joinToString(": ")

    /** Why an answer with [code] and [body] is a no, or null when it isn't one. */
    fun refusal(code: Int, signingIn: Boolean, body: String = ""): Refusal? = when {
        code in 200..299 -> null
        // Said to every app but Wand's own, also with its human check answered, before it looks at the password.
        signingIn && code == 400 && "turnstile" in reason(body) -> Refusal.NOT_US
        signingIn && code == 400 -> Refusal.WRONG
        signingIn && code == 401 -> Refusal.CHECK
        // A renewal that is no longer good is a 400.
        code == 400 || code == 401 || code == 403 -> Refusal.SIGNED_OUT
        code == 404 -> Refusal.NOT_FOUND
        else -> Refusal.FAILED
    }

    /** The token in what the check's page said, given as `TYPE token`; empty when it failed, null when it says nothing yet. */
    fun check(said: String?): String? = when {
        said == null -> null
        said.startsWith("TURNSTILE_SUCCESS ") -> said.substringAfter(' ').trim()
        said.startsWith("TURNSTILE_ERROR") || said.startsWith("TURNSTILE_SCRIPT_ERROR") || said.startsWith("TURNSTILE_EXPIRED") -> ""
        else -> null
    }
}
