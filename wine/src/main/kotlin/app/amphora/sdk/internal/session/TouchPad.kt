package app.amphora.sdk.internal.session

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/** One thing on the on-screen controller that can be moved, resized or hidden. */
internal enum class PadPart(val key: String, val label: String, val button: Int = 0) {
    LeftStick("ls", "L"),
    RightStick("rs", "R"),
    Dpad("dpad", ""),
    Face("face", ""),
    LeftTrigger("lt", "LT"),
    LeftShoulder("lb", "LB", SessionGamepad.BTN_LB),
    RightShoulder("rb", "RB", SessionGamepad.BTN_RB),
    RightTrigger("rt", "RT"),
    LeftStickClick("l3", "L3", SessionGamepad.BTN_L3),
    RightStickClick("r3", "R3", SessionGamepad.BTN_R3),
    View("view", "", SessionGamepad.BTN_BACK),
    Menu("menu", "", SessionGamepad.BTN_START),
}

/** What the player changed about a part: how far it was moved, in dp at the normal size, and how big it is. */
internal data class PadChange(val dx: Float = 0f, val dy: Float = 0f, val size: Float = 1f, val hidden: Boolean = false)

/** The player's own arrangement; a part that isn't in it is where it always is. */
internal data class PadLayout(val changes: Map<PadPart, PadChange> = emptyMap()) {
    fun of(part: PadPart): PadChange = changes[part] ?: PadChange()

    fun with(part: PadPart, change: PadChange): PadLayout =
        PadLayout(if (change == PadChange()) changes - part else changes + (part to change))

    fun encode(): String = changes.entries.joinToString(";") { (part, c) ->
        "${part.key}:${c.dx},${c.dy},${c.size},${if (c.hidden) 1 else 0}"
    }

    companion object {
        const val SMALLEST = 0.6f
        const val BIGGEST = 1.8f

        /** Reads what [encode] wrote; anything that makes no sense is left out. */
        fun decode(text: String?): PadLayout = PadLayout(
            text.orEmpty().split(';').mapNotNull { entry ->
                val part = PadPart.entries.firstOrNull { it.key == entry.substringBefore(':') } ?: return@mapNotNull null
                val v = entry.substringAfter(':', "").split(',')
                val n = v.take(3).map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return@mapNotNull null }
                if (v.size != 4 || n.size != 3) return@mapNotNull null
                part to PadChange(n[0], n[1], n[2].coerceIn(SMALLEST, BIGGEST), v[3] == "1")
            }.toMap(),
        )
    }
}

/** Where a part is, in dp: its center and half its width and height. */
internal data class PadSpot(val part: PadPart, val x: Float, val y: Float, val halfW: Float, val halfH: Float, val hidden: Boolean) {
    val round: Boolean get() = halfW == halfH

    /** How far outside the part a point is; 0 or less is on it. */
    fun distance(px: Float, py: Float): Float =
        if (round) hypot(px - x, py - y) - halfW else maxOf(abs(px - x) - halfW, abs(py - y) - halfH)
}

/**
 * Where everything goes on a screen of [width] by [height] dp. Thumbs reach the same distance on a phone
 * and on a tablet, so sizes and places are real ones measured from the lower corners; only a very low
 * screen makes them smaller, and a tall one lifts them to where the hands hold it.
 */
internal class PadPlan(val width: Float, val height: Float, private val layout: PadLayout, size: Float) {
    /** How big one dp of the design is here. */
    val unit: Float = size * min(1f, min(height / 360f, width / 640f)).coerceAtLeast(0.5f)
    private val lift = ((height - 400f) * 0.22f).coerceIn(0f, 130f)

    val spots: List<PadSpot> = PadPart.entries.map(::place)
    private val shown = spots.filter { !it.hidden }

    fun spot(part: PadPart): PadSpot = spots.first { it.part == part }

    private fun place(part: PadPart): PadSpot {
        val u = unit
        val left: Boolean
        // From the side and from the bottom, both up to the part's center.
        val side: Float
        val up: Float
        var w: Float
        var h: Float
        when (part) {
            PadPart.LeftStick -> { left = true; side = 110f; up = 125f; w = 58f; h = 58f }
            PadPart.RightStick -> { left = false; side = 260f; up = 70f; w = 46f; h = 46f }
            PadPart.Dpad -> { left = true; side = 260f; up = 70f; w = 52f; h = 52f }
            PadPart.Face -> { left = false; side = 110f; up = 125f; w = 76f; h = 76f }
            PadPart.LeftTrigger -> { left = true; side = 62f; up = 315f; w = 40f; h = 23f }
            PadPart.LeftShoulder -> { left = true; side = 156f; up = 315f; w = 40f; h = 23f }
            PadPart.RightTrigger -> { left = false; side = 62f; up = 315f; w = 40f; h = 23f }
            PadPart.RightShoulder -> { left = false; side = 156f; up = 315f; w = 40f; h = 23f }
            PadPart.LeftStickClick -> { left = true; side = 205f; up = 192f; w = 19f; h = 19f }
            PadPart.RightStickClick -> { left = false; side = 215f; up = 192f; w = 19f; h = 19f }
            PadPart.View -> { left = true; side = width / 2f / u - 92f; up = 0f; w = 18f; h = 18f }
            PadPart.Menu -> { left = false; side = width / 2f / u - 92f; up = 0f; w = 18f; h = 18f }
        }
        val c = layout.of(part)
        w *= u * c.size
        h *= u * c.size
        val top = part == PadPart.View || part == PadPart.Menu
        val x = (if (left) side * u else width - side * u) + c.dx * u
        val y = (if (top) 34f * u else height - up * u - lift) + c.dy * u
        return PadSpot(part, inside(x, w, width), inside(y, h, height), w, h, c.hidden)
    }

    /** The part under a finger: the nearest one, with some room for a thumb that lands beside it. */
    fun hit(x: Float, y: Float, room: Float = SLOP): PadSpot? =
        shown.map { it to it.distance(x, y) }.filter { it.second <= room * unit }.minByOrNull { it.second }?.first

    /** The stick a finger beside every part takes: each one has its lower corner of the screen to itself. */
    fun stickAt(x: Float, y: Float): PadSpot? {
        val part = when {
            x < width * 0.32f -> PadPart.LeftStick
            x > width * 0.68f -> PadPart.RightStick
            else -> return null
        }
        val top = height - lift - 235f * unit
        return shown.firstOrNull { it.part == part }?.takeIf { y > top }
    }

    /** [part] moved by a finger, kept on the screen so that it can always be reached again. */
    fun moved(part: PadPart, dx: Float, dy: Float): PadLayout {
        val c = layout.of(part)
        val next = PadPlan(width, height, layout.with(part, c.copy(dx = 0f, dy = 0f)), size = unit / base()).spot(part)
        val now = spot(part)
        val x = inside(now.x + dx, now.halfW, width)
        val y = inside(now.y + dy, now.halfH, height)
        return layout.with(part, c.copy(dx = (x - next.x) / unit, dy = (y - next.y) / unit))
    }

    private fun base() = min(1f, min(height / 360f, width / 640f)).coerceAtLeast(0.5f)

    private fun inside(at: Float, half: Float, length: Float) = if (length <= half * 2) length / 2 else at.coerceIn(half, length - half)

    companion object {
        const val SLOP = 10f
    }
}

/** Everything the controller says at one moment. Sticks go from -1 to 1, right and down being positive. */
internal data class PadReport(
    val buttons: Int = 0,
    val lx: Float = 0f,
    val ly: Float = 0f,
    val rx: Float = 0f,
    val ry: Float = 0f,
    val lt: Boolean = false,
    val rt: Boolean = false,
    val hatX: Int = 0,
    val hatY: Int = 0,
)

/** Follows the fingers on a [plan] and turns them into a [report]. */
internal class PadTouch(private val plan: PadPlan) {
    /** A finger on a stick: where the stick's middle is now and how far it is pushed. */
    class Stick(val part: PadPart, var x: Float, var y: Float, val travel: Float, var nx: Float = 0f, var ny: Float = 0f)

    private sealed interface Finger
    private class OnStick(val stick: Stick) : Finger
    private class OnFace(var buttons: Int) : Finger
    private class OnDpad(var x: Int, var y: Int) : Finger
    private class OnButton(val part: PadPart) : Finger

    private val fingers = LinkedHashMap<Int, Finger>()

    val sticks: List<Stick> get() = fingers.values.mapNotNull { (it as? OnStick)?.stick }
    val touched: Boolean get() = fingers.isNotEmpty()

    /** False when there is nothing for the finger here, so the game can have it. */
    fun down(id: Int, x: Float, y: Float): Boolean {
        val spot = plan.hit(x, y) ?: plan.stickAt(x, y) ?: return false
        val part = spot.part
        fingers[id] = when (part) {
            PadPart.LeftStick, PadPart.RightStick -> {
                if (sticks.any { it.part == part }) return false
                // The stick comes to the thumb, whole on the screen.
                val r = spot.halfW
                OnStick(Stick(part, x.coerceIn(r, maxOf(r, plan.width - r)), y.coerceIn(r, maxOf(r, plan.height - r)), r * 0.8f)).also { push(it.stick, x, y) }
            }
            PadPart.Face -> OnFace(face(spot, x, y, two = false) ?: 0)
            PadPart.Dpad -> hat(spot, x, y).let { OnDpad(it.first, it.second) }
            else -> OnButton(part)
        }
        return true
    }

    fun move(id: Int, x: Float, y: Float) {
        when (val finger = fingers[id]) {
            is OnStick -> push(finger.stick, x, y)
            // The thumb rolls from one button to the next; in the middle it keeps the last one.
            is OnFace -> face(plan.spot(PadPart.Face), x, y, two = true)?.let { finger.buttons = it }
            is OnDpad -> hat(plan.spot(PadPart.Dpad), x, y).let { finger.x = it.first; finger.y = it.second }
            is OnButton, null -> Unit
        }
    }

    fun up(id: Int) { fingers.remove(id) }

    fun clear() = fingers.clear()

    fun pressed(part: PadPart): Boolean = fingers.values.any { it is OnButton && it.part == part }

    fun report(): PadReport {
        var r = PadReport()
        fingers.values.forEach { f ->
            r = when (f) {
                is OnStick ->
                    if (f.stick.part == PadPart.LeftStick) r.copy(lx = f.stick.nx, ly = f.stick.ny) else r.copy(rx = f.stick.nx, ry = f.stick.ny)
                is OnFace -> r.copy(buttons = r.buttons or f.buttons)
                is OnDpad -> r.copy(hatX = f.x, hatY = f.y, buttons = r.buttons or SessionGamepad.dpadMaskFromHat(f.x, f.y))
                is OnButton -> when (f.part) {
                    PadPart.LeftTrigger -> r.copy(lt = true)
                    PadPart.RightTrigger -> r.copy(rt = true)
                    else -> r.copy(buttons = r.buttons or f.part.button)
                }
            }
        }
        return r
    }

    private fun push(stick: Stick, x: Float, y: Float) {
        val dx = x - stick.x
        val dy = y - stick.y
        val far = hypot(dx, dy)
        if (far > stick.travel) {
            // Pushed past its edge the stick follows, so turning back answers at once.
            val over = (far - stick.travel) / far
            stick.x += dx * over
            stick.y += dy * over
        }
        val amount = (far / stick.travel).coerceAtMost(1f)
        // A thumb at rest is never quite still; past that the push starts at zero, without a jump.
        val out = ((amount - REST) / (1f - REST)).coerceAtLeast(0f)
        stick.nx = if (far == 0f) 0f else dx / far * out
        stick.ny = if (far == 0f) 0f else dy / far * out
    }

    private fun face(spot: PadSpot, x: Float, y: Float, two: Boolean): Int? {
        val dx = x - spot.x
        val dy = y - spot.y
        if (hypot(dx, dy) < spot.halfW * 0.22f) return null
        val turn = ((atan2(dy, dx) * 180f / PI.toFloat()) + 360f) % 360f
        val nearest = FACE[((turn + 45f) / 90f).toInt() % 4]
        if (!two) return nearest
        // Halfway between two of them, the thumb is on both.
        val between = turn % 90f
        return if (between in 33f..57f) FACE[(turn / 90f).toInt() % 4] or FACE[((turn / 90f).toInt() + 1) % 4] else nearest
    }

    private fun hat(spot: PadSpot, x: Float, y: Float): Pair<Int, Int> {
        val dx = x - spot.x
        val dy = y - spot.y
        val far = hypot(dx, dy)
        if (far < spot.halfW * 0.2f) return 0 to 0
        fun way(v: Float) = if (abs(v / far) < DIAGONAL) 0 else if (v > 0) 1 else -1
        return way(dx) to way(dy)
    }

    private companion object {
        const val REST = 0.1f
        const val DIAGONAL = 0.383f

        /** Clockwise from the right, as the angles on the screen go. */
        val FACE = intArrayOf(SessionGamepad.BTN_B, SessionGamepad.BTN_A, SessionGamepad.BTN_X, SessionGamepad.BTN_Y)
    }
}
