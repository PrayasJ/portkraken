package io.github.prayasj.portkraken.core.wand

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * Signing in to Wand with Google, in the player's own browser: Wand's page sends them to Google and comes back to
 * [RETURN] with a code, which is only worth something together with the [Asked.verifier] that never left the app.
 */
object WandGoogle {
    const val RETURN = "wemod://oauth"
    /** How long the browser may take, in milliseconds. */
    const val PATIENCE = 15 * 60_000L

    /** One sign-in under way. */
    class Asked(val verifier: String, val state: String)

    sealed interface Answer {
        class Code(val code: String) : Answer
        /** The player said no, or Wand did. */
        data object Refused : Answer
        /** Not an answer to what was asked. */
        data object Unasked : Answer
    }

    fun ask(random: SecureRandom = SecureRandom()) = Asked(word(random), word(random))

    // Google comes back to wand.com, where a sign-in begun on Wand's older address isn't known.
    fun page(asked: Asked, client: String): String = "https://wand.com/oauth/authorize?" + listOf(
        "response_type" to "code", "client_id" to client, "redirect_uri" to RETURN,
        "code_challenge" to challenge(asked.verifier), "code_challenge_method" to "S256", "state" to asked.state, "provider" to "google",
    ).joinToString("&") { (name, value) -> "$name=${URLEncoder.encode(value, "UTF-8")}" }

    fun challenge(verifier: String): String = text(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    fun isReturn(link: String): Boolean = link.equals(RETURN, true) || listOf("?", "/", "#").any { link.startsWith(RETURN + it, true) }

    /** What the browser came back with, for the sign-in that has [state]. */
    fun answer(link: String, state: String): Answer {
        val said = runCatching {
            URI(link).rawQuery.orEmpty().split('&').filter { '=' in it }
                .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
        }.getOrNull() ?: return Answer.Unasked
        if (!isReturn(link) || said["state"] != state) return Answer.Unasked
        val code = said["code"].orEmpty().trim()
        return if (code.isEmpty() || !said["error"].isNullOrBlank()) Answer.Refused else Answer.Code(code)
    }

    private fun word(random: SecureRandom) = text(ByteArray(32).also(random::nextBytes))
    private fun text(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
}
