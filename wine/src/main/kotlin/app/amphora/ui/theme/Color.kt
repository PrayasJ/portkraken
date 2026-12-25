package app.amphora.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * Amphora's palette: graphite surfaces separated by hairlines rather than
 * shadows, one warm accent (fired clay), and status hues that stay readable
 * on the darkest surface. Dark only: the app is a tool that sits next to a
 * game, and one tuned theme beats two approximate ones.
 */
@Immutable
public data class AmphoraColors(
    /** Behind everything. */
    val canvas: Color,
    /** Panels and cards. */
    val surface: Color,
    /** Elements that sit on a panel: rows being pressed, chips, sheets. */
    val surfaceRaised: Color,
    /** Wells: code blocks, logs, inputs. */
    val surfaceSunken: Color,
    val hairline: Color,
    val hairlineStrong: Color,
    val text: Color,
    val textMuted: Color,
    val textFaint: Color,
    val accent: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val ok: Color,
    val warn: Color,
    val danger: Color,
    val info: Color,
    /** Developer-level things. */
    val dev: Color,
)

internal val DarkAmphoraColors =
    AmphoraColors(
        canvas = Color(0xFF000000),
        surface = Color(0xFF17131F),
        surfaceRaised = Color(0xFF2E2842),
        surfaceSunken = Color(0xFF0C0A12),
        hairline = Color(0x17FFFFFF),
        hairlineStrong = Color(0x26FFFFFF),
        text = Color(0xFFF4F0FF),
        textMuted = Color(0xFFA79FC0),
        textFaint = Color(0xFF857D9E),
        accent = Color(0xFF7A55E6),
        accentSoft = Color(0x337A55E6),
        onAccent = Color(0xFFFFFFFF),
        ok = Color(0xFF3DD9AC),
        warn = Color(0xFFF5B841),
        danger = Color(0xFFFF6464),
        info = Color(0xFF7FA6FF),
        dev = Color(0xFFB797F2),
    )

public val LocalAmphoraColors: androidx.compose.runtime.ProvidableCompositionLocal<AmphoraColors> =
    staticCompositionLocalOf { DarkAmphoraColors }

/** ARGB int matching [DarkAmphoraColors.canvas], for native window backgrounds during handoff. */
public const val DARK_CANVAS_ARGB: Int = 0xFF000000.toInt()
