package io.github.prayasj.portkraken.core.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream

/**
 * The files of Steam for Windows that games talk to (`pc-steam.json`): each is one piece of a package on
 * Valve's own server, taken out without the rest. [calls] are the places of the calls our helper makes in
 * this very version (tools/steam-helper), so the two change together.
 */
@Serializable
class SteamCoreList(val url: String = "", val files: List<Piece> = emptyList(), val calls: List<Int> = emptyList()) {
    /** A deflated file: where it starts in the package, and what it has to be once unpacked. */
    @Serializable
    class Piece(val name: String, val at: Long, val packed: Long, val size: Long, val sha256: String)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): SteamCoreList = json.decodeFromString(serializer(), text)
    }
}

/** Steam's own files in [dir], for the games that only start beside Steam. */
class SteamCore(private val list: SteamCoreList, val dir: File, private val client: OkHttpClient) {
    private fun mark(piece: SteamCoreList.Piece) = File(dir, "${piece.name}.sha256")

    private fun here(piece: SteamCoreList.Piece): Boolean =
        File(dir, piece.name).length() == piece.size && mark(piece).let { it.isFile && it.readText() == piece.sha256 }

    val ready: Boolean get() = list.files.isNotEmpty() && list.files.all(::here)

    /** What is still to be downloaded. */
    fun bytes(): Long = list.files.filterNot(::here).sumOf { it.packed }

    /** Gets what is missing. A file is only there once it is whole and the right one. */
    @Throws(IOException::class)
    fun get(progress: (Float) -> Unit, stop: () -> Boolean) {
        val missing = list.files.filterNot(::here)
        val all = missing.sumOf { it.packed }.coerceAtLeast(1)
        var before = 0L
        Files.createDirectories(dir.toPath())
        for (piece in missing) {
            val part = File(dir, "${piece.name}.part")
            try {
                fetch(piece, part, { progress((before + it).toFloat() / all) }, stop)
                mark(piece).delete()
                Files.move(part.toPath(), File(dir, piece.name).toPath(), StandardCopyOption.REPLACE_EXISTING)
                mark(piece).writeText(piece.sha256)
            } finally {
                part.delete()
            }
            before += piece.packed
        }
    }

    private fun fetch(piece: SteamCoreList.Piece, to: File, progress: (Long) -> Unit, stop: () -> Boolean) {
        val request = Request.Builder().url(list.url).header("Range", "bytes=${piece.at}-${piece.at + piece.packed - 1}").build()
        client.newCall(request).execute().use { response ->
            val body = response.body
            if (response.code != 206 || body == null || response.header("Content-Range")?.startsWith("bytes ${piece.at}-") != true) throw IOException("the server answered ${response.code}")
            val digest = MessageDigest.getInstance("SHA-256")
            var size = 0L
            val inflater = Inflater(true)
            try {
                to.outputStream().use { out ->
                    val input = InflaterInputStream(Counted(body.byteStream(), progress), inflater, 1 shl 16)
                    val buffer = ByteArray(1 shl 16)
                    while (true) {
                        if (stop()) throw IOException("stopped")
                        val n = input.read(buffer)
                        if (n < 0) break
                        size += n
                        if (size > piece.size) break
                        digest.update(buffer, 0, n)
                        out.write(buffer, 0, n)
                    }
                }
            } finally {
                inflater.end()
            }
            if (size != piece.size || digest.digest().joinToString("") { "%02x".format(it) } != piece.sha256) throw IOException("${piece.name} is not the file that was expected")
        }
    }

    private class Counted(from: InputStream, val told: (Long) -> Unit) : FilterInputStream(from) {
        private var done = 0L
        override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { if (it > 0) { done += it; told(done) } }
    }

    /** Who signs in: the account's name, its token and its number. */
    class SignIn(val account: String, val token: String, val steamId: Long)

    /** Leaves the helper what it needs for the next start. It deletes the note once it read it; [forgetNote] does if it never got to. */
    @Throws(IOException::class)
    fun leaveNote(helper: ByteArray, signIn: SignIn, app: Int, first: List<Installer> = emptyList()): File {
        val lines = listOf("Z:" + dir.path.replace('/', '\\'), signIn.account, signIn.token, "${full(signIn.steamId)}", "$app") + list.calls.map { "$it" } + first.flatMap { listOf(it.installed, it.command) }
        if (lines.any { '\n' in it }) throw IOException("unexpected sign-in")
        val program = File(dir, PROGRAM)
        if (!program.isFile || !program.readBytes().contentEquals(helper)) program.writeBytes(helper)
        File(dir, LOG).delete()
        File(dir, NOTE).writeText(lines.joinToString("\n") + "\n")
        return program
    }

    fun forgetNote() { File(dir, NOTE).delete() }

    /** How far the helper got the last time. */
    enum class Said { NOTHING, NO_ANSWER, NOT_OWNED, BROKEN, STARTED }

    fun said(): Said = try { File(dir, LOG).takeIf(File::isFile)?.readText()?.let(::read) } catch (_: IOException) { null } ?: Said.NOTHING

    companion object {
        /** Games look for a program of this name. */
        private const val PROGRAM = "steam.exe"
        private const val NOTE = "helper.cfg"
        private const val LOG = "helper.log"
        private const val FIRST_ACCOUNT = 76561197960265728L

        private fun full(id: Long) = if (id < FIRST_ACCOUNT) id + FIRST_ACCOUNT else id

        fun read(log: String): Said {
            val lines = log.lines()
            return when {
                "game started" in lines -> Said.STARTED
                "no answer" in lines -> Said.NO_ANSWER
                "not owned" in lines -> Said.NOT_OWNED
                lines.any { it == "no settings" || it.startsWith("core not") || it.startsWith("game not started") } -> Said.BROKEN
                else -> Said.NOTHING
            }
        }
    }
}
