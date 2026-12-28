package app.amphora.sdk.pad

import android.view.KeyEvent
import app.amphora.sdk.internal.session.DeskPort
import app.amphora.sdk.internal.session.GamepadState
import app.amphora.sdk.internal.session.PadDesk
import app.amphora.sdk.internal.session.SessionGamepad
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PadMixerTest {
    @Test fun `without changes a controller is what it was`() {
        val raw = GamepadState(buttons = SessionGamepad.BTN_A or SessionGamepad.BTN_DPAD_UP or SessionGamepad.BTN_GUIDE, lx = 5000, ly = -9, rx = 1, ry = 32767, lt = 900, rt = 32767, hatY = -1)
        assertEquals(PadMix(raw), PadMixer(PadProfile()).mix(raw))
    }

    @Test fun `buttons change places`() {
        val profile = PadProfile().with(PadInput.A, PadAction.Button(PadInput.B)).with(PadInput.B, PadAction.Button(PadInput.RT)).with(PadInput.LT, PadAction.Button(PadInput.RIGHT))
        val mix = PadMixer(profile).mix(GamepadState(buttons = SessionGamepad.BTN_A or SessionGamepad.BTN_B, lt = 32767))
        assertEquals(SessionGamepad.BTN_B or SessionGamepad.BTN_DPAD_RIGHT, mix.pad.buttons)
        assertEquals(1, mix.pad.hatX)
        assertEquals(0, mix.pad.lt)
        assertEquals(32767, mix.pad.rt)
    }

    @Test fun `keyboard and mouse`() {
        val mixer = PadMixer(PadProfile.KEYBOARD)
        val mix = mixer.mix(GamepadState(buttons = SessionGamepad.BTN_A, lx = 25000, ly = 25000, rx = 32767, rt = 32767, hatY = -1))
        assertEquals(setOf(KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_D), mix.keys)
        assertEquals(1, mix.mouse)
        assertTrue(mix.wheelUp)
        assertEquals(1f, mix.mouseX, 0.001f)
        assertEquals(GamepadState(), mix.pad)
    }

    @Test fun `a stick up moves the mouse up and a little is slow`() {
        val mixer = PadMixer(PadProfile(right = StickUse.MOUSE))
        assertTrue(mixer.mix(GamepadState(ry = 32767)).mouseY < -0.99f)
        assertTrue(mixer.mix(GamepadState(rx = 16000)).mouseX in 0.05f..0.3f)
        assertEquals(0f, mixer.mix(GamepadState(rx = 3000)).mouseX)
    }

    @Test fun `half pressed doesn't flicker`() {
        val mixer = PadMixer(PadProfile().with(PadInput.RT, PadAction.Key(KeyEvent.KEYCODE_R)))
        fun keys(v: Float) = mixer.mix(GamepadState(rt = (v * 32767).toInt())).keys.size
        assertEquals(listOf(0, 1, 1, 0, 0), listOf(keys(0.28f), keys(0.32f), keys(0.28f), keys(0.1f), keys(0.28f)))
    }

    @Test fun `turning adds to the right stick`() {
        val mixer = PadMixer(PadProfile(gyro = GyroUse.STICK))
        assertTrue(mixer.mix(GamepadState(), turnX = 0.1f).pad.rx > 6000)
        assertEquals(32767, mixer.mix(GamepadState(ry = 30000), turnY = 1f).pad.ry)
        // The left edge towards the player: to the left. The screen turned a quarter.
        assertEquals(-1f to 0f, PadTurn.of(0f, 1f, 0))
        assertEquals(-1f to 0f, PadTurn.of(1f, 0f, 1))
        assertEquals(-1f to 0f, PadTurn.of(-1f, 0f, 3))
        assertEquals(0f to 1f, PadTurn.of(1f, 0f, 0))
    }

    @Test fun `profiles are kept and nonsense is left out`() {
        val profile = PadProfile.KEYBOARD.copy(gyro = GyroUse.MOUSE, speed = 150)
        assertEquals(profile, PadProfile.read(profile.write()))
        assertEquals("", PadProfile().write())
        assertEquals(PadProfile(), PadProfile.read("{x"))
        assertEquals(PadAction.Button(PadInput.A), PadProfile(buttons = mapOf("A" to "key:99999")).of(PadInput.A))
        assertNull(PadAction.of("mouse:ELBOW"))
    }

    private class Port : DeskPort {
        val said = mutableListOf<String>()
        override fun key(code: Int, down: Boolean) { said += "$code $down" }
        override fun move(dx: Int, dy: Int, buttons: Int) { said += "move $dx $dy $buttons" }
        override fun press(buttons: Int, down: Boolean) { said += "press $buttons $down" }
        override fun wheel(steps: Int, buttons: Int) { said += "wheel $steps" }
        fun heard() = said.toList().also { said.clear() }
    }

    @Test fun `keys are held by who holds them`() {
        val port = Port()
        val desk = PadDesk(port, 1000f)
        val w = PadMix(GamepadState(), keys = setOf(51))
        desk.set(1, w)
        desk.set(1, w)
        desk.set(2, w)
        assertEquals(listOf("51 true"), port.heard())
        desk.leave(1)
        assertEquals(emptyList<String>(), port.heard())
        desk.letGo()
        assertEquals(listOf("51 false"), port.heard())
    }

    @Test fun `mouse buttons, wheel and parts of a pixel`() {
        val port = Port()
        val desk = PadDesk(port, 1000f)
        desk.set(1, PadMix(GamepadState(), mouse = 3, wheelUp = true, mouseX = 0.05f))
        desk.set(1, PadMix(GamepadState(), mouse = 2, wheelUp = true, mouseX = 0.05f))
        assertEquals(listOf("press 1 true", "press 3 true", "wheel 1", "press 2 false"), port.heard())
        assertTrue(desk.moves)
        repeat(4) { desk.tick(10) }
        assertEquals(listOf("move 1 0 2", "move 1 0 2"), port.heard())
        desk.set(1, PadMix(GamepadState()))
        assertFalse(desk.moves)
    }
}
