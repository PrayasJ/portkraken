package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.amphora.sdk.pad.PadTheme
import app.amphora.sdk.pad.colors
import io.github.prayasj.portkraken.ui.theme.LocalPalette

private enum class Kind { SHOULDER, STICK, CROSS, FACE, SMALL }

/** A button of the drawn controller: its name, its middle as parts of the picture, and what it is. */
private class Spot(val name: String, val x: Float, val y: Float, val kind: Kind)

private val SPOTS = listOf(
    Spot("LT", 0.14f, 0.06f, Kind.SHOULDER), Spot("LB", 0.27f, 0.16f, Kind.SHOULDER),
    Spot("RB", 0.73f, 0.16f, Kind.SHOULDER), Spot("RT", 0.86f, 0.06f, Kind.SHOULDER),
    Spot("L3", 0.24f, 0.42f, Kind.STICK), Spot("R3", 0.63f, 0.66f, Kind.STICK),
    Spot("\u2191", 0.35f, 0.57f, Kind.CROSS), Spot("\u2193", 0.35f, 0.80f, Kind.CROSS),
    Spot("\u2190", 0.29f, 0.685f, Kind.CROSS), Spot("\u2192", 0.41f, 0.685f, Kind.CROSS),
    Spot("Y", 0.77f, 0.31f, Kind.FACE), Spot("X", 0.70f, 0.43f, Kind.FACE), Spot("B", 0.84f, 0.43f, Kind.FACE), Spot("A", 0.77f, 0.55f, Kind.FACE),
    Spot("Back", 0.43f, 0.38f, Kind.SMALL), Spot("Start", 0.57f, 0.38f, Kind.SMALL),
)

private val FACES = listOf("Y", "X", "B", "A")
private val SHAPES = listOf("\u25B3", "\u25A1", "\u25CB", "\u2715")

/**
 * A controller drawn with its buttons; those in [lit] are pressed, and the sticks lean as [left] and [right] say.
 * With a [look] it is the on-screen controller in that look, on a screen.
 */
@Composable
internal fun DrawnPad(lit: (String) -> Boolean, left: Offset = Offset.Zero, right: Offset = Offset.Zero, look: PadTheme? = null) {
    val p = LocalPalette.current
    // Kraken is the drawing's own colours.
    val colors = look?.takeIf { it != PadTheme.Kraken }?.colors
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
        BoxWithConstraints(Modifier.widthIn(max = if (isShort()) 380.dp else 560.dp).fillMaxWidth().aspectRatio(1.6f)) {
            val w = maxWidth
            val h = maxHeight
            Canvas(Modifier.size(w, h)) {
                val line = Stroke(1.dp.toPx())
                if (look != null) {
                    val corner = CornerRadius(20.dp.toPx())
                    drawRoundRect(Brush.linearGradient(listOf(lerp(p.night, p.secondary, 0.28f), p.night)), cornerRadius = corner)
                    drawRoundRect(p.accent, cornerRadius = corner, style = line)
                } else {
                    val body = shell(Rect(size.width * 0.04f, size.height * 0.18f, size.width * 0.96f, size.height * 0.98f))
                    drawPath(body, Brush.verticalGradient(listOf(p.secondary, p.surface), size.height * 0.18f, size.height * 0.98f))
                    drawPath(body, p.accent, style = line)
                }
            }
            SPOTS.forEach { spot ->
                val bw = w * when (spot.kind) { Kind.SHOULDER -> 0.13f; Kind.STICK -> 0.15f; Kind.CROSS -> 0.07f; Kind.FACE -> 0.09f; Kind.SMALL -> 0.115f }
                val bh = when (spot.kind) { Kind.SHOULDER -> bw / 2; Kind.SMALL -> w * 0.055f; else -> bw }
                val lean = if (spot.name == "L3") left else if (spot.name == "R3") right else Offset.Zero
                val on = lit(spot.name)
                val face = FACES.indexOf(spot.name)
                val round = RoundedCornerShape(if (colors?.shapes == true) 12.dp else 100.dp)
                val shape = when {
                    spot.kind == Kind.SHOULDER -> RoundedCornerShape(10.dp)
                    spot.kind == Kind.CROSS -> RoundedCornerShape(8.dp)
                    spot.kind == Kind.SMALL -> CircleShape
                    else -> round
                }
                val letter = colors?.letters?.getOrNull(face)?.let(::Color)
                val fill = when {
                    on -> p.accent
                    colors == null -> p.night
                    colors.solid && letter != null -> letter
                    else -> Color(colors.fill)
                }
                val edge = when {
                    on || lean.getDistance() > 0.15f -> p.accentText
                    colors == null -> p.accentText
                    else -> Color(colors.edge)
                }
                val ink = when {
                    on -> p.onAccent
                    colors == null -> p.text
                    letter == null -> Color(colors.text)
                    colors.solid -> if (letter.luminance() > 0.3f) Color(0xFF14101E) else Color.White
                    else -> letter
                }
                val glow = if (on) p.accent else if (colors?.glow == true) edge else null
                Box(
                    Modifier.offset(w * spot.x - bw / 2 + w * 0.02f * lean.x, h * spot.y - bh / 2 + w * 0.02f * lean.y).size(bw, bh)
                        .drawBehind {
                            if (glow == null) return@drawBehind
                            val out = 4.dp.toPx()
                            drawRoundRect(glow.copy(alpha = 0.35f), Offset(-out, -out), Size(size.width + 2 * out, size.height + 2 * out),
                                CornerRadius(if (spot.kind == Kind.SHOULDER || spot.kind == Kind.CROSS) 12.dp.toPx() else size.height / 2 + out))
                        }
                        .background(fill, shape)
                        .then(
                            // A stick has a thick collar inside its ring.
                            if (spot.kind == Kind.STICK) Modifier.border(1.5.dp, edge, shape).padding(1.5.dp).border(5.dp, p.raised, shape)
                            else Modifier.border(1.5.dp, edge, shape),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    val text = when {
                        spot.name == "L3" -> "LS"
                        spot.name == "R3" -> "RS"
                        spot.name == "Back" -> "Select"
                        face >= 0 && colors?.shapes == true -> SHAPES[face]
                        else -> spot.name
                    }
                    val size = if (spot.kind == Kind.SMALL) (w.value * 0.026f).coerceIn(8f, 11f) else (w.value * 0.028f).coerceIn(10f, 14f)
                    Text(text, style = MaterialTheme.typography.labelSmall.copy(fontSize = size.sp, lineHeight = size.sp, fontWeight = FontWeight.Bold), color = ink, maxLines = 1)
                }
            }
        }
    }
}

/** The controller's body inside [r]: wide round shoulders, and rounder still below. */
private fun shell(r: Rect): Path {
    val topX = r.width * 0.38f
    val topY = r.height * 0.45f
    val lowX = r.width * 0.30f
    val lowY = r.height * 0.55f
    return Path().apply {
        arcTo(Rect(r.left, r.top, r.left + 2 * topX, r.top + 2 * topY), 180f, 90f, true)
        arcTo(Rect(r.right - 2 * topX, r.top, r.right, r.top + 2 * topY), 270f, 90f, false)
        arcTo(Rect(r.right - 2 * lowX, r.bottom - 2 * lowY, r.right, r.bottom), 0f, 90f, false)
        arcTo(Rect(r.left, r.bottom - 2 * lowY, r.left + 2 * lowX, r.bottom), 90f, 90f, false)
        close()
    }
}
