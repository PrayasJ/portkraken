package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.wand.WandGoogle
import io.github.prayasj.portkraken.core.wand.WandGoogle.Answer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class WandGoogleTest {
    @Test fun `the challenge is the one of the standard's own example`() {
        assertEquals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM", WandGoogle.challenge("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"))
    }

    @Test fun `the page is asked for without telling the verifier`() {
        val asked = WandGoogle.ask()
        val page = WandGoogle.page(asked, "infinity")
        assertTrue(page.startsWith("https://wand.com/oauth/authorize?") && "redirect_uri=wemod%3A%2F%2Foauth" in page && "provider=google" in page)
        assertTrue(asked.state in page && WandGoogle.challenge(asked.verifier) in page)
        assertFalse(asked.verifier in page)
        assertNotEquals(asked.verifier, WandGoogle.ask().verifier)
        assertEquals(43, asked.verifier.length)
    }

    @Test fun `only the answer to what was asked counts`() {
        assertEquals("a+b c", assertIs<Answer.Code>(WandGoogle.answer("wemod://oauth?code=a%2Bb+c&state=s", "s")).code)
        assertIs<Answer.Code>(WandGoogle.answer("wemod://oauth/?state=s&code=x", "s"))
        assertIs<Answer.Unasked>(WandGoogle.answer("wemod://oauth?code=x&state=other", "s"))
        assertIs<Answer.Unasked>(WandGoogle.answer("wemod://oauth?code=x", "s"))
        assertIs<Answer.Unasked>(WandGoogle.answer("wemod://oauthx?code=x&state=s", "s"))
        assertIs<Answer.Refused>(WandGoogle.answer("wemod://oauth?error=access_denied&state=s", "s"))
        assertIs<Answer.Refused>(WandGoogle.answer("wemod://oauth?state=s", "s"))
    }
}
