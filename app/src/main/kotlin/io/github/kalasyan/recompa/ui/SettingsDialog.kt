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
    }
}

internal fun SettingsSkin.text(s: String) = if (uppercase) s.uppercase() else s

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
