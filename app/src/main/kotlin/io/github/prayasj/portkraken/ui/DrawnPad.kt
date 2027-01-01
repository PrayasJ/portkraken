package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** Where each button sits on the drawn controller: its middle, as parts of the picture. */
private val SPOTS = listOf(
    "LT" to Offset(0.14f, 0.07f), "LB" to Offset(0.27f, 0.17f), "RB" to Offset(0.73f, 0.17f), "RT" to Offset(0.86f, 0.07f),
    "L3" to Offset(0.24f, 0.44f), "R3" to Offset(0.63f, 0.68f),
    "\u2191" to Offset(0.35f, 0.58f), "\u2193" to Offset(0.35f, 0.83f), "\u2190" to Offset(0.28f, 0.705f), "\u2192" to Offset(0.42f, 0.705f),
    "Y" to Offset(0.77f, 0.32f), "X" to Offset(0.70f, 0.45f), "B" to Offset(0.84f, 0.45f), "A" to Offset(0.77f, 0.57f),
    "Back" to Offset(0.43f, 0.40f), "Start" to Offset(0.57f, 0.40f),
)

/** A controller drawn with its buttons; those in [lit] are pressed, and the sticks lean as [left] and [right] say. */
@Composable
internal fun DrawnPad(lit: (String) -> Boolean, left: Offset = Offset.Zero, right: Offset = Offset.Zero) {
    val p = LocalPalette.current
    BoxWithConstraints(Modifier.fillMaxWidth().widthIn(max = 560.dp).aspectRatio(1.6f)) {
        val w = maxWidth
        val h = maxHeight
        Box(
            Modifier.offset(w * 0.04f, h * 0.18f).size(w * 0.92f, h * 0.80f)
                .background(Brush.verticalGradient(listOf(p.secondary, p.surface)), RoundedCornerShape(35))
                .border(1.dp, p.accent, RoundedCornerShape(35)),
        )
        SPOTS.forEach { (name, at) ->
            val stick = name == "L3" || name == "R3"
            val size = if (stick) w * 0.13f else w * 0.082f
            val lean = if (name == "L3") left else if (name == "R3") right else Offset.Zero
            val on = lit(name)
            Box(
                Modifier.offset(w * at.x - size / 2 + w * 0.02f * lean.x, h * at.y - size / 2 + w * 0.02f * lean.y).size(size)
                    .background(if (on) p.accent else p.night, CircleShape)
                    .border(1.dp, if (on || lean.getDistance() > 0.15f) p.accentText else p.raised, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(if (name == "Back") "\u29C9" else if (name == "Start") "\u2261" else name, style = MaterialTheme.typography.labelSmall, color = if (on) p.onAccent else p.text, maxLines = 1)
            }
        }
    }
}
