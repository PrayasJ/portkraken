package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.stats.Redact
import io.github.prayasj.portkraken.core.stats.SignedFixes
import io.github.prayasj.portkraken.core.stats.Stats
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class StatsTest {
    @Test fun `a log loses what says who someone is and keeps what says what went wrong`() {
        val log = "user a.b@c.com at 192.168.1.4 id 76561198000000000 token=abc123 C:\\users\\Jane Doe\\x " +
            "C:\\users\\steamuser\\save\n/storage/emulated/0/Jane games/x.exe\nerr:module:import d3dx9_43.dll not found"
        val out = Redact.of(log)
        for (gone in listOf("a.b@c.com", "192.168", "7656119", "abc123", "Jane")) assertFalse(gone in out, gone)
        assert("users\\steamuser\\save" in out && "d3dx9_43.dll not found" in out) { out }
    }

    @Test fun `fixes count only with the maintainer's signature`() {
        val pair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val sign = Signature.getInstance("SHA256withECDSA").apply { initSign(pair.private); update("{}".toByteArray()) }.sign()
        val base64 = Base64.getEncoder()
        val key = base64.encodeToString(pair.public.encoded)
        val answer = """{"body":"{}","signature":"${base64.encodeToString(sign)}"}"""
        assertEquals("{}", SignedFixes.read(answer, key))
        assertNull(SignedFixes.read(answer.replace("\"{}\"", "\"[]\""), key))
        assertNull(SignedFixes.read(answer, "not a key"))
        assertNull(SignedFixes.read("{}", key))
    }

    @Test fun `what others with the chip found`() {
        val games = Stats.chipGames("""{"games":{"steam:1":{"reports":3,"failed":1,"fps":50}}}""")!!
        assertEquals(50, games.getValue("steam:1").fps)
        assertNull(Stats.chipGames("nonsense"))
    }
}
