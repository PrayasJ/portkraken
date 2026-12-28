package io.github.prayasj.portkraken.core.epic

import io.github.prayasj.portkraken.core.cloud.CloudFolders
import io.github.prayasj.portkraken.core.cloud.CloudPlaces
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream

/*
 * Starting a game the way Epic's launcher does, its cloud saves and its playtime. How Epic's services
 * and formats work was learned from Legendary and Heroic (both GPL-3.0).
 */

/** What Epic says about running one of its games. */
@Serializable
data class EpicItem(
    /** The game's own start options: from its build and from the catalog. */
    val command: String = "",
    /** Whether it wants a proof of purchase in a file. */
    val ownership: Boolean = false,
    val deployment: String = "",
    /** Where its saves are, "{AppData}/Game/Saves"; empty without cloud saves. */
    val saves: String = "",
    val include: String = "",
    val exclude: String = "",
) {
    fun write(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun read(text: String?): EpicItem? = try { text?.let { json.decodeFromString(serializer(), it) } } catch (_: IllegalArgumentException) { null }

        /** From the catalog's answer ([item]), the launcher service's about the build ([build]), and the build's own [command]. */
        fun of(itemId: String, item: String, build: String, command: String): EpicItem {
            val about = (json.parseToJsonElement(item).jsonObject[itemId] as? JsonObject)?.get("customAttributes") as? JsonObject
            fun attribute(name: String) = ((about?.get(name) as? JsonObject)?.get("value") as? JsonPrimitive)?.contentOrNull.orEmpty()
            val sidecar = ((json.parseToJsonElement(build).jsonObject["elements"]?.jsonArray?.firstOrNull() as? JsonObject)?.get("sidecar") as? JsonObject)?.get("config")
            // A text with JSON in it.
            val deployment = try {
                (sidecar as? JsonPrimitive)?.contentOrNull?.let { (json.parseToJsonElement(it) as? JsonObject)?.get("deploymentId") as? JsonPrimitive }?.contentOrNull
            } catch (_: IllegalArgumentException) { null }
            return EpicItem(
                command = listOf(command, attribute("AdditionalCommandLine")).map { it.trim() }.filter { it.isNotEmpty() && EpicStart.balanced(it) }.joinToString(" "),
                ownership = attribute("OwnershipToken").equals("true", true), deployment = deployment.orEmpty(),
                saves = attribute("CloudSaveFolder"), include = attribute("CloudIncludeList"), exclude = attribute("CloudExcludeList"),
            )
        }
    }
}

object EpicStart {
    /** What the launcher tells a game about the player. [code] is good for one sign-in within minutes; empty without a connection. */
    fun options(item: EpicItem, game: EpicGame, name: String, account: String, code: String, proof: String?, locale: String = "en"): String = listOfNotNull(
        item.command.ifEmpty { null },
        "-AUTH_LOGIN=unused", "-AUTH_PASSWORD=$code", "-AUTH_TYPE=exchangecode", option("-epicapp", game.appName), "-epicenv=Prod",
        proof?.let { option("-epicovt", it) },
        "-EpicPortal", option("-epicusername", name), option("-epicuserid", account), "-epiclocale=$locale", option("-epicsandboxid", game.namespace),
        item.deployment.ifEmpty { null }?.let { option("-epicdeploymentid", it) },
    ).joinToString(" ")

    private fun option(name: String, value: String): String {
        val safe = value.filter { it != '"' && !it.isISOControl() }
        return if (safe.any { it.isWhitespace() || it == '\'' }) "\"$name=$safe\"" else "$name=$safe"
    }

    /** Whether every quote in [text] is closed. */
    internal fun balanced(text: String): Boolean {
        var open: Char? = null
        for (c in text) if (open == null && (c == '"' || c == '\'')) open = c else if (c == open) open = null
        return open == null
    }
}

/** The folder of a game's saves as Epic names it, in the Windows folder with [user] as the player's, and the game's own [install]. */
class EpicPlaces(private val item: EpicItem, private val install: File, private val user: File, private val account: String) : CloudPlaces {
    private val include = patterns(item.include)
    private val exclude = patterns(item.exclude)

    /** Null when Epic names none, or one that can't be only this game's. */
    val dir: File? = find()

    private fun find(): File? {
        val parts = item.saves.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
        val (root, start) = when (parts.firstOrNull()?.lowercase()) {
            "{installdir}" -> install to emptyList()
            "{appdata}" -> user to listOf("AppData", "Local")
            "{userdir}" -> user to listOf("Documents")
            "{userprofile}" -> user to emptyList()
            "{usersavedgames}" -> user to listOf("Saved Games")
            else -> return null
        }
        val path = start.toMutableList()
        for (part in parts.drop(1)) when {
            // "{AppData}/../Roaming" is how Epic says Roaming.
            part == ".." -> if (path.isEmpty()) return null else path.removeAt(path.lastIndex)
            part.equals("{epicid}", true) -> path += account
            '{' in part || ':' in part -> return null
            else -> path += part
        }
        val whole = path.map { it.lowercase() }
        // A folder of many games' files, or the whole game, isn't its saves.
        if (root === install && path.isEmpty() && include.isEmpty()) return null
        if (root === user && whole in SHARED) return null
        return CloudFolders.walk(root, path).takeIf { CloudFolders.stays(root, it) }
    }

    override fun file(name: String): File? = dir?.let { CloudFolders.inside(it, name) }

    override fun here(): Map<String, File>? {
        val dir = dir ?: return null
        if (!dir.isDirectory) return emptyMap()
        val found = dir.walkTopDown().maxDepth(CloudFolders.DEEP).filter { it.isFile && CloudFolders.stays(dir, it) }
            .map { it.relativeTo(dir).invariantSeparatorsPath to it }
            .filter { (name, _) -> (include.isEmpty() || matches(name, include)) && !matches(name, exclude) }.take(CloudFolders.MANY + 1).toMap()
        if (found.size > CloudFolders.MANY) throw IOException("too many files")
        return found
    }

    private fun patterns(text: String) = text.split(',').map { it.trim().replace('\\', '/') }.filter { it.isNotEmpty() }

    /** As Epic's launcher takes them: a folder with a slash behind it, an ending, or a name with stars. */
    private fun matches(name: String, patterns: List<String>) = patterns.any {
        it.endsWith('/') && name.startsWith(it, true) || name.endsWith(it, true) || CloudFolders.pattern(it).matches(name)
    }

    private companion object {
        val SHARED = setOf(
            emptyList(), listOf("documents"), listOf("documents", "my games"), listOf("saved games"), listOf("appdata"),
            listOf("appdata", "local"), listOf("appdata", "locallow"), listOf("appdata", "roaming"),
        )
    }
}

/** Epic keeps each save of a game whole: a manifest named by its time, and the chunks its files are cut into, like a build. */
object EpicSaves {
    private val json = Json { ignoreUnknownKeys = true }
    private val named = DateTimeFormatter.ofPattern("yyyy.MM.dd-HH.mm.ss", Locale.ROOT).withZone(ZoneOffset.UTC)
    private const val CHUNK = 1 shl 20
    /** The format's version, which also names the chunks' folder. */
    private const val VERSION = 18

    /** The files in the cloud by name, each with the address to get it; from an answer that must have them. */
    fun links(body: String, kind: String = "readLink"): Map<String, String> {
        val files = json.parseToJsonElement(body).jsonObject["files"] as? JsonObject ?: throw EpicFormatException("no files")
        return files.mapNotNull { (name, one) -> ((one as? JsonObject)?.get(kind) as? JsonPrimitive)?.contentOrNull?.let { name to it } }.toMap()
    }

    /** The name of the newest save's manifest. */
    fun newest(links: Map<String, String>): String? = links.keys.filter { it.endsWith(".manifest") && it.substringBeforeLast('/').endsWith("/manifests") }.maxByOrNull { it.substringAfterLast('/') }

    /** When the save with this [manifest] was made, in milliseconds. */
    fun time(manifest: String): Long = try {
        Instant.from(named.parse(manifest.substringAfterLast('/').removeSuffix(".manifest"))).toEpochMilli()
    } catch (_: java.time.DateTimeException) { 0 }

    /** The body that asks for addresses to put [names]. */
    fun ask(names: Collection<String>): String = buildJsonObject { put("files", buildJsonArray { names.forEach { add(JsonPrimitive(it)) } }) }.toString()

    /**
     * [files], by their names under [folder], as a save for the cloud: what to put there by name, the manifest last,
     * so that a save cut short is none.
     */
    fun pack(appName: String, account: String, folder: String, files: Map<String, ByteArray>, at: Instant, guid: () -> IntArray = ::fresh): Map<String, ByteArray> {
        class Piece(val guid: IntArray) { val bytes = ByteArrayOutputStream(CHUNK) }
        class Part(val piece: Piece, val offset: Int, val size: Int)
        val pieces = ArrayList<Piece>()
        val parts = files.toSortedMap(String.CASE_INSENSITIVE_ORDER).takeIf { it.size == files.size }?.map { (name, bytes) ->
            val list = ArrayList<Part>()
            var from = 0
            while (from < bytes.size) {
                val piece = pieces.lastOrNull()?.takeIf { it.bytes.size() < CHUNK } ?: Piece(guid()).also { pieces += it }
                val size = minOf(bytes.size - from, CHUNK - piece.bytes.size())
                list += Part(piece, piece.bytes.size(), size)
                piece.bytes.write(bytes, from, size)
                from += size
            }
            Triple(name, bytes, list)
        } ?: throw IOException("names that differ only in case")

        val out = LinkedHashMap<String, ByteArray>()
        class Done(val hash: Long, val sha: ByteArray, val group: Int, val stored: Int)
        val done = pieces.map { piece ->
            // Epic fills the last one up.
            val data = piece.bytes.toByteArray().copyOf(CHUNK)
            val packed = deflate(data)
            val hash = rolling(data)
            val sha = MessageDigest.getInstance("SHA-1").digest(data)
            val head = Writer().int(0xB1FE3AA2.toInt()).int(3).int(66).int(packed.size).guid(piece.guid).long(hash).byte(1).raw(sha).byte(3).int(CHUNK)
            val group = (CRC32().apply { update(Writer().guid(piece.guid).bytes()) }.value % 100).toInt()
            val name = "ChunksV4/%02d/%016X_%s.chunk".format(Locale.ROOT, group, hash, piece.guid.joinToString("") { "%08X".format(Locale.ROOT, it) })
            out[name] = head.raw(packed).bytes()
            Done(hash, sha, group, out.getValue(name).size)
        }

        val version = named.format(at)
        val body = Writer()
        body.block { // about the save
            byte(0).int(VERSION).byte(0).int(0).text(appName + account).text(version).text("").text("").int(0).text("").text("").text("")
        }
        body.block { // its chunks, a column at a time
            byte(0).int(pieces.size)
            pieces.forEach { guid(it.guid) }
            done.forEach { long(it.hash) }
            done.forEach { raw(it.sha) }
            done.forEach { byte(it.group) }
            done.forEach { _ -> int(CHUNK) }
            done.forEach { long(it.stored.toLong()) }
        }
        body.block { // its files, too
            byte(0).int(parts.size)
            parts.forEach { text(it.first) }
            parts.forEach { _ -> text("") }
            parts.forEach { raw(MessageDigest.getInstance("SHA-1").digest(it.second)) }
            parts.forEach { _ -> byte(0) }
            parts.forEach { _ -> int(0) }
            parts.forEach { (_, _, list) ->
                int(list.size)
                list.forEach { int(28).guid(it.piece.guid).int(it.offset).int(it.size) }
            }
        }
        body.block { byte(0).int(1).text("CloudSaveFolder").text(folder) }
        val plain = body.bytes()
        val packed = deflate(plain)
        out["manifests/$version.manifest"] = Writer().int(0x44BEC00C).int(41).int(plain.size).int(packed.size)
            .raw(MessageDigest.getInstance("SHA-1").digest(plain)).byte(1).int(VERSION).raw(packed).bytes()
        return out
    }

    private fun fresh(): IntArray = java.util.UUID.randomUUID().let { intArrayOf((it.mostSignificantBits shr 32).toInt(), it.mostSignificantBits.toInt(), (it.leastSignificantBits shr 32).toInt(), it.leastSignificantBits.toInt()) }

    private fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater()
        try {
            return ByteArrayOutputStream().also { out -> DeflaterOutputStream(out, deflater).use { it.write(data) } }.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private val table = LongArray(256) { n -> (0 until 8).fold(n.toLong()) { i, _ -> if (i and 1L == 1L) (i ushr 1) xor -0x3693a86a2878f0beL else i ushr 1 } }

    internal fun rolling(data: ByteArray): Long = data.fold(0L) { h, b -> h.rotateLeft(1) xor table[b.toInt() and 0xff] }

    /** Little-endian numbers and Unreal's strings. */
    private class Writer {
        private val out = ByteArrayOutputStream()
        fun bytes(): ByteArray = out.toByteArray()
        fun byte(n: Int) = apply { out.write(n) }
        fun int(n: Int) = raw(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array())
        fun long(n: Long) = raw(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(n).array())
        fun raw(bytes: ByteArray) = apply { out.write(bytes, 0, bytes.size) }
        fun guid(guid: IntArray) = apply { guid.forEach(::int) }
        fun text(text: String) = when {
            text.isEmpty() -> int(0)
            text.all { it.code in 1..127 } -> int(text.length + 1).raw(text.toByteArray(Charsets.US_ASCII)).byte(0)
            else -> int(-(text.length + 1)).raw(text.toByteArray(Charsets.UTF_16LE)).byte(0).byte(0)
        }

        /** A part that starts with its own length. */
        fun block(fill: Writer.() -> Unit) = Writer().apply(fill).bytes().let { int(it.size + 4).raw(it) }
    }
}

object EpicPlaytime {
    private val json = Json { ignoreUnknownKeys = true }

    /** Minutes played by app name. */
    fun read(body: String): Map<String, Int> = json.parseToJsonElement(body).jsonArray.mapNotNull { one ->
        val o = one as? JsonObject ?: return@mapNotNull null
        val name = (o["artifactId"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null
        val seconds = (o["totalTime"] as? JsonPrimitive)?.doubleOrNull?.takeIf { it >= 0 } ?: return@mapNotNull null
        name to (seconds / 60).toInt()
    }.toMap()

    /** The body that tells Epic of time played, from and to in milliseconds. */
    fun session(appName: String, from: Long, to: Long, machine: String): String = buildJsonObject {
        put("machineId", machine)
        put("artifactId", appName)
        put("startTime", Instant.ofEpochMilli(from).toString())
        put("endTime", Instant.ofEpochMilli(to).toString())
        put("startSegment", true)
        put("endSegment", true)
    }.toString()
}
