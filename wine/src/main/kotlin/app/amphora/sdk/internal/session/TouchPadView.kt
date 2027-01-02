package app.amphora.sdk.internal.session

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import app.amphora.sdk.pad.PadTheme
import kotlin.math.min

/**
 * The on-screen controller. It takes only the fingers that land on it: one that lands elsewhere goes on
 * to the game below. While [editing], a finger moves the parts around instead of playing.
 */
internal class TouchPadView(context: Context) : View(context) {
    var onReport: (PadReport) -> Unit = {}
    var onPick: (PadPart?) -> Unit = {}
    var onMoved: (PadLayout) -> Unit = {}
    /** While a part is being dragged, so that nothing lies over the place it is taken to. */
    var onDragging: (Boolean) -> Unit = {}

    private var layout = PadLayout()
    private var size = 1f
    private var strength = 0.7f
    private var editing = false
    private var picked: PadPart? = null

    private val dp = resources.displayMetrics.density
    private var insetLeft = 0
    private var insetRight = 0
    private var plan = PadPlan(1f, 1f, layout, size)
    private var touch = PadTouch(plan)
    private var last = PadReport()

    private var grabbed = -1
    private var grabX = 0f
    private var grabY = 0f

    private var lastTouch = 0L
    private var theme = PadTheme.Kraken
    private var painter = PadPainter(theme.look)

    fun show(layout: PadLayout, size: Float, strength: Float, theme: PadTheme, editing: Boolean, picked: PadPart?) {
        if (theme != this.theme) {
            this.theme = theme
            painter = PadPainter(theme.look)
        }
        val moved = layout != this.layout || size != this.size
        if (editing != this.editing) release()
        this.layout = layout
        this.size = size
        this.strength = strength
        this.editing = editing
        this.picked = picked
        if (moved) replan()
        wake()
    }

    fun setSides(left: Int, right: Int) {
        if (left == insetLeft && right == insetRight) return
        insetLeft = left
        insetRight = right
        replan()
    }

    /** Lets go of everything, as when the pad goes away under a finger. */
    fun release() {
        touch.clear()
        grabbed = -1
        onDragging(false)
        report()
        invalidate()
    }

    private fun replan() {
        if (width == 0 || height == 0) return
        touch.clear()
        report()
        plan = PadPlan((width - insetLeft - insetRight) / dp, height / dp, layout, size)
        touch = PadTouch(plan)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        replan()
        // A thumb on a stick at the edge is not a swipe back.
        val edge = (32 * dp).toInt()
        val tall = min(h, (200 * dp).toInt())
        if (android.os.Build.VERSION.SDK_INT >= 29) {
            systemGestureExclusionRects = listOf(Rect(0, h - tall, edge, h), Rect(w - edge, h - tall, w, h))
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) wake() else release()
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }

    private fun report() {
        val now = touch.report()
        if (now == last) return
        val more = now.buttons and last.buttons.inv() != 0 || now.lt && !last.lt || now.rt && !last.rt
        last = now
        if (more) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        onReport(now)
    }

    private fun wake() {
        lastTouch = SystemClock.uptimeMillis()
        invalidate()
    }

    private fun MotionEvent.dpX(i: Int) = (getX(i) - insetLeft) / dp
    private fun MotionEvent.dpY(i: Int) = getY(i) / dp

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (editing) return edit(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) touch.clear()
                val i = event.actionIndex
                if (!touch.down(event.getPointerId(i), event.dpX(i), event.dpY(i)) && !touch.touched) return false
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until event.pointerCount) touch.move(event.getPointerId(i), event.dpX(i), event.dpY(i))
            MotionEvent.ACTION_POINTER_UP -> touch.up(event.getPointerId(event.actionIndex))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touch.clear()
        }
        report()
        wake()
        return true
    }

    private fun edit(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val x = event.dpX(0)
                val y = event.dpY(0)
                val part = plan.spots.map { it to it.distance(x, y) }.filter { it.second <= PadPlan.SLOP }.minByOrNull { it.second }?.first?.part
                onPick(part)
                grabbed = if (part == null) -1 else event.getPointerId(0)
                grabX = x
                grabY = y
            }
            MotionEvent.ACTION_MOVE -> {
                val i = event.findPointerIndex(grabbed)
                val part = picked
                if (grabbed >= 0 && i >= 0 && part != null) {
                    val x = event.dpX(i)
                    val y = event.dpY(i)
                    if (x != grabX || y != grabY) onDragging(true)
                    layout = plan.moved(part, x - grabX, y - grabY)
                    replan()
                    onMoved(layout)
                    grabX = x
                    grabY = y
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                grabbed = -1
                onDragging(false)
            }
        }
        return true
    }

    override fun onDraw(canvas: Canvas) {
        // Left alone it fades, so the game shows through; a touch brings it back.
        val idle = SystemClock.uptimeMillis() - lastTouch
        val fade = when {
            editing || touch.touched || idle < FADE_AFTER -> 1f
            idle < FADE_AFTER + FADE_FOR -> 1f - (1f - FADED) * (idle - FADE_AFTER) / FADE_FOR
            else -> FADED
        }
        val alpha = if (editing) 1f else strength * fade
        canvas.save()
        canvas.translate(insetLeft.toFloat(), 0f)
        canvas.scale(dp, dp)
        plan.spots.forEach { spot ->
            if (spot.hidden && !editing) return@forEach
            val stick = touch.sticks.firstOrNull { it.part == spot.part }
            painter.draw(canvas, spot, last, stick, touch.pressed(spot.part), if (spot.hidden) alpha * 0.3f else alpha)
            if (editing) painter.outline(canvas, spot, spot.part == picked)
        }
        canvas.restore()
        if (!editing && !touch.touched) {
            if (idle < FADE_AFTER) postInvalidateDelayed(FADE_AFTER - idle) else if (idle < FADE_AFTER + FADE_FOR) postInvalidateOnAnimation()
        }
    }

    private companion object {
        const val FADE_AFTER = 3_000L
        const val FADE_FOR = 600L
        const val FADED = 0.7f
    }
}
