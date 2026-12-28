package app.amphora.sdk

import app.amphora.sdk.internal.session.PlayNotes
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayNotesTest {
    @Test fun `a run in one line`() {
        val notes = PlayNotes(1000, 2000)
        for (i in 1..30) notes.look(if (i <= 3) 20f else 60f, 30f + i / 10f, if (i < 20) 80 else 79, false, 6f)
        assertEquals("1000\t60\t60\t60\t33.0\t80\t79\t0\t6.0\t1280x800", notes.line("1280x800"))
        notes.look(20f, null, null, true, 9f)
        assertEquals("1000\t62\t60\t20\t33.0\t80\t79\t1\t6.0\t1280x800", notes.line("1280x800"))
    }

    @Test fun `nothing known is no number`() = assertEquals("5\t0\t0\t0\t0.0\t-1\t-1\t0\t0.0\tx", PlayNotes(5, 2000).line("x"))

    @Test fun `a run replaces its own line and old ones go`() {
        assertEquals(listOf("1\ta", "2\tc"), PlayNotes.into(listOf("1\ta", "2\tb", ""), "2\tc"))
        assertEquals(30, PlayNotes.into((1..40).map { "$it\tx" }, "41\tx").size)
    }
}
