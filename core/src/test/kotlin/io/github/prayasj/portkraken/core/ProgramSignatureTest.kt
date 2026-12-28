package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.ProgramSignature
import java.io.File
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** `signed.bin` is a program of nothing, signed by a made-up maker whom `root.der` vouches for. */
class ProgramSignatureTest {
    private fun file(name: String) = javaClass.getResourceAsStream("/wand/$name")!!.readBytes()
    private val roots = listOf(CertificateFactory.getInstance("X.509").generateCertificate(file("root.der").inputStream()) as X509Certificate)

    @Test fun `who signed a program is told`() = assertEquals("Kraken Test", ProgramSignature.signer(file("signed.bin"), roots))

    @Test fun `someone nobody vouches for is nobody`() {
        assertNull(ProgramSignature.signer(file("signed.bin"), emptyList()))
        assertNull(ProgramSignature.signer(file("signed.bin")))
    }

    @Test fun `a program that was changed is nobody's`() {
        val good = file("signed.bin")
        // Not told by a signature: its own place and size, the checksum, and what pads it.
        val free = (0x98 + 64 until 0x98 + 68).toSet()
        val end = good.indices.last { good[it] != 0.toByte() }
        for (at in 0..end) if (at !in free) {
            val signer = ProgramSignature.signer(good.copyOf().also { it[at] = (it[at] + 1).toByte() }, roots)
            // What isn't signed itself, as the root's name in the list, may still change, but never who it is.
            if (at < 0x200) assertNull(signer, "byte $at") else assert(signer == null || signer == "Kraken Test") { "byte $at" }
        }
        assertNull(ProgramSignature.signer(good + 0, roots))
        assertNull(ProgramSignature.signer(good.copyOf(0x200), roots))
        assertNull(ProgramSignature.signer(ByteArray(0), roots))
    }

    /** With the real files at hand: `WAND_FILES=folder`. */
    @Test fun `Wand's files are Wand's`() {
        File(System.getenv("WAND_FILES") ?: return).listFiles()!!.filter { it.extension == "dll" }.forEach {
            assertEquals("WeMod LLC", ProgramSignature.signer(it.readBytes()), it.name)
            assertNull(ProgramSignature.signer(it.readBytes().also { b -> b[b.size / 2]++ }), it.name)
        }
    }
}
