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

    @Test fun `sign-ins and addresses are taken out of a log`() {
        val log = listOf(
            "Authorization: Bearer aaa.bbb",
            "Set-Cookie: session=cookieval; Path=/",
            "GET https://example.com/auth?code=qqq111&state=zzz222",
            "refresh_token=rrr333 {\"access_token\": \"ttt444\"} sessionid=sss555",
            "$ wine Game.exe -AUTH_PASSWORD=ppp666 \"-epicusername=Mary Sue\" -epicuserid=x",
            "\"PersonaName\"\t\t\"Gordon F\"",
            "Logged in as Alyx Vance",
            "[U:1:1234567] userdata/87654321/config",
            "peer fe80::1ff:fe23:4567:890a and 2001:0db8:85a3:0000:0000:8a2e:0370:7334",
            "wlan0 a4:5e:60:12:34:56",
            "Steam Guard code: AB1CD",
            "k=" + "a1".repeat(60),
        ).joinToString("\n")
        val out = Redact.of(log)
        for (gone in listOf("aaa.bbb", "cookieval", "qqq111", "zzz222", "rrr333", "ttt444", "sss555", "ppp666", "Mary", "Sue", "Gordon", "Alyx", "Vance", "1234567", "87654321", "fe23", "2001:0db8", "a4:5e", "AB1CD", "a1a1a1")) assertFalse(gone in out, "$gone in $out")
        assert("https://example.com/auth?<removed>" in out && "-epicuserid=x" in out) { out }
    }

    @Test fun `what only looks like it stays in a log`() {
        val log = "0024:0114:warn:d3d:wined3d_init 12:34:56\nD3D::Device std::bad_alloc\nusername=steamuser\n" +
            "tokens: 5\n{4d36e968-e325-11ce-bfc1-08002be10318}\nerr:ntdll:RtlpWaitForCriticalSection"
        assertEquals(log, Redact.of(log))
    }

    @Test fun `the player's own names go wherever they stand`() {
        val out = Redact.of("hello GabeN, gaben's saves, gabenite, steamuser, Jo", listOf("gaben", "steamuser", "Jo"))
        assertEquals("hello <name>, <name>'s saves, gabenite, steamuser, Jo", out)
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
