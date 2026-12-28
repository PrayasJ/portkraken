package app.amphora.sdk.internal.session

import app.amphora.sdk.pad.PadMix

/** Where keys and the mouse of a controller go. */
internal interface DeskPort {
    fun key(code: Int, down: Boolean)

    /** Moves the mouse, with these buttons held. */
    fun move(dx: Int, dy: Int, buttons: Int)

    /** [buttons] are held now; one of them was pressed, or let go of. */
    fun press(buttons: Int, down: Boolean)

    fun wheel(steps: Int, buttons: Int)
}

/**
 * The keys and the mouse as the controllers hold them. With two on the same key, it is let go of when both did.
 * [fast] is how many pixels a second a stick pushed all the way moves the mouse.
 */
internal class PadDesk(private val port: DeskPort, private val fast: Float) {
    private val mixes = LinkedHashMap<Int, PadMix>()
    private var keys: Set<Int> = emptySet()
    private var buttons = 0
    private var restX = 0f
    private var restY = 0f

    /** Whether a stick moves the mouse, so that [tick] is wanted. */
    val moves: Boolean get() = mixes.values.any { it.mouseX != 0f || it.mouseY != 0f }

    fun set(id: Int, mix: PadMix) {
        val before = mixes.put(id, mix)
        hold()
        if (mix.wheelUp && before?.wheelUp != true) port.wheel(1, buttons)
        if (mix.wheelDown && before?.wheelDown != true) port.wheel(-1, buttons)
    }

    fun leave(id: Int) {
        if (mixes.remove(id) != null) hold()
    }

    fun letGo() {
        mixes.clear()
        hold()
    }

    private fun hold() {
        val now = mixes.values.flatMapTo(LinkedHashSet()) { it.keys }
        for (key in keys - now) port.key(key, false)
        for (key in now - keys) port.key(key, true)
        keys = now
        val held = mixes.values.fold(0) { all, one -> all or one.mouse }
        for (bit in BUTTONS) if ((held xor buttons) and bit != 0) {
            buttons = buttons xor bit
            port.press(buttons, held and bit != 0)
        }
    }

    /** Moves the mouse on, [ms] after the last time. */
    fun tick(ms: Long) {
        val seconds = ms.coerceIn(0, 50) / 1000f
        move(mixes.values.sumOf { it.mouseX.toDouble() }.toFloat() * fast * seconds, mixes.values.sumOf { it.mouseY.toDouble() }.toFloat() * fast * seconds)
    }

    /** Parts of a pixel add up. */
    fun move(x: Float, y: Float) {
        restX += x
        restY += y
        val dx = restX.toInt()
        val dy = restY.toInt()
        restX -= dx
        restY -= dy
        if (dx != 0 || dy != 0) port.move(dx, dy, buttons)
    }

    private companion object { val BUTTONS = listOf(1, 2, 4) }
}
