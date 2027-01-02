package app.amphora.sdk.pad

import android.content.Context
import android.graphics.Color
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import app.amphora.sdk.R
import app.amphora.sdk.internal.session.PadPainter
import app.amphora.sdk.internal.session.PadPart
import app.amphora.sdk.internal.session.PadReport
import app.amphora.sdk.internal.session.PadSpot
import java.io.File
import java.io.IOException

/** How the on-screen controller looks. Colors are ARGB with their full strength; the opacity setting comes on top. */
internal class PadLook(
    val fill: Int,
    val edge: Int,
    val text: Int,
    val accent: Int,
    /** Y, X, B and A. */
    val letters: IntArray,
    val width: Float = 1.4f,
    /** The four buttons are filled with their color. */
    val solid: Boolean = false,
    /** Triangle, square, circle and cross in place of the letters. */
    val shapes: Boolean = false,
    val glow: Boolean = false,
    /** A dark line around light ones, for a theme with nothing behind them. */
    val shadow: Boolean = false,
)

private val Usual = intArrayOf(0xFFF5B841.toInt(), 0xFF7FA6FF.toInt(), 0xFFFF6464.toInt(), 0xFF3DD9AC.toInt())

/** The looks to choose from; the choice is for every game. */
public enum class PadTheme(public val key: String, @StringRes public val label: Int, internal val look: PadLook) {
    Kraken("kraken", R.string.amphora_pad_theme_kraken, PadLook(0x8C0C0A12.toInt(), 0x80F4F0FF.toInt(), Color.WHITE, 0xFF7A55E6.toInt(), Usual)),
    Clear("clear", R.string.amphora_pad_theme_clear, PadLook(0x00000000, 0xF2FFFFFF.toInt(), Color.WHITE, 0xFF7A55E6.toInt(), IntArray(4) { Color.WHITE }, width = 2f, shadow = true)),
    Arcade("arcade", R.string.amphora_pad_theme_arcade, PadLook(0xCC1A1722.toInt(), 0x66FFFFFF, Color.WHITE, 0xFFF5B841.toInt(), Usual, solid = true)),
    Frost("frost", R.string.amphora_pad_theme_frost, PadLook(0xA6FFFFFF.toInt(), 0xE6FFFFFF.toInt(), 0xFF2E2842.toInt(), 0xFF5A3FC0.toInt(), intArrayOf(0xFF9A6200.toInt(), 0xFF2C55C4.toInt(), 0xFFC22B2B.toInt(), 0xFF0B7A5A.toInt()))),
    Neon("neon", R.string.amphora_pad_theme_neon, PadLook(0x73060410, 0xFF29E6FF.toInt(), 0xFFB8F7FF.toInt(), 0xFFFF3FC8.toInt(), intArrayOf(0xFFFFE14D.toInt(), 0xFF4DA3FF.toInt(), 0xFFFF4D8D.toInt(), 0xFF4DFFA6.toInt()), width = 1.7f, glow = true)),
    Shapes("shapes", R.string.amphora_pad_theme_shapes, PadLook(0x99101422.toInt(), 0x73FFFFFF, Color.WHITE, 0xFF5B8CFF.toInt(), intArrayOf(0xFF4FD8B0.toInt(), 0xFFF29AD0.toInt(), 0xFFFF7A7A.toInt(), 0xFF8FB4FF.toInt()), shapes = true)),
    ;

    public companion object {
        // A file of its own: the settings are written by the app and read by the game's process, and the other way round.
        private fun file(context: Context) = File(context.applicationContext.filesDir, "pad-theme")

        public fun of(key: String?): PadTheme = entries.firstOrNull { it.key == key } ?: Kraken

        public fun chosen(context: Context): PadTheme = of(
            try { file(context).takeIf(File::exists)?.readText()?.trim() } catch (_: IOException) { null },
        )

        public fun choose(context: Context, theme: PadTheme) {
            try { file(context).writeText(theme.key) } catch (_: IOException) { }
        }
    }
}

/** A theme's colors (ARGB), for a drawing of the controller outside a game. */
public class PadColors internal constructor(
    public val fill: Int,
    public val edge: Int,
    public val text: Int,
    /** Y, X, B and A. */
    public val letters: List<Int>,
    public val solid: Boolean,
    public val shapes: Boolean,
    public val glow: Boolean,
)

public val PadTheme.colors: PadColors
    get() = PadColors(look.fill, look.edge, look.text, look.letters.toList(), look.solid, look.shapes, look.glow)

/** The four buttons in a theme, drawn as a game shows them. */
@Composable
public fun PadFacePicture(theme: PadTheme, modifier: Modifier = Modifier) {
    val painter = remember(theme) { PadPainter(theme.look) }
    Canvas(modifier) {
        val unit = minOf(size.height, size.width) / 56f
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.save()
            canvas.translate((size.width - 56f * unit) / 2, (size.height - 56f * unit) / 2)
            canvas.scale(unit, unit)
            painter.draw(canvas, PadSpot(PadPart.Face, 28f, 28f, 27f, 27f, false), PadReport(), null, false, 1f)
            canvas.restore()
        }
    }
}

/** A small picture of a theme: a stick and the four buttons, one of them pressed. */
@Composable
public fun PadThemePicture(theme: PadTheme, modifier: Modifier = Modifier) {
    val painter = remember(theme) { PadPainter(theme.look) }
    Canvas(modifier) {
        val unit = minOf(size.height / 100f, size.width / 180f)
        drawIntoCanvas {
            val canvas = it.nativeCanvas
            canvas.save()
            canvas.translate((size.width - 180f * unit) / 2, (size.height - 100f * unit) / 2)
            canvas.scale(unit, unit)
            painter.draw(canvas, PadSpot(PadPart.LeftStick, 44f, 50f, 34f, 34f, false), PadReport(), null, false, 1f)
            painter.draw(canvas, PadSpot(PadPart.Face, 132f, 50f, 44f, 44f, false), PadReport(buttons = 1), null, false, 1f)
            canvas.restore()
        }
    }
}
