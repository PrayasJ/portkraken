package app.amphora.sdk.pad

import android.content.Context
import android.view.KeyEvent
import app.amphora.sdk.internal.AmphoraJson
import app.amphora.sdk.internal.AmphoraLog
import app.amphora.sdk.internal.io.writeTextAtomically
import app.amphora.sdk.internal.session.SessionGamepad
import kotlinx.serialization.Serializable
import java.io.File
import java.io.IOException

/** A button of a controller. The triggers are buttons here too. */
public enum class PadInput(public val label: String, internal val bit: Int) {
    A("A", SessionGamepad.BTN_A), B("B", SessionGamepad.BTN_B), X("X", SessionGamepad.BTN_X), Y("Y", SessionGamepad.BTN_Y),
    LB("LB", SessionGamepad.BTN_LB), RB("RB", SessionGamepad.BTN_RB), LT("LT", 0), RT("RT", 0),
    L3("L3", SessionGamepad.BTN_L3), R3("R3", SessionGamepad.BTN_R3), BACK("Back", SessionGamepad.BTN_BACK), START("Start", SessionGamepad.BTN_START),
    UP("\u2191", SessionGamepad.BTN_DPAD_UP), DOWN("\u2193", SessionGamepad.BTN_DPAD_DOWN), LEFT("\u2190", SessionGamepad.BTN_DPAD_LEFT), RIGHT("\u2192", SessionGamepad.BTN_DPAD_RIGHT),
}

/** What a button does in the game instead. */
public sealed interface PadAction {
    public data class Button(val input: PadInput) : PadAction
    /** A key, by its Android code. */
    public data class Key(val code: Int) : PadAction
    public data class Mouse(val button: MouseButton) : PadAction
    public data object WheelUp : PadAction
    public data object WheelDown : PadAction
    public data object Nothing : PadAction

    public enum class MouseButton(internal val bit: Int) { LEFT(1), RIGHT(2), MIDDLE(4) }

    /** As it is kept in a profile. */
    public val text: String get() = when (this) {
        is Button -> "pad:${input.name}"
        is Key -> "key:$code"
        is Mouse -> "mouse:${button.name}"
        WheelUp -> "wheel:UP"
        WheelDown -> "wheel:DOWN"
        Nothing -> "none"
    }

    public companion object {
        /** Null for what makes no sense. */
        public fun of(code: String): PadAction? = when (code) {
            "none" -> Nothing
            "wheel:UP" -> WheelUp
            "wheel:DOWN" -> WheelDown
            else -> {
                val what = code.substringAfter(':', "")
                when (code.substringBefore(':')) {
                    "pad" -> PadInput.entries.firstOrNull { it.name == what }?.let(::Button)
                    "key" -> what.toIntOrNull()?.takeIf { it in KEYS }?.let(::Key)
                    "mouse" -> MouseButton.entries.firstOrNull { it.name == what }?.let(::Mouse)
                    else -> null
                }
            }
        }

        /** The keys that can be picked, with their names, in the order they are shown. */
        public val KEYS: Map<Int, String> = buildMap {
            for (n in 0..25) put(KeyEvent.KEYCODE_A + n, ('A' + n).toString())
            for (n in 1..9) put(KeyEvent.KEYCODE_0 + n, "$n")
            put(KeyEvent.KEYCODE_0, "0")
            put(KeyEvent.KEYCODE_SPACE, "Space")
            put(KeyEvent.KEYCODE_ENTER, "Enter")
            put(KeyEvent.KEYCODE_ESCAPE, "Esc")
            put(KeyEvent.KEYCODE_TAB, "Tab")
            put(KeyEvent.KEYCODE_SHIFT_LEFT, "Shift")
            put(KeyEvent.KEYCODE_CTRL_LEFT, "Ctrl")
            put(KeyEvent.KEYCODE_ALT_LEFT, "Alt")
            put(KeyEvent.KEYCODE_DEL, "Backspace")
            put(KeyEvent.KEYCODE_DPAD_UP, "Up")
            put(KeyEvent.KEYCODE_DPAD_DOWN, "Down")
            put(KeyEvent.KEYCODE_DPAD_LEFT, "Left")
            put(KeyEvent.KEYCODE_DPAD_RIGHT, "Right")
            for (n in 1..12) put(KeyEvent.KEYCODE_F1 + n - 1, "F$n")
        }
    }
}

/** What a stick does. */
public enum class StickUse { STICK, OTHER_STICK, WASD, ARROWS, MOUSE }

/** What turning the device, or a controller that feels it, does. */
public enum class GyroUse { OFF, STICK, MOUSE }

/** How a controller works in one game. What isn't in [buttons] does what it says on it. */
@Serializable
public data class PadProfile(
    val buttons: Map<String, String> = emptyMap(),
    val left: StickUse = StickUse.STICK,
    val right: StickUse = StickUse.STICK,
    /** Of the mouse, in percent. */
    val speed: Int = 100,
    val gyro: GyroUse = GyroUse.OFF,
    /** Only while the left trigger is held. */
    val gyroAims: Boolean = true,
    val gyroSpeed: Int = 100,
    val gyroFlipped: Boolean = false,
) {
    public fun of(input: PadInput): PadAction = buttons[input.name]?.let(PadAction::of) ?: PadAction.Button(input)

    public fun with(input: PadInput, action: PadAction): PadProfile =
        copy(buttons = if (action == PadAction.Button(input)) buttons - input.name else buttons + (input.name to action.text))

    /** Empty for a controller that is just that. */
    public fun write(): String = if (this == PadProfile()) "" else AmphoraJson.encodeToString(serializer(), this)

    public companion object {
        /** For games that know no controller. */
        public val KEYBOARD: PadProfile = PadProfile(
            buttons = mapOf(
                PadInput.A to PadAction.Key(KeyEvent.KEYCODE_SPACE), PadInput.B to PadAction.Key(KeyEvent.KEYCODE_CTRL_LEFT),
                PadInput.X to PadAction.Key(KeyEvent.KEYCODE_R), PadInput.Y to PadAction.Key(KeyEvent.KEYCODE_E),
                PadInput.LB to PadAction.Key(KeyEvent.KEYCODE_Q), PadInput.RB to PadAction.Key(KeyEvent.KEYCODE_F),
                PadInput.LT to PadAction.Mouse(PadAction.MouseButton.RIGHT), PadInput.RT to PadAction.Mouse(PadAction.MouseButton.LEFT),
                PadInput.L3 to PadAction.Key(KeyEvent.KEYCODE_SHIFT_LEFT), PadInput.R3 to PadAction.Mouse(PadAction.MouseButton.MIDDLE),
                PadInput.BACK to PadAction.Key(KeyEvent.KEYCODE_TAB), PadInput.START to PadAction.Key(KeyEvent.KEYCODE_ESCAPE),
                PadInput.UP to PadAction.WheelUp, PadInput.DOWN to PadAction.WheelDown,
                PadInput.LEFT to PadAction.Key(KeyEvent.KEYCODE_1), PadInput.RIGHT to PadAction.Key(KeyEvent.KEYCODE_2),
            ).entries.associate { (input, action) -> input.name to action.text },
            left = StickUse.WASD, right = StickUse.MOUSE,
        )

        public fun read(text: String?): PadProfile = try {
            if (text.isNullOrBlank()) PadProfile() else AmphoraJson.decodeFromString(serializer(), text)
        } catch (_: IllegalArgumentException) {
            PadProfile()
        }

        private fun file(context: Context, game: String) = File(context.filesDir, "pad-profiles/${game.filter { it.isLetterOrDigit() || it in "-_." }}")

        /** The one the next start of [game] has. */
        public fun of(context: Context, game: String): PadProfile = try {
            read(file(context, game).takeIf(File::isFile)?.readText())
        } catch (e: IOException) {
            AmphoraLog.w("controller profile not read", e)
            PadProfile()
        }

        public fun set(context: Context, game: String, profile: PadProfile) {
            val file = file(context, game)
            try {
                val text = profile.write()
                if (text.isEmpty()) file.delete() else {
                    file.parentFile?.mkdirs()
                    writeTextAtomically(file, text)
                }
            } catch (e: IOException) {
                AmphoraLog.w("controller profile not saved", e)
            }
        }
    }
}
