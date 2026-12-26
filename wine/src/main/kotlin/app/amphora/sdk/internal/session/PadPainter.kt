package app.amphora.sdk.internal.session

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import app.amphora.sdk.pad.PadLook
import kotlin.math.min

/** Draws the parts of the on-screen controller in one [look], in dp. */
internal class PadPainter(private val look: PadLook) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cross = Path()
    private val across = Path()
    private val sign = Path()
    private val dashes = DashPathEffect(floatArrayOf(6f, 5f), 0f)
    private val bold = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    fun draw(canvas: Canvas, s: PadSpot, now: PadReport, held: PadTouch.Stick?, pressed: Boolean, alpha: Float) {
        when (s.part) {
            PadPart.LeftStick, PadPart.RightStick -> stick(canvas, s, held, alpha)
            PadPart.Face -> face(canvas, s, now, alpha)
            PadPart.Dpad -> dpad(canvas, s, now, alpha)
            else -> {
                val on = pressed || s.part == PadPart.LeftTrigger && now.lt || s.part == PadPart.RightTrigger && now.rt
                key(canvas, s.x, s.y, s.halfW, s.halfH, on, look.accent, look.edge, alpha)
                val ink = if (on) Color.WHITE else look.text
                when (s.part) {
                    PadPart.View -> windows(canvas, s, ink, alpha)
                    PadPart.Menu -> lines(canvas, s, ink, alpha)
                    else -> text(canvas, s.part.label, s.x, s.y, min(s.halfW * 0.8f, s.halfH * 0.72f), ink, alpha)
                }
            }
        }
    }

    /** What a part looks like while it can be moved. */
    fun outline(canvas: Canvas, s: PadSpot, picked: Boolean) {
        line(if (picked) Color.WHITE else look.accent, if (picked) 1f else 0.8f, if (picked) 2.2f else 1.2f)
        paint.pathEffect = if (picked) null else dashes
        val w = s.halfW + 5f
        val h = s.halfH + 5f
        val r = min(w, h)
        canvas.drawRoundRect(s.x - w, s.y - h, s.x + w, s.y + h, r, r, paint)
        paint.pathEffect = null
    }

    private fun key(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, on: Boolean, color: Int, edge: Int, alpha: Float) {
        val r = min(w, h)
        fill(if (on) color else look.fill, alpha)
        canvas.drawRoundRect(x - w, y - h, x + w, y + h, r, r, paint)
        edged(if (on) color else edge, alpha) { canvas.drawRoundRect(x - w, y - h, x + w, y + h, r, r, paint) }
    }

    /** An edge with what the look puts around it: a glow, or a shadow that keeps it readable on a bright game. */
    private inline fun edged(color: Int, alpha: Float, draw: () -> Unit) {
        if (look.glow) {
            line(color, alpha * 0.16f, look.width + 7f); draw()
            line(color, alpha * 0.28f, look.width + 3f); draw()
        }
        if (look.shadow) { line(Color.BLACK, alpha * 0.4f, look.width + 2.4f); draw() }
        line(color, alpha, look.width)
        draw()
    }

    private fun stick(canvas: Canvas, s: PadSpot, held: PadTouch.Stick?, alpha: Float) {
        val x = held?.x ?: s.x
        val y = held?.y ?: s.y
        val r = s.halfW
        fill(look.fill, alpha * 0.7f)
        canvas.drawCircle(x, y, r, paint)
        edged(if (held != null) look.accent else look.edge, alpha) { canvas.drawCircle(x, y, r, paint) }
        val kx = x + (held?.let { it.nx * it.travel } ?: 0f)
        val ky = y + (held?.let { it.ny * it.travel } ?: 0f)
        fill(if (held != null) look.accent else look.edge, alpha * if (held != null) 1f else 0.55f)
        canvas.drawCircle(kx, ky, r * 0.42f, paint)
    }

    private fun face(canvas: Canvas, s: PadSpot, now: PadReport, alpha: Float) {
        val r = s.halfW * 0.365f
        val far = s.halfW - r
        for (i in 0..3) {
            val on = now.buttons and BITS[i] != 0
            val x = s.x + DX[i] * far
            val y = s.y + DY[i] * far
            val color = look.letters[i]
            // A white one says nothing by its color, so the accent shows that it is pressed.
            val lit = if (color == Color.WHITE) look.accent else color
            if (look.solid) {
                fill(color, alpha * if (on) 1f else 0.85f)
                canvas.drawCircle(x, y, if (on) r * 0.92f else r, paint)
                edged(if (on) Color.WHITE else look.edge, alpha) { canvas.drawCircle(x, y, r, paint) }
            } else key(canvas, x, y, r, r, on, lit, if (look.glow) color else look.edge, alpha)
            val ink = when {
                look.solid || on -> if (Color.luminance(if (look.solid) color else lit) > 0.3f) INK else Color.WHITE
                else -> color
            }
            if (look.shapes) shape(canvas, i, x, y, r * 0.42f, ink, alpha) else text(canvas, LETTERS[i], x, y, r * 0.8f, ink, alpha)
        }
    }

    private fun shape(canvas: Canvas, which: Int, x: Float, y: Float, u: Float, color: Int, alpha: Float) {
        line(color, alpha, 2.4f)
        when (which) {
            0 -> {
                sign.rewind()
                sign.moveTo(x, y - u * 1.1f); sign.lineTo(x + u * 1.1f, y + u * 0.8f); sign.lineTo(x - u * 1.1f, y + u * 0.8f); sign.close()
                canvas.drawPath(sign, paint)
            }
            1 -> canvas.drawRect(x - u * 0.9f, y - u * 0.9f, x + u * 0.9f, y + u * 0.9f, paint)
            2 -> canvas.drawCircle(x, y, u, paint)
            else -> {
                canvas.drawLine(x - u * 0.9f, y - u * 0.9f, x + u * 0.9f, y + u * 0.9f, paint)
                canvas.drawLine(x + u * 0.9f, y - u * 0.9f, x - u * 0.9f, y + u * 0.9f, paint)
            }
        }
    }

    private fun dpad(canvas: Canvas, s: PadSpot, now: PadReport, alpha: Float) {
        val r = s.halfW
        val arm = r * 0.36f
        val soft = r * 0.16f
        cross.rewind()
        across.rewind()
        cross.addRoundRect(s.x - arm, s.y - r, s.x + arm, s.y + r, soft, soft, Path.Direction.CW)
        across.addRoundRect(s.x - r, s.y - arm, s.x + r, s.y + arm, soft, soft, Path.Direction.CW)
        cross.op(across, Path.Op.UNION)
        fill(look.fill, alpha)
        canvas.drawPath(cross, paint)
        for (i in 0..3) {
            val dx = DX[i]
            val dy = DY[i]
            val on = dx != 0 && dx == now.hatX || dy != 0 && dy == now.hatY
            if (on) {
                canvas.save()
                canvas.clipPath(cross)
                fill(look.accent, alpha)
                val a = arm * 0.9f
                canvas.drawRect(
                    if (dx > 0) s.x + a else if (dx < 0) s.x - r else s.x - arm, if (dy > 0) s.y + a else if (dy < 0) s.y - r else s.y - arm,
                    if (dx < 0) s.x - a else if (dx > 0) s.x + r else s.x + arm, if (dy < 0) s.y - a else if (dy > 0) s.y + r else s.y + arm, paint,
                )
                canvas.restore()
            }
            val x = s.x + dx * r * 0.7f
            val y = s.y + dy * r * 0.7f
            val t = r * 0.13f
            sign.rewind()
            sign.moveTo(x + dx * t, y + dy * t)
            sign.lineTo(x - dx * t * 0.6f - dy * t * 1.2f, y - dy * t * 0.6f - dx * t * 1.2f)
            sign.lineTo(x - dx * t * 0.6f + dy * t * 1.2f, y - dy * t * 0.6f + dx * t * 1.2f)
            sign.close()
            fill(if (on) Color.WHITE else look.text, alpha * if (on) 1f else 0.8f)
            canvas.drawPath(sign, paint)
        }
        edged(look.edge, alpha) { canvas.drawPath(cross, paint) }
    }

    /** View: two windows, as on the controllers the games show. */
    private fun windows(canvas: Canvas, s: PadSpot, ink: Int, alpha: Float) {
        val u = s.halfW * 0.3f
        line(ink, alpha, 1.5f)
        canvas.drawRect(s.x - u * 1.3f, s.y - u, s.x + u * 0.5f, s.y + u * 0.4f, paint)
        canvas.drawRect(s.x - u * 0.5f, s.y - u * 0.3f, s.x + u * 1.3f, s.y + u * 1.1f, paint)
    }

    private fun lines(canvas: Canvas, s: PadSpot, ink: Int, alpha: Float) {
        val u = s.halfW * 0.4f
        line(ink, alpha, 1.7f)
        for (i in -1..1) canvas.drawLine(s.x - u, s.y + i * u * 0.75f, s.x + u, s.y + i * u * 0.75f, paint)
    }

    private fun text(canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Int, alpha: Float) {
        paint.typeface = bold
        paint.textSize = size * 1.25f
        paint.textAlign = Paint.Align.CENTER
        val base = y - (paint.ascent() + paint.descent()) / 2
        if (look.shadow) {
            line(Color.BLACK, alpha * 0.4f, 2.4f)
            canvas.drawText(text, x, base, paint)
        }
        fill(color, alpha)
        canvas.drawText(text, x, base, paint)
    }

    private fun fill(color: Int, alpha: Float) {
        paint.style = Paint.Style.FILL
        tint(color, alpha)
    }

    private fun line(color: Int, alpha: Float, width: Float) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = width
        tint(color, alpha)
    }

    private fun tint(color: Int, alpha: Float) {
        paint.color = color
        paint.alpha = (Color.alpha(color) * alpha.coerceIn(0f, 1f)).toInt()
    }

    private companion object {
        const val INK = 0xFF14101E.toInt()
        val LETTERS = arrayOf("Y", "X", "B", "A")
        val BITS = intArrayOf(SessionGamepad.BTN_Y, SessionGamepad.BTN_X, SessionGamepad.BTN_B, SessionGamepad.BTN_A)

        /** Up, left, right and down. */
        val DX = intArrayOf(0, -1, 1, 0)
        val DY = intArrayOf(-1, 0, 0, 1)
    }
}
