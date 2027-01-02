package io.github.prayasj.portkraken.core.amazon

import io.github.prayasj.portkraken.core.download.DownloadPlan
import io.github.prayasj.portkraken.core.download.PlannedFile
import io.github.prayasj.portkraken.core.library.SaveBackupRules
import java.io.ByteArrayInputStream
import java.io.IOException
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import org.tukaani.xz.LZMAInputStream
import org.tukaani.xz.XZInputStream

/** A file of a game; [hash] names it at Amazon, and is its SHA-256 when [sha256]. */
data class AmazonFile(val path: String, val size: Long, val hash: String, val sha256: Boolean)

/**
 * The list of a game's files (manifest.proto): the length of a header, the header, and the list itself, packed with
 * LZMA and signed by Amazon. Read by hand, as it needs only a few fields.
 */
object AmazonManifest {
    const val SOURCE = "amazon"

    /** Amazon's key for these lists, as nile has it. */
    private const val KEY = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA6fSRMUi3VpTtv9P4+KvMAcAIP4SYbTQfB1ns7vyUjsj8nrF2lGNtQTtGLnrNmM2ElZ2R7VmQtNiRtPMxToIW" +
        "Rajin0H0OyzGrHA8P6w96Mj4q1JeORCzJeVFgLOBClCCMmB+5bJBWnJcq/sEMwu9gGynCeiYNLt7ZMVpL1GOsNjl+yLk7OMMGpMj1JWCVFfgYE9Lud1QZJllFAWhRBoT" +
        "wTctAUZTikObFUoBm+KEiCsKIcay4WOybvJwxTNBUl2GL8c+ihrT2ntLPpb9aIJE/gXU3Ihl5oXe/0P/QN0CRu/ybXWLiGzIYqKIok4nepkdo8V3gWR55K801pOuck0BawIDAQAB"

    private const val MOST = 64 * 1024 * 1024

    /** [signed] false is for tests only: without it a list Amazon didn't sign is turned down. */
    fun files(bytes: ByteArray, signed: Boolean = true): List<AmazonFile> {
        require(bytes.size > 4) { "too short" }
        val length = bytes.take(4).fold(0) { n, b -> (n shl 8) or (b.toInt() and 0xff) }
        require(length in 1..bytes.size - 4) { "no header" }
        val header = Message(bytes, 4, 4 + length)
        var packed = false
        var signature: ByteArray? = null
        header.each { field, value ->
            when (field) {
                1 -> value.message().each { f, v -> if (f == 1) packed = v.number == 1L }
                3 -> value.message().each { f, v -> if (f == 2) signature = v.bytes() }
            }
        }
        var body = bytes.copyOfRange(4 + length, bytes.size)
        if (packed) body = unpack(body)
        if (signed) {
            val check = Signature.getInstance("SHA256withRSA")
            check.initVerify(KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.getDecoder().decode(KEY))))
            check.update(body)
            require(signature != null && check.verify(signature)) { "not signed by Amazon" }
        }
        val files = ArrayList<AmazonFile>()
        Message(body, 0, body.size).each { field, packages ->
            if (field == 1) packages.message().each { f, file -> if (f == 2) files += file(file.message()) }
        }
        return files
    }

    private fun file(message: Message): AmazonFile {
        var path = ""
        var size = 0L
        var hash = ""
        var sha256 = true
        message.each { field, value ->
            when (field) {
                1 -> path = value.bytes().decodeToString().replace('\\', '/')
                3 -> size = value.number
                5 -> value.message().each { f, v ->
                    if (f == 1) sha256 = v.number == 0L
                    if (f == 2) hash = v.bytes().joinToString("") { "%02x".format(it) }
                }
            }
        }
        require(SaveBackupRules.safePath(path) != null && hash.isNotEmpty() && size >= 0) { "a file that can't be taken" }
        return AmazonFile(path, size, hash, sha256)
    }

    /** What to download: each file's [PlannedFile.ref] is the game's entitlement and the file's name at Amazon. */
    fun plan(key: String, title: String, entitlement: String, files: List<AmazonFile>): DownloadPlan = DownloadPlan(
        key, SOURCE, title,
        files.map { PlannedFile(it.path, it.size, ref = "$entitlement ${it.hash}", version = it.hash, sha256 = it.hash.takeIf { _ -> it.sha256 }) },
    )

    private fun unpack(bytes: ByteArray): ByteArray {
        // Either container is in use: .xz says so with its first bytes, the older .lzma has no mark.
        val xz = bytes.size > 6 && bytes[0] == 0xFD.toByte() && bytes.copyOfRange(1, 5).decodeToString() == "7zXZ"
        val input = ByteArrayInputStream(bytes)
        return (if (xz) XZInputStream(input, MOST / 1024) else LZMAInputStream(input, MOST / 1024)).use { unpacked ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val n = unpacked.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MOST) throw IOException("the list is too large")
            }
            out.toByteArray()
        }
    }

    /** The fields of a protocol buffer message between [from] and [to] of [data]. */
    private class Message(private val data: ByteArray, private val from: Int, private val to: Int) {
        class Value(private val data: ByteArray, private val from: Int, private val to: Int, val number: Long) {
            fun bytes(): ByteArray = data.copyOfRange(from, to)
            fun message() = Message(data, from, to)
        }

        fun each(take: (Int, Value) -> Unit) {
            var at = from
            fun varint(): Long {
                var result = 0L
                var shift = 0
                while (true) {
                    require(at < to && shift < 64) { "cut short" }
                    val b = data[at++].toInt()
                    result = result or ((b and 0x7f).toLong() shl shift)
                    if (b and 0x80 == 0) return result
                    shift += 7
                }
            }
            while (at < to) {
                val tag = varint()
                when ((tag and 7).toInt()) {
                    0 -> take((tag shr 3).toInt(), Value(data, at, at, varint()))
                    2 -> {
                        val length = varint()
                        require(length >= 0 && length <= to - at) { "cut short" }
                        take((tag shr 3).toInt(), Value(data, at, at + length.toInt(), 0))
                        at += length.toInt()
                    }
                    else -> throw IllegalArgumentException("unknown field")
                }
            }
        }
    }
}
