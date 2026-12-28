package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.wand.WandAnswers
import io.github.prayasj.portkraken.core.wand.WandAnswers.Refusal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WandAnswersTest {
    @Test fun `a long token is renewed a day early and a short one halfway`() {
        val long = WandAnswers.tokens("""{"access_token":"a","refresh_token":"r","expires_in":864000,"token_type":"Bearer"}""", 1000)!!
        assertEquals("a" to "r", long.access to long.refresh)
        assertEquals(1000 + 864000 - 86400L, long.renewAt)
        val short = WandAnswers.tokens("""{"access_token":"a","expires_in":3600}""", 1000)!!
        assertNull(short.refresh)
        assertEquals(2800, short.renewAt)
    }

    @Test fun `an answer that isn't one gives nothing, and tokens don't print`() {
        assertNull(WandAnswers.tokens("<html>", 0))
        assertNull(WandAnswers.tokens("""{"access_token":"","expires_in":5}""", 0))
        assertNull(WandAnswers.name("{}"))
        assertEquals("kraken", WandAnswers.name("""{"username":"kraken","email":"x"}"""))
        assertEquals("Tokens", WandAnswers.tokens("""{"access_token":"secret","expires_in":5}""", 0).toString())
    }

    @Test fun `a refusal says what was wrong`() {
        assertNull(WandAnswers.refusal(200, true))
        assertEquals(Refusal.WRONG, WandAnswers.refusal(400, true))
        assertEquals(Refusal.CHECK, WandAnswers.refusal(401, true))
        val check = "{\"error\":\"invalid_request\",\"error_description\":\"Malformed.\",\"hint\":\"Check the `cf_turnstile_token` parameter\",\"message\":\"Malformed.\"}"
        assertEquals("invalid_request: Check the `cf_turnstile_token` parameter", WandAnswers.reason(check))
        assertEquals(Refusal.NOT_US, WandAnswers.refusal(400, true, check))
        assertEquals(Refusal.WRONG, WandAnswers.refusal(400, true, "{\"error\":\"invalid_grant\"}"))
        assertEquals("", WandAnswers.reason("<html>"))
        assertEquals(Refusal.SIGNED_OUT, WandAnswers.refusal(400, false))
        assertEquals(Refusal.SIGNED_OUT, WandAnswers.refusal(401, false))
        assertEquals(Refusal.FAILED, WandAnswers.refusal(503, true))
    }

    @Test fun `the check gives its token, fails or is still going`() {
        assertEquals("t0k.en", WandAnswers.check("TURNSTILE_SUCCESS t0k.en"))
        assertEquals("", WandAnswers.check("TURNSTILE_ERROR "))
        assertEquals("", WandAnswers.check("TURNSTILE_EXPIRED "))
        assertNull(WandAnswers.check("TURNSTILE_INTERACTION_NEEDED "))
        assertNull(WandAnswers.check(null))
    }
}
