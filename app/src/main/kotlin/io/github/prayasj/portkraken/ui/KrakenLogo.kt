package io.github.prayasj.portkraken.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import kotlin.math.PI
import kotlin.math.sin

/*
 * The PortKraken logo, drawn in parts on a 100 x 100 grid so each part can move by itself: a game
 * cartridge with a screen for a face (a D-pad, a round button and a plain mouth) and five arms.
 */

private const val OUTER_ARM = "M25.58,53.06 25.41,54.75 25.09,56.27 24.61,57.75 23.97,59.18 23.17,60.56 22.15,61.93 21.24,62.86 20.19,63.67 1" +
    "9.2,64.25 18.12,64.71 17,65.05 15.74,65.27 14.47,65.19 13.89,65.01 13.24,64.7 12.64,64.27 12.11,63.74 11.67,63" +
    ".11 11.38,62.51 11.17,61.86 11.05,61.06 11.07,60.25 11.2,59.5 11.49,58.98 11.98,58.62 12.56,58.46 13.16,58.51 " +
    "13.73,58.78 14.18,59.21 14.46,59.73 14.58,60.39A2,2 0 0 0 18.58,60.4L18.6,59.76 18.52,58.86 18.09,57.42 17.75," +
    "56.74 17.24,55.98 16.14,54.89 14.81,54.09 13.92,53.77 13.15,53.6 11.55,53.55 9.98,53.88 8.79,54.41 7.6,55.27 6" +
    ".61,56.38 5.88,57.65 5.3,59.48 5.05,61.28 5.11,63.1 5.48,64.91 5.82,65.91 6.39,67.12 7.1,68.25 7.77,69.1 8.72," +
    "70.06 9.57,70.75 10.71,71.5 11.7,72 12.73,72.4 13.79,72.7 14.88,72.9 16,72.99 17.68,72.97 19.11,72.83 20.51,72" +
    ".58 21.89,72.22 24.24,71.33 25.53,70.67 26.77,69.91 27.94,69.05 29.05,68.11 31.11,65.94 32.89,63.53 34.38,60.9" +
    " 35.55,58.09 36.42,54.94Z"

private const val INNER_ARM = "M38.25,53.97 38.43,59.9 38.28,65.54 37.75,71.74 37.32,75.04 37,76.49 36.36,77.99 35.42,79.36 34.22,80.52 33.38" +
    ",81.12 32.86,81.35 31.98,81.5 31.14,81.37 30.35,80.98 29.69,80.35 29.4,79.89 29.17,79.31 29.05,78.74 29.14,78." +
    "39 29.47,78.07 29.95,77.99 30.39,78.16 30.7,78.54A1.8,1.8 0 0 0 33.94,76.97L33.63,76.34 33.24,75.77 32.77,75.2" +
    "7 32.23,74.84 31.62,74.49 30.97,74.23 30.29,74.07 29.58,74.01 28.88,74.05 28.18,74.2 27.5,74.45 26.87,74.79 26" +
    ".29,75.22 25.78,75.74 25.05,76.86 24.64,78.15 24.58,79.5 24.78,80.89 25.3,82.37 26.12,83.73 27.05,84.78 28.16," +
    "85.65 29.41,86.32 30.96,86.81 32.6,86.97 34.25,86.81 35.79,86.34 37.8,85.28 39.54,83.97 41.08,82.42 42.37,80.6" +
    "4 43.39,78.67 43.99,76.96 44.86,73.62 45.72,69.76 46.44,65.86 47.02,61.93 47.43,58.28 47.75,54.03Z"

private const val BODY = "M32 8 H68 A8 8 0 0 1 76 16 V23 H73 A1.5 1.5 0 0 0 71.5 24.5 V30.5 A1.5 1.5 0 0 0 73 32 H76 V60 H24 V32 H27 A1." +
    "5 1.5 0 0 0 28.5 30.5 V24.5 A1.5 1.5 0 0 0 27 23 H24 V16 A8 8 0 0 1 32 8Z"

private val OuterArm: Path by lazy { PathParser().parsePathString(OUTER_ARM).toPath() }
private val InnerArm: Path by lazy { PathParser().parsePathString(INNER_ARM).toPath() }
private val Body: Path by lazy { PathParser().parsePathString(BODY).toPath() }

/** Where every part of the kraken is at one moment. The defaults are the logo at rest. */
internal class KrakenPose(
    val dy: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val outerTurn: Float = 0f,
    val outerScale: Float = 1f,
    val innerTurn: Float = 0f,
    val innerScale: Float = 1f,
    val middle: Float = 1f,
    /** The screen opening like an old television, and the white flash as it does. */
    val screenX: Float = 1f,
    val screenY: Float = 1f,
    val flash: Float = 0f,
    val lookX: Float = 0f,
    val blink: Float = 1f,
    val plus: Float = 1f,
    val plusTurn: Float = 0f,
    val button: Float = 1f,
    val mouth: Float = 1f,
    /** A line moving over the screen while it reads files, from -1 to 1. */
    val scan: Float? = null,
    /** Only one arm waves: feeling around for a signal. */
    val oneArm: Boolean = false,
    /** The face is off for a moment. */
    val face: Float = 1f,
)

private fun DrawScope.kraken(pose: KrakenPose, body: Color, face: Color, screen: Color, scanColor: Color) {
    val unit = minOf(size.width, size.height) / 100f
    withTransform({
        translate((size.width - 100 * unit) / 2, (size.height - 100 * unit) / 2)
        scale(unit, unit, Offset.Zero)
        translate(0f, pose.dy)
        scale(pose.scaleX, pose.scaleY, Offset(50f, 88f))
    }) {
        withTransform({ scale(1f, pose.middle, Offset(50f, 57f)) }) {
            drawLine(body, Offset(50f, 56f), Offset(50f, 84f), 8f, StrokeCap.Round)
        }
        fun arms(turn: Float, inner: Float) {
            withTransform({ rotate(turn, Offset(31f, 56f)); scale(pose.outerScale, pose.outerScale, Offset(31f, 56f)) }) { drawPath(OuterArm, body) }
            withTransform({ rotate(inner, Offset(43f, 56f)); scale(pose.innerScale, pose.innerScale, Offset(43f, 56f)) }) { drawPath(InnerArm, body) }
        }
        arms(pose.outerTurn, pose.innerTurn)
        scale(-1f, 1f, Offset(50f, 50f)) { if (pose.oneArm) arms(0f, 0f) else arms(pose.outerTurn, pose.innerTurn) }
        drawPath(Body, body)
        withTransform({ scale(pose.screenX, pose.screenY, Offset(50f, 34.5f)) }) {
            drawRoundRect(screen, Offset(32f, 19f), Size(36f, 31f), CornerRadius(8f))
            if (pose.flash > 0f) drawRoundRect(Color.White, Offset(32f, 19f), Size(36f, 31f), CornerRadius(8f), alpha = pose.flash)
        }
        if (pose.face <= 0f) return@withTransform
        withTransform({ translate(pose.lookX, 0f) }) {
            withTransform({ rotate(pose.plusTurn, Offset(41f, 31.5f)); scale(pose.plus, pose.plus * pose.blink, Offset(41f, 31.5f)) }) {
                drawLine(face, Offset(41f, 26.8f), Offset(41f, 36.2f), 4.2f, StrokeCap.Round, alpha = pose.face)
                drawLine(face, Offset(36.3f, 31.5f), Offset(45.7f, 31.5f), 4.2f, StrokeCap.Round, alpha = pose.face)
            }
            withTransform({ scale(pose.button, pose.button * pose.blink, Offset(59f, 31.5f)) }) {
                drawCircle(face, 5.2f, Offset(59f, 31.5f), alpha = pose.face)
            }
            if (pose.mouth > 0f) withTransform({ scale(pose.mouth, 1f, Offset(50f, 43f)) }) {
                drawLine(face, Offset(45.5f, 43f), Offset(54.5f, 43f), 3.4f, StrokeCap.Round, alpha = pose.face)
            }
        }
        pose.scan?.let { drawRoundRect(scanColor, Offset(34f, 33.5f + it * 12f), Size(32f, 2f), CornerRadius(1f)) }
    }
}

/** The kraken in the pose [pose] gives at each frame. [screen] is the colour behind it. */
@Composable
internal fun Kraken(
    size: Dp,
    body: Color,
    screen: Color,
    modifier: Modifier = Modifier,
    scan: Color = body,
    pose: () -> KrakenPose = { Rest },
) {
    Canvas(modifier.size(size)) { kraken(pose(), body, body, screen, scan) }
}

private val Rest = KrakenPose()

/** Whether things may move: Android's "remove animations" turns everything into still pictures. */
internal fun animationsOn(): Boolean = ValueAnimator.areAnimatorsEnabled()

/**
 * Seconds since this appeared, on every frame. A picture that only decorates stays at 0 when the
 * device has animations off (battery saver turns them off too); a loader ([waiting]) always
 * moves, or it would look as if the app had hung.
 */
@Composable
internal fun rememberClock(running: Boolean = true, waiting: Boolean = true): State<Float> {
    val moving = remember { waiting || animationsOn() }
    val clock = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(running, moving) {
        if (!running || !moving) return@LaunchedEffect
        val start = withFrameNanos { it } - (clock.floatValue * 1e9f).toLong()
        while (true) withFrameNanos { clock.floatValue = (it - start) / 1e9f }
    }
    return clock
}

private val Smooth: Easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)

/** The value at [t] of a line of keyframes (time to value), each stretch eased by [easing]. */
internal fun keys(t: Float, vararg frames: Pair<Float, Float>, easing: Easing = Smooth): Float {
    if (t <= frames.first().first) return frames.first().second
    for (i in 1 until frames.size) {
        val (end, to) = frames[i]
        if (t <= end) {
            val (start, from) = frames[i - 1]
            return from + (to - from) * easing.transform((t - start) / (end - start))
        }
    }
    return frames.last().second
}

/** From -1 to 1 and back, once every [period] seconds. */
private fun wave(t: Float, period: Float, shift: Float = 0f) = sin((t / period + shift) * 2 * PI).toFloat()

private fun blinkAt(t: Float): Float = keys(t % 4.8f, 2.88f to 1f, 3.02f to 0.2f, 3.17f to 1f)

/** Swimming in place, for waits with no known end. */
internal fun swimming(t: Float) = KrakenPose(
    dy = -1f - 5f * wave(t, 2.4f),
    outerTurn = 4f + 11f * wave(t, 2.4f),
    innerTurn = 5.5f - 4.5f * wave(t, 2.4f),
    middle = 1.01f + 0.11f * wave(t, 2.4f),
    blink = blinkAt(t),
)

/** Reading files: a line runs over its screen and it looks from side to side. */
internal fun reading(t: Float) = KrakenPose(
    dy = -1f - 3f * wave(t, 2.4f),
    lookX = 3f * wave(t, 2.4f, 0.25f),
    scan = wave(t, 2.4f),
    blink = blinkAt(t),
)

/** No connection: one arm feels around for a signal and the screen flickers. */
internal fun searching(t: Float): KrakenPose {
    val c = t % 4f
    return KrakenPose(
        outerTurn = keys(c, 0f to 0f, 1f to 26f, 1.6f to 14f, 2.2f to 26f, 3f to 0f),
        oneArm = true,
        face = keys(c, 2.32f to 1f, 2.4f to 0f, 2.56f to 1f, 2.6f to 1f, 2.68f to 0f, 2.8f to 1f),
    )
}

/** How long the opening animation takes, in seconds. */
internal const val SPLASH_SECONDS = 2.5f

private val Fall: Easing = CubicBezierEasing(0.5f, 0f, 0.9f, 0.6f)

/**
 * The opening: it drops in, squashes, its arms unroll, the screen switches on and the face appears.
 * [t] in seconds since it began.
 */
internal fun landing(t: Float): KrakenPose {
    val falling = t < 0.4f
    return KrakenPose(
        dy = if (falling) -150f * (1 - Fall.transform(t / 0.4f)) else keys(t, 0.4f to 0f, 0.65f to -5f, 0.9f to 0f),
        scaleX = if (falling) 1f else keys(t, 0.4f to 1.12f, 0.65f to 0.95f, 0.9f to 1.03f, 1.1f to 1f),
        scaleY = if (falling) 1f else keys(t, 0.4f to 0.82f, 0.65f to 1.07f, 0.9f to 0.97f, 1.1f to 1f),
        outerTurn = keys(t, 0.45f to 38f, 0.85f to -12f, 1.1f to 5f, 1.3f to 0f, 2.05f to 0f, 2.35f to 9f, 2.7f to -5f, 3f to 0f),
        outerScale = keys(t, 0.45f to 0.12f, 0.85f to 1.1f, 1.1f to 0.98f, 1.3f to 1f),
        innerTurn = keys(t, 0.55f to -20f, 0.95f to 9f, 1.2f to -4f, 1.4f to 0f, 2.1f to 0f, 2.45f to 9f, 2.8f to 0f),
        innerScale = keys(t, 0.55f to 0.12f, 0.95f to 1.12f, 1.2f to 0.98f, 1.4f to 1f),
        middle = keys(t, 0.5f to 0.1f, 0.9f to 1.15f, 1.15f to 1f),
        screenX = keys(t, 1.2f to 0.7f, 1.35f to 1.02f, 1.55f to 1f),
        screenY = keys(t, 1.2f to 0f, 1.35f to 0.08f, 1.55f to 1.06f, 1.7f to 1f),
        flash = keys(t, 1.25f to 0f, 1.35f to 1f, 1.55f to 0.9f, 1.85f to 0f),
        plus = keys(t, 1.7f to 0f, 1.9f to 1.35f, 2.05f to 1f),
        plusTurn = keys(t, 1.7f to -90f, 1.9f to 10f, 2.05f to 0f),
        button = keys(t, 1.8f to 0f, 2f to 1.35f, 2.15f to 1f),
        mouth = keys(t, 2f to 0f, 2.2f to 1.2f, 2.3f to 1f),
    )
}
