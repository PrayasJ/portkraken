package app.amphora.sdk.pad

import app.amphora.sdk.internal.session.GamepadState
import android.view.KeyEvent
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign

/** What a controller comes to in the game: what is left of the controller, and the keys and the mouse. */
internal data class PadMix(
    val pad: GamepadState,
    val keys: Set<Int> = emptySet(),
    /** The held buttons of the mouse, as Android counts them. */
    val mouse: Int = 0,
    val wheelUp: Boolean = false,
    val wheelDown: Boolean = false,
    /** How fast the mouse goes, from -1 to 1 to the right and down. */
    val mouseX: Float = 0f,
    val mouseY: Float = 0f,
)

/** Turns what one controller sends into what its [profile] makes of it. Up is positive on a stick here. */
internal class PadMixer(private val profile: PadProfile) {
    /** What was pressed before: something half pressed stays as it is, or it would flicker. */
    private val half = HashSet<String>()

    /** Whether the left trigger is held. */
    var aims = false
        private set

    private fun held(name: String, value: Float, on: Float): Boolean {
        val now = value >= if (name in half) on - SLACK else on
        if (now) half += name else half -= name
        return now
    }

    /** [turnX] and [turnY] come from the gyroscope and add to the right stick, from -1 to 1. */
    fun mix(raw: GamepadState, turnX: Float = 0f, turnY: Float = 0f): PadMix {
        val out = GamepadState()
        val keys = LinkedHashSet<Int>()
        var mouse = 0
        var wheelUp = false
        var wheelDown = false
        out.buttons = raw.buttons and PadInput.entries.fold(0) { all, one -> all or one.bit }.inv()
        aims = held("aim", raw.lt / FULL, 0.3f)
        for (input in PadInput.entries) {
            val analog = when (input) { PadInput.LT -> raw.lt; PadInput.RT -> raw.rt; else -> 0 }
            val down = when (input) {
                PadInput.LT, PadInput.RT -> held(input.name, analog / FULL, 0.3f)
                PadInput.UP -> raw.buttons and input.bit != 0 || raw.hatY < 0
                PadInput.DOWN -> raw.buttons and input.bit != 0 || raw.hatY > 0
                PadInput.LEFT -> raw.buttons and input.bit != 0 || raw.hatX < 0
                PadInput.RIGHT -> raw.buttons and input.bit != 0 || raw.hatX > 0
                else -> raw.buttons and input.bit != 0
            }
            when (val action = profile.of(input)) {
                is PadAction.Button -> {
                    // From a trigger to a trigger it stays as fine as it is.
                    val much = if (input.bit == 0) analog else if (down) FULL.toInt() else 0
                    when (action.input) {
                        PadInput.LT -> out.lt = max(out.lt, much)
                        PadInput.RT -> out.rt = max(out.rt, much)
                        else -> if (down) out.buttons = out.buttons or action.input.bit
                    }
                }
                is PadAction.Key -> if (down) keys += action.code
                is PadAction.Mouse -> if (down) mouse = mouse or action.button.bit
                PadAction.WheelUp -> wheelUp = wheelUp || down
                PadAction.WheelDown -> wheelDown = wheelDown || down
                PadAction.Nothing -> Unit
            }
        }
        var mouseX = 0f
        var mouseY = 0f
        fun stick(left: Boolean, x: Int, y: Int) {
            when (if (left) profile.left else profile.right) {
                StickUse.STICK -> if (left) { out.lx = add(out.lx, x); out.ly = add(out.ly, y) } else { out.rx = add(out.rx, x); out.ry = add(out.ry, y) }
                StickUse.OTHER_STICK -> if (left) { out.rx = add(out.rx, x); out.ry = add(out.ry, y) } else { out.lx = add(out.lx, x); out.ly = add(out.ly, y) }
                StickUse.WASD -> directions(left, x, y, KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_D, keys)
                StickUse.ARROWS -> directions(left, x, y, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, keys)
                StickUse.MOUSE -> {
                    val fx = x / FULL
                    val fy = y / FULL
                    val far = hypot(fx, fy)
                    if (far > DEAD) {
                        // Slow near the middle, to aim with.
                        val fast = ((far.coerceAtMost(1f) - DEAD) / (1 - DEAD)).let { it * it } / far
                        mouseX += fx * fast
                        mouseY -= fy * fast
                    }
                }
            }
        }
        stick(true, raw.lx, raw.ly)
        stick(false, raw.rx, raw.ry)
        out.rx = add(out.rx, turned(turnX))
        out.ry = add(out.ry, turned(turnY))
        out.hatX = (if (out.buttons and PadInput.RIGHT.bit != 0) 1 else 0) - (if (out.buttons and PadInput.LEFT.bit != 0) 1 else 0)
        out.hatY = (if (out.buttons and PadInput.DOWN.bit != 0) 1 else 0) - (if (out.buttons and PadInput.UP.bit != 0) 1 else 0)
        return PadMix(out, keys, mouse, wheelUp, wheelDown, mouseX.coerceIn(-1f, 1f), mouseY.coerceIn(-1f, 1f))
    }

    private fun directions(left: Boolean, x: Int, y: Int, up: Int, down: Int, west: Int, east: Int, keys: MutableSet<Int>) {
        val side = if (left) "l" else "r"
        if (held("$side-up", y / FULL, PUSHED)) keys += up
        if (held("$side-down", -y / FULL, PUSHED)) keys += down
        if (held("$side-west", -x / FULL, PUSHED)) keys += west
        if (held("$side-east", x / FULL, PUSHED)) keys += east
    }

    private companion object {
        const val FULL = 32767f
        const val DEAD = 0.12f
        const val SLACK = 0.08f
        /** Low enough that a stick pushed at an angle presses two keys. */
        const val PUSHED = 0.38f
        /** Games don't hear a stick that is hardly moved. */
        const val LEAST = 0.2f

        fun add(a: Int, b: Int) = (a + b).coerceIn(-32768, 32767)
        fun turned(v: Float): Int = if (abs(v) < 0.01f) 0 else (sign(v) * (LEAST + (1 - LEAST) * abs(v).coerceAtMost(1f)) * FULL).roundToInt()
    }
}

/** Turns what a gyroscope says into the way the player turned it, to the right and up, in radians a second. */
internal object PadTurn {
    /** [rotation] is how the screen is turned, in quarters, as Android counts them; 0 for a controller. */
    fun of(x: Float, y: Float, rotation: Int): Pair<Float, Float> {
        val (sx, sy) = when (rotation) {
            1 -> -y to x
            2 -> -x to -y
            3 -> y to -x
            else -> x to y
        }
        return still(-sy) to still(sx)
    }

    /** A gyroscope never says exactly nothing. */
    private fun still(v: Float) = if (abs(v) < 0.02f) 0f else v
}
