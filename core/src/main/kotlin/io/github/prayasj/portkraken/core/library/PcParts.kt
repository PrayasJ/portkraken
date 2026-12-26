package io.github.prayasj.portkraken.core.library

import io.github.prayasj.portkraken.core.install.DownloadResume
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

/** Libraries of Microsoft's that games may need, and where Microsoft has them (`pc-parts.json`). */
@Serializable
class PcPartList(val sources: Map<String, Source> = emptyMap(), val parts: Map<String, List<Take>> = emptyMap()) {
    /** One download: a cabinet that starts at [at], or a [zip]. */
    @Serializable
    class Source(val url: String, val sha256: String, val bytes: Long, val at: Int = 0, val zip: Boolean = false)

    /** Files to take out of a download, or out of the cabinets [in] it; `*` stands for anything. */
    @Serializable
    class Take(val from: String, val file: String, val arch: String, val `in`: List<String> = emptyList(), val `as`: String = "")

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): PcPartList = json.decodeFromString(serializer(), text)
    }
}

/** The parts on this device: each in its own folder of [store], with `x86` and `x64` in it. */
class PcParts(private val list: PcPartList, private val store: File, private val temp: File, private val client: OkHttpClient) {
    fun has(part: String): Boolean = File(store, part).isDirectory

    /** What is still to be downloaded for [parts]. */
    fun bytes(parts: List<String>): Long = sources(parts.filterNot(::has)).sumOf { list.sources.getValue(it).bytes }

    private fun sources(parts: List<String>): Set<String> = parts.flatMapTo(LinkedHashSet()) { p -> list.parts[p].orEmpty().map { it.from } }

    /** Gets what is missing of [parts]. A part is there whole or not at all; one that is [stop]ped goes on later. */
    @Throws(IOException::class)
    fun get(parts: List<String>, progress: (Float) -> Unit, stop: () -> Boolean) {
        val missing = parts.filter { it in list.parts && !has(it) }
        if (missing.isEmpty()) return
        val all = bytes(missing).coerceAtLeast(1)
        temp.mkdirs()
        val staging = File(temp, "new")
        staging.deleteRecursively()
        try {
            var before = 0L
            for (name in sources(missing)) {
                val source = list.sources.getValue(name)
                val file = File(temp, source.sha256)
                download(source, file, { progress((before + it).toFloat() / all) }, stop)
                unpack(source, file, missing.flatMap { p -> list.parts.getValue(p).filter { it.from == name }.map { p to it } }, staging)
                before += source.bytes
            }
            store.mkdirs()
            for (part in missing) {
                if (stop()) throw IOException("stopped")
                val made = File(staging, part)
                if (made.walk().none { it.isFile }) throw IOException("nothing found of $part")
                Files.move(made.toPath(), File(store, part).toPath(), StandardCopyOption.ATOMIC_MOVE)
            }
            sources(missing).forEach { File(temp, list.sources.getValue(it).sha256).delete() }
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun download(source: PcPartList.Source, file: File, progress: (Long) -> Unit, stop: () -> Boolean) {
        if (file.length() > source.bytes) file.delete()
        if (file.length() < source.bytes) {
            val offset = file.length()
            val request = Request.Builder().url(source.url).apply { DownloadResume.rangeHeader(offset)?.let { header("Range", it) } }.build()
            client.newCall(request).execute().use { response ->
                val start = if (response.isSuccessful) DownloadResume.bodyStart(response.code, response.header("Content-Range"), offset) else null
                val input = response.body?.byteStream()
                if (start == null || input == null) throw IOException("the server answered ${response.code}")
                RandomAccessFile(file, "rw").use { out ->
                    out.setLength(start)
                    out.seek(start)
                    val buffer = ByteArray(1 shl 16)
                    var done = start
                    while (true) {
                        if (stop()) throw IOException("stopped")
                        val n = input.read(buffer)
                        if (n < 0) break
                        done += n
                        if (done > source.bytes) break
                        out.write(buffer, 0, n)
                        progress(done)
                    }
                }
            }
        }
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) { val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }
        }
        if (file.length() == source.bytes && digest.digest().joinToString("") { "%02x".format(it) } == source.sha256) return
        // Half of it is still good; a whole one that is wrong is not.
        if (file.length() >= source.bytes) file.delete()
        throw IOException("not the file that was expected")
    }

    private fun unpack(source: PcPartList.Source, file: File, takes: List<Pair<String, PcPartList.Take>>, into: File) {
        fun put(name: String, bytes: () -> ByteArray, fit: (PcPartList.Take) -> Boolean) {
            for ((part, take) in takes) if (fit(take) && like(name, take.file)) {
                val plain = take.`as`.ifEmpty { name.substringAfterLast('/').substringAfterLast('\\') }.lowercase()
                if (!plain.matches(PLAIN)) throw IOException("unexpected name $plain")
                File(into, "$part/${take.arch}/$plain").apply { parentFile?.mkdirs() }.writeBytes(bytes())
            }
        }
        if (source.zip) {
            ZipFile(file).use { zip ->
                for (entry in zip.entries()) put(entry.name, { zip.getInputStream(entry).use { it.readBytes() } }) { it.`in`.isEmpty() }
            }
            return
        }
        val bytes = RandomAccessFile(file, "r").use { it.channel.map(FileChannel.MapMode.READ_ONLY, 0, file.length()) }
        fun inner(name: String) = takes.any { (_, t) -> t.`in`.any { like(name, it) } }
        Cab(bytes, source.at).extract({ name -> inner(name) || takes.any { (_, t) -> t.`in`.isEmpty() && like(name, t.file) } }) { name, found ->
            if (!inner(name)) return@extract put(name, { found }) { it.`in`.isEmpty() }
            val at = Cab.find(found)
            if (at < 0) throw IOException("no cabinet in $name")
            val here = takes.filter { (_, t) -> t.`in`.any { like(name, it) } }.map { it.second }
            Cab(ByteBuffer.wrap(found), at).extract({ f -> here.any { like(f, it.file) } }) { f, x -> put(f, { x }) { it in here } }
        }
    }

    /** Which libraries [parts] bring, as Wine is told to take them before its own. */
    fun orders(parts: List<String>): Map<String, String> =
        parts.flatMap { File(store, it).walk().filter { f -> f.isFile } }.associate { it.nameWithoutExtension to "n,b" }

    /** Puts exactly [parts] into the Windows folder [prefix], in place of the engine's own libraries, which come back when a part goes. */
    @Throws(IOException::class)
    fun link(prefix: File, parts: List<String>) {
        val kept = File(prefix, KEPT)
        for ((arch, folder) in mapOf("x64" to "system32", "x86" to "syswow64")) {
            val windows = File(prefix, "drive_c/windows/$folder")
            if (!windows.isDirectory) continue
            val wanted = parts.flatMap { File(store, "$it/$arch").listFiles().orEmpty().toList() }.associateBy { it.name }
            val ours = File(kept, folder)
            for (old in ours.listFiles().orEmpty()) if (old.name.removeSuffix(NONE) !in wanted) {
                val place = File(windows, old.name.removeSuffix(NONE)).toPath()
                Files.deleteIfExists(place)
                if (old.name.endsWith(NONE)) old.delete() else Files.move(old.toPath(), place)
            }
            for ((name, file) in wanted) {
                val place = File(windows, name).toPath()
                val there = Files.exists(place, LinkOption.NOFOLLOW_LINKS)
                if (Files.isSymbolicLink(place) && Files.readSymbolicLink(place) == file.toPath()) continue
                ours.mkdirs()
                val keep = File(ours, name)
                val seen = Files.exists(keep.toPath(), LinkOption.NOFOLLOW_LINKS) || File(ours, name + NONE).exists()
                when {
                    seen -> Files.deleteIfExists(place)
                    there -> Files.move(place, keep.toPath())
                    else -> File(ours, name + NONE).createNewFile()
                }
                Files.createSymbolicLink(place, file.toPath())
            }
        }
    }

    /** Deletes the parts that nobody [needs] any more. */
    fun tidy(needs: Set<String>) {
        store.listFiles().orEmpty().filter { it.name !in needs }.forEach { it.deleteRecursively() }
    }

    companion object {
        private const val KEPT = ".portkraken/libraries"
        private const val NONE = ".none"
        private val PLAIN = Regex("""[a-z0-9_-]+\.dll""")

        private fun like(name: String, pattern: String): Boolean =
            Regex(pattern.split('*').joinToString(".*") { Regex.escape(it) }, RegexOption.IGNORE_CASE).matches(name)
    }
}
