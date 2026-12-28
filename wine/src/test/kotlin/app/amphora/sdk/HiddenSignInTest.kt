package app.amphora.sdk

import app.amphora.sdk.internal.session.SECRET
import org.junit.Assert.assertEquals
import org.junit.Test

class HiddenSignInTest {
    private fun told(arg: String) = SECRET.replace(arg) { "${it.groupValues[1]}=(hidden)" }

    @Test fun `who signs in isn't in the log`() {
        assertEquals("-AUTH_PASSWORD=(hidden)", told("-AUTH_PASSWORD=abc123"))
        assertEquals("-epicusername=(hidden)", told("-epicusername=Some One \"x\""))
        assertEquals("-epicuserid=(hidden)", told("-epicuserid=0123"))
        assertEquals("-epicapp=Catnip", told("-epicapp=Catnip"))
    }
}
