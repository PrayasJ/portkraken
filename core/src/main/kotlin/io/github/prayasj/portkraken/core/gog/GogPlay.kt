package io.github.prayasj.portkraken.core.gog

import io.github.prayasj.portkraken.core.cloud.CloudFolders
import io.github.prayasj.portkraken.core.cloud.CloudPlaces
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.Instant
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * How a game is known to GOG's services: each has a name and key of its own, in its build's public manifest.
 * What GOG's cloud and its playtime expect was learned from Heroic and heroic-gogdl (both GPL-3.0).
 */
data class GogClient(val id: String, val key: String) {
    companion object {
        private val PLAIN = Regex("[0-9A-Za-z]{1,128}")

        /** From a build's manifest; null for a game that has none, and so no cloud. */
        fun of(manifest: String): GogClient? {
            val o = Json.parseToJsonElement(manifest).jsonObject
            fun text(name: String) = (o[name] as? JsonPrimitive)?.contentOrNull?.takeIf(PLAIN::matches)
            return GogClient(text("clientId") ?: return null, text("clientSecret") ?: return null)
        }
    }
}

/** A folder of saves: GOG's [name] for it, and where it is on Windows. */
data class GogFolder(val name: String, val location: String)

/** A file in the cloud as GOG lists it. [hash] is of the packed file, which differs by who packed it. */
data class GogSave(val name: String, val hash: String, val size: Long, val time: Long)

object GogSaves {
    private val json = Json { ignoreUnknownKeys = true }

    /** What is left of a file that was deleted in the cloud. */
    private const val GONE = "aadd86936a80ee8a369579c3926f1b3c"

    /** The folders a game keeps in the cloud, from GOG's settings for it; empty when it has no cloud saves. */
    fun folders(settings: String, client: String): List<GogFolder> {
        val cloud = listOf("content", "Windows", "cloudStorage").fold(json.parseToJsonElement(settings) as? JsonObject) { at, name -> at?.get(name) as? JsonObject } ?: return emptyList()
        if ((cloud["enabled"] as? JsonPrimitive)?.booleanOrNull != true) return emptyList()
        val told = cloud["locations"]?.jsonArray.orEmpty().mapNotNull { one ->
            val o = one as? JsonObject
            val name = (o?.get("name") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() && '/' !in it } ?: return@mapNotNull null
            GogFolder(name, (o["location"] as? JsonPrimitive)?.contentOrNull ?: return@mapNotNull null)
        }
        return told.ifEmpty { listOf(GogFolder("__default", "<?APPLICATION_DATA_LOCAL?>/GOG.com/Galaxy/Applications/$client/Storage/Shared/Files")) }
    }

    fun list(body: String): List<GogSave> = json.parseToJsonElement(body).jsonArray.mapNotNull { one ->
        val o = one as? JsonObject ?: return@mapNotNull null
        fun text(name: String) = (o[name] as? JsonPrimitive)?.contentOrNull
        val hash = text("hash")?.takeIf { it != GONE } ?: return@mapNotNull null
        GogSave(text("name") ?: return@mapNotNull null, hash, (o["bytes"] as? JsonPrimitive)?.longOrNull ?: 0, time(text("last_modified")))
    }

    private fun time(text: String?): Long = try { text?.let { OffsetDateTime.parse(it).toInstant().toEpochMilli() } ?: 0 } catch (_: DateTimeParseException) { 0 }

    /** As GOG wants a file's time. */
    fun time(ms: Long): String = Instant.ofEpochMilli(ms).truncatedTo(ChronoUnit.SECONDS).toString().removeSuffix("Z") + "+00:00"

    fun pack(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    /** A file that isn't whole doesn't unpack; nor does one of more than [most] bytes. */
    fun unpack(bytes: ByteArray, most: Long): ByteArray = GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (out.size() + n > most) throw IOException("too big")
            out.write(buffer, 0, n)
        }
        out.toByteArray()
    }
}

/** Where a game's [folders] are, in the Windows folder with [user] as the player's, and the game's own [install]. */
class GogPlaces(folders: List<GogFolder>, private val install: File, private val user: File) : CloudPlaces {
    private val dirs: Map<String, File> = folders.mapNotNull { folder -> dir(folder.location)?.let { folder.name to it } }.toMap()

    private fun dir(location: String): File? {
        val end = location.indexOf("?>")
        if (!location.startsWith("<?") || end < 0) return null
        val root = when (location.substring(2, end)) {
            "INSTALL" -> install
            "SAVED_GAMES" -> File(user, "Saved Games")
            "DOCUMENTS" -> File(user, "Documents")
            "APPLICATION_DATA_LOCAL" -> File(user, "AppData/Local")
            "APPLICATION_DATA_LOCAL_LOW" -> File(user, "AppData/LocalLow")
            "APPLICATION_DATA_ROAMING" -> File(user, "AppData/Roaming")
            else -> return null
        }
        // All of such a folder is never a game's saves.
        return CloudFolders.inside(root, location.substring(end + 2))
    }

    override fun file(name: String): File? = dirs[name.substringBefore('/')]?.let { CloudFolders.inside(it, name.substringAfter('/', "")) }

    override fun here(): Map<String, File>? {
        if (dirs.isEmpty()) return null
        val found = LinkedHashMap<String, File>()
        for ((name, dir) in dirs) {
            if (!dir.isDirectory) continue
            dir.walkTopDown().maxDepth(CloudFolders.DEEP).filter { it.isFile && CloudFolders.stays(dir, it) }.take(CloudFolders.MANY + 1)
                .forEach { found["$name/${it.relativeTo(dir).invariantSeparatorsPath}"] = it }
            if (found.size > CloudFolders.MANY) throw IOException("too many files")
        }
        return found
    }
}

object GogPlaytime {
    /** Minutes played, by GOG's count. */
    fun read(body: String): Int = ((Json.parseToJsonElement(body) as? JsonObject)?.get("time_sum") as? JsonPrimitive)?.doubleOrNull?.toInt()?.coerceAtLeast(0) ?: 0

    /** The body that tells GOG of time played, from and to in milliseconds. */
    fun session(from: Long, to: Long): String = buildJsonObject {
        put("session_date", from / 1000)
        put("time", (to - from) / 60_000)
    }.toString()
}
