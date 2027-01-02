package io.github.prayasj.portkraken.core.amazon

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

// How Amazon Games' own launcher talks to Amazon, as worked out by nile (github.com/imLinguin/nile, GPL-3.0).

/** One sign-in: what is made up for it, and sent back with the code Amazon answers with. */
class AmazonSignIn(val serial: String, val verifier: String) {
    val clientId: String = "$serial#$DEVICE_TYPE".toByteArray(Charsets.US_ASCII).joinToString("") { "%02x".format(it) }

    /** Amazon's own sign-in page; it ends at amazon.com with the code in the address. */
    fun url(): String {
        val challenge = base64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))
        val arguments = listOf(
            "openid.ns" to "http://specs.openid.net/auth/2.0",
            "openid.claimed_id" to "http://specs.openid.net/auth/2.0/identifier_select",
            "openid.identity" to "http://specs.openid.net/auth/2.0/identifier_select",
            "openid.mode" to "checkid_setup",
            "openid.oa2.scope" to "device_auth_access",
            "openid.ns.oa2" to "http://www.amazon.com/ap/ext/oauth/2",
            "openid.oa2.response_type" to "code",
            "openid.oa2.code_challenge_method" to "S256",
            "openid.oa2.client_id" to "device:$clientId",
            "language" to "en_US",
            "marketPlaceId" to "ATVPDKIKX0DER",
            "openid.return_to" to "https://www.amazon.com",
            "openid.pape.max_auth_age" to "0",
            "openid.assoc_handle" to "amzn_sonic_games_launcher",
            "pageId" to "amzn_sonic_games_launcher",
            "openid.oa2.code_challenge" to challenge,
        )
        return "https://amazon.com/ap/signin?" + arguments.joinToString("&") { (k, v) -> "$k=${java.net.URLEncoder.encode(v, "UTF-8")}" }
    }

    /** The request that makes this device one of the account's. */
    fun register(code: String): String = buildJsonObject {
        putJsonObject("auth_data") {
            put("authorization_code", code)
            put("client_domain", "DeviceLegacy")
            put("client_id", clientId)
            put("code_algorithm", "SHA-256")
            put("code_verifier", verifier)
            put("use_global_authentication", false)
        }
        putJsonObject("registration_data") {
            put("app_name", APP_NAME)
            put("app_version", APP_VERSION)
            put("device_model", "Windows")
            put("device_name", JsonNull)
            put("device_serial", serial)
            put("device_type", DEVICE_TYPE)
            put("domain", "Device")
            put("os_version", "10.0.19044.0")
        }
        putJsonArray("requested_extensions") { add("customer_info"); add("device_info") }
        putJsonArray("requested_token_type") { add("bearer"); add("mac_dms") }
        putJsonObject("user_context_map") {}
    }.toString()

    companion object {
        const val DEVICE_TYPE = "A2UMVHOX7UP4V7"
        const val APP_NAME = "AGSLauncher for Windows"
        const val APP_VERSION = "1.0.0"

        fun new(random: SecureRandom = SecureRandom()): AmazonSignIn {
            fun bytes(n: Int) = ByteArray(n).also(random::nextBytes)
            return AmazonSignIn(bytes(16).joinToString("") { "%02X".format(it) }, base64(bytes(32)))
        }

        private fun base64(bytes: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    }
}

data class AmazonTokens(val access: String, val refresh: String, val expiresIn: Long, val name: String)

/** A game of the account: [entitlement] asks for its files, [id] is the game. */
data class AmazonGame(val id: String, val entitlement: String, val title: String, val cover: String = "")

/** Where a game's files are now; the address stops working after a while. */
data class AmazonBuild(val version: String, val url: String) {
    private fun under(path: String): String {
        val query = url.indexOf('?')
        return if (query < 0) "$url/$path" else url.substring(0, query) + "/$path" + url.substring(query)
    }

    val manifest: String get() = under("manifest.proto")
    fun file(hash: String): String = under("files/$hash")
}

object AmazonAnswers {
    private fun parse(text: String): JsonObject = Json.parseToJsonElement(text) as? JsonObject ?: throw IllegalArgumentException("not an answer")
    private operator fun JsonElement?.get(key: String): JsonElement? = (this as? JsonObject)?.get(key)
    private val JsonElement?.text: String get() = (this as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull.orEmpty()
    private fun JsonElement?.needed(): String = text.ifEmpty { throw IllegalArgumentException("something is missing") }

    /** The code in the address the sign-in page ends at; null for any other address. */
    fun code(url: String): String? {
        if (!url.startsWith("https://www.amazon.com/")) return null
        val query = url.substringAfter('?', "").substringBefore('#')
        val code = query.split('&').firstOrNull { it.startsWith("openid.oa2.authorization_code=") }?.substringAfter('=')
        return code?.let { java.net.URLDecoder.decode(it, "UTF-8") }?.ifEmpty { null }
    }

    fun registered(text: String): AmazonTokens {
        val done = parse(text)["response"]["success"]
        val bearer = done["tokens"]["bearer"]
        return AmazonTokens(bearer["access_token"].needed(), bearer["refresh_token"].needed(), bearer["expires_in"].text.toLongOrNull() ?: 3600,
            done["extensions"]["customer_info"]["given_name"].text)
    }

    /** A new access token and how many seconds it lasts. */
    fun refreshed(text: String): Pair<String, Long> = parse(text).let { it["access_token"].needed() to (it["expires_in"].text.toLongOrNull() ?: 3600) }

    fun refreshRequest(refresh: String): String = buildJsonObject {
        put("source_token", refresh)
        put("source_token_type", "refresh_token")
        put("requested_token_type", "access_token")
        put("app_name", AmazonSignIn.APP_NAME)
        put("app_version", AmazonSignIn.APP_VERSION)
    }.toString()

    fun entitlementsRequest(serial: String, next: String?): String = buildJsonObject {
        put("Operation", "GetEntitlements")
        put("clientId", "Sonic")
        put("syncPoint", JsonNull)
        put("nextToken", next)
        put("maxResults", 50)
        put("productIdFilter", JsonNull)
        put("keyId", "d5dc8b8b-86c8-4fc4-ae93-18c0def5314d")
        put("hardwareHash", MessageDigest.getInstance("SHA-256").digest(serial.toByteArray()).joinToString("") { "%02X".format(it) })
    }.toString()

    /** One page of the account's games, and what asks for the next. */
    fun games(text: String): Pair<List<AmazonGame>, String?> {
        val answer = parse(text)
        val list = answer["entitlements"] as? JsonArray ?: throw IllegalArgumentException("no games in the answer")
        val games = list.mapNotNull { e ->
            val product = e["product"]
            val detail = product["productDetail"]
            val id = product["id"].text
            val entitlement = e["id"].text
            val title = product["title"].text
            if (id.isEmpty() || entitlement.isEmpty() || title.isEmpty()) return@mapNotNull null
            val cover = listOf(detail["details"]["pgCrownImageUrl"].text, detail["iconUrl"].text).firstOrNull { it.startsWith("https://") }.orEmpty()
            AmazonGame(id, entitlement, title, cover)
        }
        return games to answer["nextToken"].text.ifEmpty { null }
    }

    fun buildRequest(entitlement: String): String = buildJsonObject {
        put("entitlementId", entitlement)
        put("Operation", "GetGameDownload")
    }.toString()

    fun build(text: String): AmazonBuild = parse(text).let { a ->
        val url = a["downloadUrl"].needed()
        require(url.startsWith("https://")) { "not a safe address" }
        AmazonBuild(a["versionId"].text, url)
    }

    /** fuel.json: the program a game starts with, from its folder; null when it names none. */
    fun fuel(text: String): AmazonStart? = try {
        // It is allowed comments and a comma after the last entry, which JSON isn't.
        val clean = text.removePrefix("\uFEFF").replace(Regex("""("(?:[^"\\]|\\.)*")|//[^\n]*|/\*[\s\S]*?\*/""")) { it.groups[1]?.value.orEmpty() }
            .replace(Regex("""("(?:[^"\\]|\\.)*")|,(?=\s*[}\]])""")) { it.groups[1]?.value.orEmpty() }
        val main = parse(clean)["Main"]
        val command = main["Command"].text.replace('\\', '/').removePrefix("./")
        if (command.isEmpty()) null else AmazonStart(command, (main["Args"] as? JsonArray).orEmpty().map { it.text }.filter { it.isNotEmpty() })
    } catch (_: IllegalArgumentException) {
        null
    } catch (_: kotlinx.serialization.SerializationException) {
        null
    }
}

data class AmazonStart(val program: String, val args: List<String>) {
    /** The arguments as one line, each that has a space in quotes. */
    fun line(): String = args.joinToString(" ") { if (' ' in it && '"' !in it) "\"$it\"" else it }
}
