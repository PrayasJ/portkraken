package io.github.prayasj.portkraken.core.library

import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyStore
import java.security.MessageDigest
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Who signed a Windows program (Authenticode), checked the way Windows does. */
object ProgramSignature {
    /**
     * The organization that signed [program] as it is here, or null: not signed, changed since, or by someone whom none
     * of [roots] vouches for. The certificates may have run out by now: a signature is as old as its program.
     */
    fun signer(program: ByteArray, roots: List<X509Certificate> = systemRoots): String? = try {
        check(program, roots)
    } catch (_: Exception) {
        // Anything odd about it is a no.
        null
    }

    private fun check(b: ByteArray, roots: List<X509Certificate>): String? {
        val at = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val header = at.getInt(0x3C)
        if (at.getShort(0).toInt() != 0x5A4D || at.getInt(header) != 0x4550) return null
        val options = header + 24
        val entry = options + (if (at.getShort(options).toInt() == 0x20B) 144 else 128)
        val start = at.getInt(entry)
        val size = at.getInt(entry + 4)
        // The signature is the last thing in the file: nothing can hide behind it.
        if (start <= entry || size < 8 || start.toLong() + size != b.size.toLong() || at.getShort(start + 6).toInt() != 2) return null
        val length = at.getInt(start)
        if (length !in 9..size || size - length >= 8) return null

        val signed = Der(b, start + 8, start + length).next().inside().run { next(); next().inside().next().inside() }
        signed.next() // its version
        signed.next()
        val content = signed.next().inside().run { next(); next().inside().next() }
        val certificates = CertificateFactory.getInstance("X.509").let { factory ->
            signed.next().also { require(it.tag == 0xA0) }.inside().all().map { factory.generateCertificate(ByteArrayInputStream(it.whole())) as X509Certificate }
        }
        val info = signed.all().last().also { require(it.tag == 0x31) }.inside().next().inside()
        info.next()
        val by = info.next().inside().run { next().whole() to next().value() }
        val kind = digest(info.next()) ?: return null
        val said = info.next().also { require(it.tag == 0xA0) }
        info.next()
        val proof = info.next().value()

        // The file is the one that the signed text tells of,
        val told = content.inside().run { next(); next().inside() }
        val how = digest(told.next()) ?: return null
        val file = MessageDigest.getInstance(how).run {
            update(b, 0, options + 64)
            update(b, options + 68, entry - options - 68)
            update(b, entry + 8, start - entry - 8)
            digest()
        }
        if (!file.contentEquals(told.next().value())) return null
        // the text is the one that was signed,
        val text = said.inside().all().map { it.inside() }.firstOrNull { it.next().value().contentEquals(MESSAGE_DIGEST) }?.next()?.inside()?.next()?.value()
        if (text == null || !MessageDigest.getInstance(kind).digest(content.value()).contentEquals(text)) return null
        val own = certificates.single { it.issuerX500Principal.encoded.contentEquals(by.first) && it.serialNumber.toByteArray().contentEquals(by.second) }
        val right = Signature.getInstance(kind.replace("-", "") + "withRSA").run {
            initVerify(own.publicKey)
            update(said.whole().also { it[0] = 0x31 })
            verify(proof)
        }
        if (!right || own.extendedKeyUsage?.contains(CODE) != true) return null
        // and who signed it is who they say.
        var now = own
        repeat(certificates.size + 1) {
            roots.firstOrNull { root -> root.subjectX500Principal == now.issuerX500Principal && signs(root, now) }?.let { return organization(own) }
            now = certificates.firstOrNull { it != now && it.basicConstraints >= 0 && it.subjectX500Principal == now.issuerX500Principal && signs(it, now) } ?: return null
        }
        return null
    }

    private fun signs(by: X509Certificate, one: X509Certificate) = runCatching { one.verify(by.publicKey) }.isSuccess

    private fun organization(of: X509Certificate): String? =
        Der(of.subjectX500Principal.encoded).next().inside().all().flatMap { it.inside().all() }.map { it.inside() }
            .firstOrNull { it.next().value().contentEquals(ORGANIZATION) }?.next()?.value()?.toString(Charsets.UTF_8)

    private fun digest(algorithm: Part): String? = when (algorithm.inside().next().value().joinToString("") { "%02x".format(it) }) {
        "608648016503040201" -> "SHA-256"
        "608648016503040202" -> "SHA-384"
        "608648016503040203" -> "SHA-512"
        else -> null
    }

    private val systemRoots: List<X509Certificate> by lazy {
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(null as KeyStore?) }
            .trustManagers.filterIsInstance<X509TrustManager>().flatMap { it.acceptedIssuers.toList() }
    }

    private const val CODE = "1.3.6.1.5.5.7.3.3"
    private val MESSAGE_DIGEST = byteArrayOf(0x2A, 0x86.toByte(), 0x48, 0x86.toByte(), 0xF7.toByte(), 0x0D, 0x01, 0x09, 0x04)
    private val ORGANIZATION = byteArrayOf(0x55, 0x04, 0x0A)

    private class Part(val bytes: ByteArray, val from: Int, val start: Int, val end: Int) {
        val tag: Int get() = bytes[from].toInt() and 0xFF
        fun value() = bytes.copyOfRange(start, end)
        fun whole() = bytes.copyOfRange(from, end)
        fun inside() = Der(bytes, start, end)
    }

    /** Reads one part after another; throws at the first that isn't whole. */
    private class Der(val bytes: ByteArray, var at: Int = 0, val end: Int = bytes.size) {
        fun next(): Part {
            require(at + 2 <= end && bytes[at].toInt() and 0x1F != 0x1F)
            val from = at
            var size = bytes[at + 1].toInt() and 0xFF
            at += 2
            if (size >= 0x80) {
                val count = size - 0x80
                require(count in 1..4 && at + count <= end)
                size = 0
                repeat(count) { size = (size shl 8) or (bytes[at++].toInt() and 0xFF) }
            }
            require(size >= 0 && size <= end - at)
            val start = at
            at += size
            return Part(bytes, from, start, at)
        }

        fun all(): List<Part> = buildList { while (at < end) add(next()) }
    }
}
