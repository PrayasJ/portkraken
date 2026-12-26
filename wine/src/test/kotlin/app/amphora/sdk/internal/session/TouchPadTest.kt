package app.amphora.sdk.internal.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TouchPadTest {
    private val screens = listOf(640f to 360f, 800f to 360f, 915f to 412f, 1152f to 736f, 1280f to 800f, 736f to 1152f)
    private fun plan(w: Float = 1152f, h: Float = 736f, layout: PadLayout = PadLayout(), size: Float = 1f) = PadPlan(w, h, layout, size)

    @Test fun `parts are on the screen and never on top of each other`() {
        for ((w, h) in screens) for (size in listOf(0.85f, 1f)) {
            val spots = plan(w, h, size = size).spots
            for (a in spots) {
                assertTrue("$a on $w x $h", a.x - a.halfW >= 0 && a.x + a.halfW <= w && a.y - a.halfH >= 0 && a.y + a.halfH <= h)
                for (b in spots) if (a.part < b.part) {
                    val apart = if (a.round && b.round) kotlin.math.hypot(a.x - b.x, a.y - b.y) - a.halfW - b.halfW
                    else maxOf(kotlin.math.abs(a.x - b.x) - a.halfW - b.halfW, kotlin.math.abs(a.y - b.y) - a.halfH - b.halfH)
                    assertTrue("${a.part} and ${b.part} overlap by ${-apart} on $w x $h at $size", apart >= 0)
                }
            }
        }
    }

    @Test fun `the middle of the screen is the game's`() {
        for ((w, h) in screens) {
            val touch = PadTouch(plan(w, h))
            assertFalse(touch.down(1, w / 2, h / 2))
            assertFalse(touch.down(1, w / 2, h - 30f))
            assertFalse(touch.touched)
        }
    }

    @Test fun `the stick comes to the thumb and starts at rest`() {
        val p = plan()
        val touch = PadTouch(p)
        assertTrue(touch.down(1, 60f, 700f))
        assertEquals(PadReport(), touch.report().copy(lx = 0f, ly = 0f))
        val rest = PadTouch(p).apply { down(1, 150f, 500f) }
        assertEquals(PadReport(), rest.report())
        rest.move(1, 250f, 500f)
        assertEquals(1f, rest.report().lx, 0.01f)
        assertEquals(0f, rest.report().ly, 0.01f)
        // It followed the thumb: a short way back is already the other direction.
        rest.move(1, 190f, 500f)
        assertTrue(rest.report().lx < 0f)
        rest.up(1)
        assertEquals(PadReport(), rest.report())
    }

    @Test fun `a thumb rolls between the buttons and can hold two`() {
        val p = plan()
        val f = p.spot(PadPart.Face)
        val touch = PadTouch(p)
        assertTrue(touch.down(1, f.x, f.y + 50f))
        assertEquals(SessionGamepad.BTN_A, touch.report().buttons)
        touch.move(1, f.x + 36f, f.y + 36f)
        assertEquals(SessionGamepad.BTN_A or SessionGamepad.BTN_B, touch.report().buttons)
        touch.move(1, f.x + 50f, f.y)
        assertEquals(SessionGamepad.BTN_B, touch.report().buttons)
        touch.move(1, f.x, f.y)
        assertEquals(SessionGamepad.BTN_B, touch.report().buttons)
        touch.move(1, f.x - 50f, f.y)
        assertEquals(SessionGamepad.BTN_X, touch.report().buttons)
        touch.move(1, f.x, f.y - 50f)
        assertEquals(SessionGamepad.BTN_Y, touch.report().buttons)
    }

    @Test fun `several fingers at once`() {
        val p = plan()
        val touch = PadTouch(p)
        val s = p.spot(PadPart.LeftStick)
        val t = p.spot(PadPart.RightTrigger)
        val d = p.spot(PadPart.Dpad)
        assertTrue(touch.down(1, s.x, s.y))
        touch.move(1, s.x, s.y - 100f)
        assertTrue(touch.down(2, t.x, t.y))
        assertTrue(touch.down(3, d.x + 30f, d.y + 30f))
        val r = touch.report()
        assertEquals(-1f, r.ly, 0.01f)
        assertTrue(r.rt)
        assertEquals(1 to 1, r.hatX to r.hatY)
        assertEquals(SessionGamepad.BTN_DPAD_RIGHT or SessionGamepad.BTN_DPAD_DOWN, r.buttons)
        touch.up(2)
        assertFalse(touch.report().rt)
        assertEquals(-1f, touch.report().ly, 0.01f)
    }

    @Test fun `a hidden part can't be touched and gives its place to the game`() {
        val hidden = PadLayout().with(PadPart.RightStick, PadChange(hidden = true)).with(PadPart.Dpad, PadChange(hidden = true))
        val p = plan(layout = hidden)
        val d = p.spot(PadPart.Dpad)
        assertEquals(null, p.hit(d.x, d.y))
        assertNull(p.stickAt(1100f, 700f))
        assertNotNull(plan().stickAt(1100f, 700f))
    }

    @Test fun `moving follows the finger, stops at the edge and survives another size`() {
        for (size in listOf(0.85f, 1f, 1.15f)) for ((w, h) in screens) {
            val p = plan(w, h, size = size)
            val before = p.spot(PadPart.Dpad)
            val after = plan(w, h, p.moved(PadPart.Dpad, 20f, -30f), size).spot(PadPart.Dpad)
            assertEquals(before.x + 20f, after.x, 0.1f)
            assertEquals(before.y - 30f, after.y, 0.1f)
            val far = plan(w, h, p.moved(PadPart.Dpad, 5000f, 5000f), size).spot(PadPart.Dpad)
            assertEquals(w, far.x + far.halfW, 0.1f)
            assertEquals(h, far.y + far.halfH, 0.1f)
        }
    }

    @Test fun `a layout is read back as it was written, and nonsense is left out`() {
        val layout = PadLayout().with(PadPart.Face, PadChange(12.5f, -8f, 1.3f)).with(PadPart.View, PadChange(hidden = true))
        assertEquals(layout, PadLayout.decode(layout.encode()))
        assertEquals(PadLayout(), PadLayout.decode(null))
        assertEquals(PadLayout(), PadLayout.decode("face:1,2;what:1,2,3,0;ls:NaN,0,1,0;rs"))
        assertEquals(PadLayout.BIGGEST, PadLayout.decode("face:0,0,99,0").of(PadPart.Face).size, 0f)
        assertEquals(PadLayout(), layout.with(PadPart.Face, PadChange()).with(PadPart.View, PadChange()))
    }
}
