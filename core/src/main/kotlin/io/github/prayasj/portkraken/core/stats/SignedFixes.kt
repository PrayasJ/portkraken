package io.github.prayasj.portkraken.core.stats

import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Game fixes from the server. They can change how a game starts, so they count only with the maintainer's signature
 * (ECDSA P-256 over SHA-256): getting into the server's account isn't enough. See `tools/publish-fixes.sh`.
 */
object SignedFixes {
    @Serializable
    private data class Sent(val body: String = "", val signature: String = "")

    private val json = Json { ignoreUnknownKeys = true }

    /** The fixes in the server's [answer] when [publicKey], base64 of the DER form, signed them; else null. */
    fun read(answer: String, publicKey: String): String? = try {
        val sent = json.decodeFromString(Sent.serializer(), answer)
        val key = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(publicKey)))
        val check = Signature.getInstance("SHA256withECDSA")
        check.initVerify(key)
        check.update(sent.body.toByteArray())
        sent.body.takeIf { it.isNotEmpty() && check.verify(Base64.getDecoder().decode(sent.signature)) }
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}
