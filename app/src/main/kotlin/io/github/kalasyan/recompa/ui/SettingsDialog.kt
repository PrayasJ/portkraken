package io.github.kalasyan.recompa.ui

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.material3.Icon
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import android.net.Uri
import io.github.kalasyan.recompa.data.ThemeChoice
import io.github.kalasyan.recompa.ui.theme.paletteOf
import io.github.kalasyan.recompa.ui.theme.StylePalette
import io.github.kalasyan.recompa.ui.theme.LocalPalette
import io.github.kalasyan.recompa.ui.theme.Ink
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import io.github.kalasyan.recompa.R
import io.github.kalasyan.recompa.RecompaApplication
import io.github.kalasyan.recompa.data.AppStyle
import io.github.kalasyan.recompa.core.catalog.PortSort
import io.github.kalasyan.recompa.data.StorageChoice
import io.github.kalasyan.recompa.data.WhatsNew
import io.github.kalasyan.recompa.ui.theme.Accent
import io.github.kalasyan.recompa.ui.theme.LocalAppStyle
import io.github.kalasyan.recompa.ui.theme.Night
import io.github.kalasyan.recompa.ui.theme.Playfair
import io.github.kalasyan.recompa.ui.theme.PressStart
import io.github.kalasyan.recompa.ui.theme.Rajdhani
import io.github.kalasyan.recompa.ui.theme.SpaceGrotesk

/**
 * How the settings look in one style. Rows and options take focus themselves and draw their
 * focus in their own shape, so the highlight always matches what it surrounds.
 */
internal class SettingsSkin(
    val shape: Shape,
    val title: TextStyle,
    val label: TextStyle,
    val help: TextStyle,
    val accent: Color,
    /** Background of each row; transparent for list-like styles. */
    val row: Color,
    val rowFocused: Color,
    val focusBorder: Color,
    val option: Color,
    val optionText: Color,
    val optionSelected: Color,
    val optionSelectedText: Color,
    /** Values on one line, changed with Left/Right (List, Arcade); otherwise options are laid out. */
    val inline: Boolean,
    val uppercase: Boolean = false,
    val marker: String? = null,
    val divider: Color? = null,
    val switch: @Composable (Boolean) -> Unit,
)

@Composable
internal fun skinFor(style: AppStyle): SettingsSkin {
    val type = MaterialTheme.typography
    val accent = Accent
    val night = Night
    return when (style) {
        AppStyle.CONSOLE -> {
            val p = LocalPalette.current
            SettingsSkin(
                shape = ChipShape,
                title = type.headlineMedium.copy(color = p.text),
                label = type.titleMedium.copy(color = p.text), help = type.bodyMedium.copy(color = p.muted),
                accent = p.accent,
                row = p.surface, rowFocused = p.surface, focusBorder = p.ink,
                option = p.raised, optionText = p.text,
                optionSelected = p.accent, optionSelectedText = p.onAccent,
                inline = false,
                switch = { KrakenSwitch(it) },
            )
        }
        AppStyle.PANORAMA -> SettingsSkin(
            shape = RoundedCornerShape(50),
            title = type.headlineMedium.copy(fontWeight = FontWeight.Bold, color = Color.White),
            label = type.titleMedium.copy(fontWeight = FontWeight.SemiBold), help = type.bodySmall.copy(color = Color.White.copy(alpha = 0.6f)),
            accent = Color.White,
            row = Color.Transparent, rowFocused = Color.White.copy(alpha = 0.12f), focusBorder = Color.White,
            option = Color.White.copy(alpha = 0.1f), optionText = Color.White,
            optionSelected = Color.White, optionSelectedText = night,
            inline = false,
            divider = Color.White.copy(alpha = 0.08f),
            switch = { PillSwitch(it, on = Color.White, knobOn = night) },
        )
        AppStyle.GALLERY -> SettingsSkin(
            shape = RoundedCornerShape(6.dp),
            title = type.headlineMedium.copy(fontWeight = FontWeight.SemiBold, color = Color.White),
            label = type.titleMedium.copy(fontWeight = FontWeight.SemiBold, color = Color.White),
            help = type.bodySmall.copy(color = Color.White.copy(alpha = 0.6f)),
            accent = accent,
            row = Color.White.copy(alpha = 0.06f), rowFocused = Color.White.copy(alpha = 0.14f), focusBorder = Color.White,
            option = Color.White.copy(alpha = 0.08f), optionText = Color.White,
            optionSelected = accent, optionSelectedText = night,
            inline = false,
            switch = { BlockSwitch(it, on = accent) },
        )
        AppStyle.SIMPLE -> SettingsSkin(
            shape = RoundedCornerShape(10.dp),
            title = type.headlineSmall.copy(fontWeight = FontWeight.Bold, color = Color.White),
            label = type.titleSmall, help = type.bodySmall.copy(color = Color.White.copy(alpha = 0.6f)),
            accent = accent,
            row = Color.White.copy(alpha = 0.05f), rowFocused = Color.White.copy(alpha = 0.1f), focusBorder = accent,
            option = Color.White.copy(alpha = 0.08f), optionText = Color.White,
            optionSelected = accent, optionSelectedText = night,
            inline = false,
            divider = Color.White.copy(alpha = 0.14f),
            switch = { PillSwitch(it, on = accent, knobOn = Color.White) },
        )
        AppStyle.CLASSIC -> SettingsSkin(
            shape = RoundedCornerShape(14.dp),
            title = type.headlineSmall.copy(color = accent),
            label = type.titleSmall, help = type.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
            accent = accent,
            row = Color.White.copy(alpha = 0.04f), rowFocused = Color.White.copy(alpha = 0.1f), focusBorder = Color.White,
            option = Color.White.copy(alpha = 0.08f), optionText = Color.White,
            optionSelected = accent, optionSelectedText = night,
            inline = false,
            switch = { PillSwitch(it, on = accent, knobOn = night) },
        )
        AppStyle.SHELVES -> SettingsSkin(
            shape = RoundedCornerShape(8.dp),
            title = type.headlineMedium.copy(fontWeight = FontWeight.Black, color = Color.White),
            label = type.titleMedium.copy(fontWeight = FontWeight.Bold), help = type.bodySmall.copy(color = Color.White.copy(alpha = 0.6f)),
            accent = accent,
            row = Color.Transparent, rowFocused = Color.White.copy(alpha = 0.12f), focusBorder = Color.White,
            option = Color.White.copy(alpha = 0.12f), optionText = Color.White,
            optionSelected = Color.White, optionSelectedText = Color.Black,
            inline = false,
            divider = Color.White.copy(alpha = 0.08f),
            switch = { PillSwitch(it, on = accent, knobOn = Color.White) },
        )
        AppStyle.LIST -> SettingsSkin(
            shape = RectangleShape,
            title = TextStyle(fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 22.sp, letterSpacing = 3.sp, color = Color.White),
            label = TextStyle(fontFamily = Rajdhani, fontWeight = FontWeight.Medium, fontSize = 18.sp, color = Color.White),
            help = TextStyle(fontFamily = Rajdhani, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
            accent = accent,
            row = Color.Transparent, rowFocused = accent.copy(alpha = 0.22f), focusBorder = Color.Transparent,
            option = Color.Transparent, optionText = Color.White,
            optionSelected = Color.Transparent, optionSelectedText = accent,
            inline = true,
            marker = "",
            switch = { TextSwitch(it, on = accent, style = TextStyle(fontFamily = Rajdhani, fontWeight = FontWeight.Bold, fontSize = 17.sp)) },
        )
        AppStyle.ARCADE -> {
            val pixel = TextStyle(fontFamily = PressStart, fontSize = 11.sp, lineHeight = 16.sp, color = Color.White)
            SettingsSkin(
                shape = RectangleShape,
                title = pixel.copy(fontSize = 20.sp, lineHeight = 26.sp, color = Color(0xFFFFE14D), shadow = Shadow(Color(0xFFFF2D95), Offset(5f, 5f), 0f)),
                label = pixel,
                help = TextStyle(fontSize = 13.sp, color = Color(0xFFB9A6E0)),
                accent = accent,
                row = Color.Transparent, rowFocused = Color(0xFF00FFF0).copy(alpha = 0.14f), focusBorder = Color.Transparent,
                option = Color.Transparent, optionText = Color.White,
                optionSelected = Color.Transparent, optionSelectedText = Color(0xFFFFE14D),
                inline = true, uppercase = true, marker = "▶",
                switch = { TextSwitch(it, on = Color(0xFF00FFF0), off = Color(0xFFFF2D95), style = pixel) },
            )
        }
        AppStyle.MOSAIC -> SettingsSkin(
            shape = RectangleShape,
            title = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 34.sp, color = Color.White),
            label = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White),
            help = TextStyle(fontFamily = SpaceGrotesk, fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f)),
            accent = accent,
            row = Color(0xFF2B2E38), rowFocused = Color(0xFF353946), focusBorder = Color.White,
            option = Color(0xFF1D1F26), optionText = Color.White,
            optionSelected = Color(0xFF5865F2), optionSelectedText = Color.White,
            inline = false,
            switch = { BlockSwitch(it, on = Color(0xFF3DDC97)) },
        )
        AppStyle.SHOWCASE -> SettingsSkin(
            shape = RoundedCornerShape(50),
            title = TextStyle(fontFamily = Playfair, fontWeight = FontWeight.Bold, fontSize = 30.sp, color = Color.White),
            label = TextStyle(fontFamily = Playfair, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White),
            help = type.bodySmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant, fontStyle = FontStyle.Italic),
            accent = accent,
            row = Color.Transparent, rowFocused = Color.White.copy(alpha = 0.06f), focusBorder = accent,
            option = Color.Transparent, optionText = Color.White.copy(alpha = 0.75f),
            optionSelected = Color.White, optionSelectedText = Color.Black,
            inline = false,
            divider = Color.White.copy(alpha = 0.1f),
            switch = { PillSwitch(it, on = Color.Transparent, knobOn = accent, outline = accent) },
        )
    }
}

internal fun SettingsSkin.text(s: String) = if (uppercase) s.uppercase() else s

@Composable
private fun PillSwitch(checked: Boolean, on: Color, knobOn: Color, outline: Color? = null) {
    val knob by animateDpAsState(if (checked) 20.dp else 0.dp, label = "switch")
    Box(
        Modifier
            .size(width = 44.dp, height = 24.dp)
            .clip(CircleShape)
            .background(if (checked) on else Ink.copy(alpha = 0.15f))
            .then(if (outline != null) Modifier.border(1.5.dp, if (checked) outline else Ink.copy(alpha = 0.3f), CircleShape) else Modifier)
            .padding(3.dp),
    ) {
        Box(Modifier.offset(x = knob).size(18.dp).clip(CircleShape).background(if (checked) knobOn else Ink.copy(alpha = 0.7f)))
    }
}

@Composable
private fun BlockSwitch(checked: Boolean, on: Color) {
    Row {
        Text(
            stringResource(R.string.settings_off).uppercase(),
            style = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 12.sp),
            color = if (checked) Color.White.copy(alpha = 0.4f) else Color.White,
            modifier = Modifier.background(if (checked) Color(0xFF1D1F26) else Color(0xFFFF5A5F)).padding(horizontal = 10.dp, vertical = 6.dp),
        )
        Text(
            stringResource(R.string.settings_on).uppercase(),
            style = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 12.sp),
            color = if (checked) Color(0xFF00331C) else Color.White.copy(alpha = 0.4f),
            modifier = Modifier.background(if (checked) on else Color(0xFF1D1F26)).padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun TextSwitch(checked: Boolean, on: Color, style: TextStyle, off: Color = Color.White.copy(alpha = 0.45f)) {
    Text(
        stringResource(if (checked) R.string.settings_on else R.string.settings_off).uppercase(),
        style = style,
        color = if (checked) on else off,
    )
}

/** Close hint for the styles without a close button: B or Back. */
@Composable
internal fun BackHint(color: Color = Ink) = ButtonHint("B", stringResource(R.string.dismiss), color)

@Composable
internal fun CloseButton(skin: SettingsSkin, onDismiss: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Text(
        stringResource(R.string.dismiss),
        style = skin.label.copy(fontSize = skin.help.fontSize * 1.15f, color = if (focused) skin.optionSelectedText else Ink),
        modifier = Modifier
            .clip(skin.shape)
            .background(if (focused) skin.optionSelected else skin.option)
            .clickable(interactionSource = interaction, indication = null, onClick = onDismiss)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun Scrim(content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).windowInsetsPadding(WindowInsets.safeDrawing), content = content)
}

/** Classic: a rounded card in the middle of the screen. */
@Composable
internal fun ClassicSettings(
    skin: SettingsSkin,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.settings_title),
    scroll: ScrollState = rememberScrollState(),
    /** False for the release notes windows, which borrow these frames. */
    rows: @Composable ColumnScope.() -> Unit,
) {
    Scrim {
        Column(
            Modifier
                .align(Alignment.Center)
                .padding(16.dp)
                .widthIn(max = 680.dp)
                .fillMaxHeight()
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = skin.title, modifier = Modifier.weight(1f))
                CloseButton(skin, onDismiss)
            }
            Spacer(Modifier.height(12.dp))
            Spacer(Modifier.height(12.dp))
            Column(Modifier.verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp), content = rows)
        }
    }
}

/** Shelves: a full-height sheet sliding in from the right, like a console's quick menu. */
@Composable
internal fun ShelvesSettings(
    skin: SettingsSkin,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.settings_title),
    scroll: ScrollState = rememberScrollState(),
    /** False for the release notes windows, which borrow these frames. */
    rows: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.horizontalGradient(0f to Color.Black.copy(alpha = 0.3f), 0.5f to Color.Black.copy(alpha = 0.75f))),
    ) {
        Column(
            Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                // The whole screen, as the other styles: a side sheet was cramped.
                .fillMaxWidth()
                .background(Night.copy(alpha = 0.97f))
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 28.dp, vertical = 20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = skin.title, modifier = Modifier.weight(1f))
                CloseButton(skin, onDismiss)
            }
            Spacer(Modifier.height(12.dp))
            Spacer(Modifier.height(12.dp))
            Column(Modifier.verticalScroll(scroll), content = rows)
        }
    }
}

/** List: a frontend's options menu, full screen, with the focused line's help at the bottom. */
@Composable
internal fun ListSettings(
    skin: SettingsSkin,
    help: String?,
    title: String = stringResource(R.string.settings_title),
    hints: List<Pair<String, String>> = listOf(
        "◀ ▶" to stringResource(R.string.settings_hint_change),
        "A" to stringResource(R.string.settings_hint_select),
    ),
    scroll: ScrollState = rememberScrollState(),
    /** False for the release notes windows, which borrow these frames. */
    rows: @Composable ColumnScope.() -> Unit,
) {
    val night = Night
    Column(Modifier.fillMaxSize().background(night).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Text(
            title.uppercase(),
            style = skin.title,
            modifier = Modifier.padding(start = 24.dp, top = 18.dp, bottom = 10.dp),
        )
        Column(Modifier.weight(1f).widthIn(max = 760.dp).verticalScroll(scroll), content = rows)
        Column(
            Modifier
                .fillMaxWidth()
                .background(Color(red = night.red * 0.7f, green = night.green * 0.7f, blue = night.blue * 0.7f))
                .padding(horizontal = 24.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(help ?: " ", style = skin.help, maxLines = 3, minLines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                hints.forEach { (button, label) -> ButtonHint(button, label) }
                BackHint()
            }
        }
    }
}

/** Arcade: an "options" screen in a neon frame over the synthwave floor. */
@Composable
internal fun ArcadeSettings(
    skin: SettingsSkin,
    help: String?,
    title: String = stringResource(R.string.settings_title),
    hints: List<Pair<String, String>> = listOf(
        "◀ ▶" to stringResource(R.string.settings_hint_change),
        "A" to stringResource(R.string.settings_hint_select),
    ),
    scroll: ScrollState = rememberScrollState(),
    /** False for the release notes windows, which borrow these frames. */
    rows: @Composable ColumnScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color(0xFF07010F))) {
        SynthwaveBackground(Modifier.matchParentSize())
        Column(
            Modifier
                .align(Alignment.Center)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(16.dp)
                .widthIn(max = 760.dp)
                .fillMaxHeight()
                .border(3.dp, Color(0xFFFF2D95))
                .padding(3.dp)
                .border(3.dp, Color(0xFF00FFF0))
                .background(Color(0xFF07010F).copy(alpha = 0.9f))
                .padding(18.dp),
        ) {
            Text(
                title.uppercase(),
                style = skin.title,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 14.dp),
            )
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f).verticalScroll(scroll), content = rows)
            Text(help ?: " ", style = skin.help, maxLines = 3, minLines = 2, modifier = Modifier.padding(top = 8.dp))
            Text(
                (hints + ("B" to stringResource(R.string.dismiss)))
                    .joinToString("   ") { (button, label) -> "${button.replace(" ", "")} $label" }
                    .uppercase(),
                style = skin.label.copy(fontSize = 8.sp),
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp),
            )
        }
    }
}

/** Mosaic: the title in large type on the left, every setting a flat tile on the right. */
@Composable
internal fun MosaicSettings(
    skin: SettingsSkin,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.settings_title),
    scroll: ScrollState = rememberScrollState(),
    /** False for the release notes windows, which borrow these frames. */
    rows: @Composable ColumnScope.() -> Unit,
) {
    if (isPortrait()) {
        // Portrait: the big title and Close on top, the tiles below with the whole width.
        Column(Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp)) {
            Text(
                stringResource(R.string.app_name).uppercase(),
                style = skin.label.copy(fontSize = 12.sp, letterSpacing = 4.sp, color = skin.accent),
                modifier = Modifier.padding(top = 18.dp, start = 6.dp),
            )
            Row(Modifier.padding(top = 8.dp, bottom = 14.dp, start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = skin.title, modifier = Modifier.weight(1f))
                CloseButton(skin, onDismiss)
            }
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier.weight(1f).verticalScroll(scroll).padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = rows,
            )
        }
        return
    }
    Row(Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.width(200.dp).fillMaxHeight().padding(start = 22.dp, top = 18.dp)) {
            Text(
                stringResource(R.string.app_name).uppercase(),
                style = skin.label.copy(fontSize = 12.sp, letterSpacing = 4.sp, color = skin.accent),
            )
            Spacer(Modifier.height(12.dp))
            Text(title, style = skin.title)
            Spacer(Modifier.weight(1f))
            Box(Modifier.padding(bottom = 18.dp)) { CloseButton(skin, onDismiss) }
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(top = 18.dp, end = 20.dp, bottom = 18.dp)) {
            Spacer(Modifier.height(10.dp))
            Column(Modifier.weight(1f).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(8.dp), content = rows)
        }
    }
}

/** Showcase: an elegant card with serif headings and hairlines between settings. */
@Composable
internal fun ShowcaseSettings(
    skin: SettingsSkin,
    onDismiss: () -> Unit,
    title: String = stringResource(R.string.settings_title),
    scroll: ScrollState = rememberScrollState(),
    /** False for the release notes windows, which borrow these frames. */
    rows: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.radialGradient(listOf(Color(0xFF2C2F3A).copy(alpha = 0.97f), Night.copy(alpha = 0.97f)), radius = 1400f))
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = 640.dp).fillMaxHeight().padding(horizontal = 16.dp, vertical = 18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = skin.title, modifier = Modifier.weight(1f))
                CloseButton(skin, onDismiss)
            }
            HorizontalDivider(Modifier.padding(top = 10.dp), color = skin.accent.copy(alpha = 0.5f))
            Spacer(Modifier.height(12.dp))
            Spacer(Modifier.height(8.dp))
            Column(Modifier.verticalScroll(scroll), content = rows)
        }
    }
}


/**
 * Asks once for the permission to show notifications (Android 13+), so the background check
 * can say when ports have updates. Waits until the welcome dialog has been seen.
 */
@Composable
fun NotificationPermissionRequest() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
    val context = LocalContext.current
    val prefs = rememberUserPrefs()
    val notifyUpdates by prefs.updateNotifications.collectAsStateWithLifecycle()
    val notifyNew by prefs.newPortsNotifications.collectAsStateWithLifecycle()
    val notify = notifyUpdates || notifyNew
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val ready = remember { welcomeSeen(context) }
    LaunchedEffect(notify, ready) {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (notify && ready && !granted && !prefs.askedNotificationPermission) {
            prefs.askedNotificationPermission = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
