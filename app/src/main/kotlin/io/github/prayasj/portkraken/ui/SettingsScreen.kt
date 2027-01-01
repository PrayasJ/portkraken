package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import app.amphora.sdk.pad.PadThemePicture
import app.amphora.sdk.pad.PadTheme
import io.github.prayasj.portkraken.sources.WindowsGames
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.ui.graphics.Brush
import android.content.Context
import android.content.Intent
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings
import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.library.DownloadRules
import io.github.prayasj.portkraken.data.AppStyle
import io.github.prayasj.portkraken.data.StorageChoice
import io.github.prayasj.portkraken.data.ThemeChoice
import io.github.prayasj.portkraken.data.WhatsNew
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import io.github.prayasj.portkraken.ui.theme.StylePalette
import io.github.prayasj.portkraken.ui.theme.paletteOf
import kotlinx.coroutines.delay

/** This app's code. */
private const val SOURCE_URL = "https://github.com/PrayasJ/portkraken"
private const val KOFI_URL = "https://ko-fi.com/percyx"

internal val CardShape = RoundedCornerShape(18.dp)
private val WifiIcon by lazy { lineIcon("Wifi", "M3 9.5C8 4.8 16 4.8 21 9.5M6.2 13C9.500 10 14.500 10 17.800 13M9.500 16.400C11 15.100 13 15.100 14.500 16.400M12 19.500V19.600") }
private val BoltIcon by lazy { lineIcon("Bolt", "M13 3L5.500 13.500H11.500L10.500 21L18.500 10.500H12.500Z") }
private val MoonIcon by lazy { lineIcon("Moon", "M20 14.500A8.500 8.500 0 1 1 9.500 4A7 7 0 0 0 20 14.500Z") }
private val BellIcon by lazy { lineIcon("Bell", "M6 16.500V11A6 6 0 0 1 18 11V16.500L19.500 18.500H4.500ZM10 21.500H14") }
internal val BoxIcon by lazy { lineIcon("Box", "M4 13H20V20H4ZM4 13L6.500 4H17.500L20 13M7.500 16.500H10") }
internal val CodeIcon by lazy { lineIcon("Code", "M8.500 7L3.500 12L8.500 17M15.500 7L20.500 12L15.500 17") }
private val CupIcon by lazy { lineIcon("Cup", "M4.500 9H16.500V16A3.500 3.500 0 0 1 13 19.500H8A3.500 3.500 0 0 1 4.500 16ZM16.500 10.500H18.500A2 2 0 0 1 18.500 15.500H16.500M8.500 3V6M12.500 3V6") }
internal val StarIcon by lazy { lineIcon("Star", "M12 3.500L14.600 9L20.500 9.700L16.100 13.800L17.300 19.800L12 16.800L6.700 19.800L7.900 13.800L3.500 9.700L9.400 9Z") }
private val PadIcon by lazy { lineIcon("Pad", "M7.500 7H16.500A5 5 0 0 1 21.300 11L21.500 15.500A2.500 2.500 0 0 1 17 17L15.500 15H8.500L7 17A2.500 2.500 0 0 1 2.500 15.500L2.700 11A5 5 0 0 1 7.500 7ZM8 9.500V12.500M6.500 11H9.500M15.500 10V10.100M17 12V12.100") }
private val HouseIcon by lazy { lineIcon("House", "M4 11L12 4L20 11M6 9.500V20H18V9.500M10 20V14.500H14V20") }
private val ScreensIcon by lazy { lineIcon("Screens", "M4 3.500H20V11H4ZM4 13.500H20V21H4Z") }
private val SaveIcon by lazy { lineIcon("Save", "M12 4V14.500M7.500 10.500L12 15L16.500 10.500M4.500 16V20H19.500V16") }
private val RestoreIcon by lazy { lineIcon("Restore", "M4.500 5V10H9.500M5 10A8 8 0 1 1 4.500 14.500") }
private val EraserIcon by lazy { lineIcon("Forget", "M5 7H19M9.500 7V4H14.500V7M7 7L8 20.500H16L17 7") }

/**
 * Settings on one page: each part is a panel with lines of the same make, so that names, switches and
 * arrows line up. Side by side in two columns where there is room.
 */
@Composable
fun SettingsDialog(ports: List<Port> = emptyList(), onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val p = LocalPalette.current
        // The dialog has its own window, so its own clock and battery colour.
        val view = LocalView.current
        LaunchedEffect(p.light) {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightStatusBars = p.light
                isAppearanceLightNavigationBars = p.light
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(p.night), contentAlignment = Alignment.TopCenter) {
            val narrow = maxWidth < 600.dp
            val oneColumn = maxWidth < 840.dp
            Column(
                Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState())
                    .padding(horizontal = if (narrow) 16.dp else 32.dp, vertical = 8.dp).widthIn(max = 1120.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                ScreenHeader(stringResource(R.string.settings_title), onBack = onDismiss)
                StoreCards()
                if (oneColumn) {
                    Sources()
                    Downloads(onDismiss)
                    Look()
                    Controllers()
                    ThisDevice()
                    YourData(ports)
                    About()
                } else Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                        Sources()
                        Downloads(onDismiss)
                        YourData(ports)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                        Look()
                        Controllers()
                        ThisDevice()
                        About()
                    }
                }
            }
        }
    }
}

/** A part of the page: its name over what it holds. It rises into place when the page opens. */
@Composable
private fun Part(index: Int, title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().riseIn(index * 2), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, Modifier.padding(start = 4.dp), style = MaterialTheme.typography.titleMedium, color = LocalPalette.current.muted)
        content()
    }
}

/** What can be pressed on this page: it shrinks a little under the finger and wears the ring under the gamepad. */
@Composable
private fun Modifier.pressable(role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.965f else 1f, tween(110), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }.consoleRing(focused, 18.dp).clickable(interaction, indication = null, role = role, onClick = onClick)
}

@Composable
private fun Cells(columns: Int, count: Int, gap: Dp = 14.dp, cell: @Composable (Int, Modifier) -> Unit) {
    (0 until count).chunked(columns).forEach { line ->
        // Cells of a line are as tall as its tallest.
        Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(gap)) {
            line.forEach { cell(it, Modifier.weight(1f).fillMaxHeight()) }
            repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

/** The stores' accounts, as cards across the top of the page. */
@Composable
private fun StoreCards() {
    val p = LocalPalette.current
    var open by remember { mutableStateOf<SourcePane?>(null) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // The dialog's window takes a moment to get focus after it opens.
        delay(250)
        runCatching { first.requestFocus() }
    }
    open?.let { GameSourcesDialog(start = it) { open = null } }
    val stores = sourceRows().filter { it.pane in STORES }
    Part(0, stringResource(R.string.settings_section_games)) {
        Cells(stores.size, stores.size, 8.dp) { i, modifier ->
            val row = stores[i]
            val ready = row.on && !row.expired
            Column(
                modifier.then(if (i == 0) Modifier.focusRequester(first) else Modifier).pressable { open = row.pane }
                    .background(p.surface, RoundedCornerShape(20.dp)).border(1.dp, p.raisedEdge, RoundedCornerShape(20.dp))
                    .padding(horizontal = 6.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SourceMark(row.pane, 36.dp)
                Text(row.title, style = MaterialTheme.typography.titleSmall, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                row.stats.firstOrNull()?.let { (n, what) ->
                    Text("$n $what", style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = TextAlign.Center, maxLines = 2)
                }
                Text(
                    stringResource(if (ready) R.string.settings_connected else if (row.expired) R.string.settings_sign_in_again else R.string.key_connect),
                    style = MaterialTheme.typography.labelSmall, color = p.onAccent, textAlign = TextAlign.Center,
                    modifier = Modifier.background(if (ready) p.secondary else p.accent, CircleShape).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

private val STORES = setOf(SourcePane.STEAM, SourcePane.GOG, SourcePane.EPIC)

/** The other places games come from. */
@Composable
private fun Sources() {
    var open by remember { mutableStateOf<SourcePane?>(null) }
    open?.let { GameSourcesDialog(start = it) { open = null } }
    val others = sourceRows().filter { it.pane !in STORES }
    LineGroup { others.forEach { row -> GroupLine(row.title, row.status, { SourceMark(row.pane, 40.dp) }, onClick = { open = row.pane }) } }
}

/** An on/off setting: a line with a switch at its end. */
private class Switch(val icon: ImageVector, val title: Int, val help: Int, val on: Boolean, val set: (Boolean) -> Unit)

@Composable
private fun Switches(list: List<Switch>) = list.forEach { item ->
    val state = stringResource(if (item.on) R.string.settings_on else R.string.settings_off)
    GroupLine(
        stringResource(item.title), stringResource(item.help), { LineIcon(item.icon) },
        Modifier.semantics(mergeDescendants = true) { toggleableState = ToggleableState(item.on); stateDescription = state }, Role.Switch, { item.set(!item.on) },
    ) { KrakenSwitch(item.on) }
}

@Composable
private fun Downloads(onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val rules by app.downloadGate.rules.collectAsStateWithLifecycle()
    fun follow(new: DownloadRules) {
        app.downloadGate.set(new)
        // What waited for the old rules is looked at again under the new ones.
        app.gameDownloads.resumeWaiting()
    }
    val openStorage = LocalOpenStorage.current
    Part(1, stringResource(R.string.settings_downloads)) {
        val (free, total) = remember { StatFs(Environment.getDataDirectory().path).let { it.availableBytes to it.totalBytes } }
        val used = if (total > 0) 1f - free.toFloat() / total else 0f
        val shown = remember { Animatable(0f) }
        LaunchedEffect(used) { shown.animateTo(used, tween(700, delayMillis = 200, easing = CubicBezierEasing(0.2f, 0.9f, 0.3f, 1f))) }
        LineGroup {
            GroupLine(stringResource(R.string.storage_title), stringResource(R.string.settings_free, Formatter.formatShortFileSize(context, free)), { LineIcon(BoxIcon) }, onClick = openStorage)
            Canvas(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 14.dp).height(8.dp)) {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(p.raised, cornerRadius = r)
                drawRoundRect(if (used > 0.92f) p.alert else p.accent, size = Size((size.width * shown.value).coerceAtLeast(size.height), size.height), cornerRadius = r)
            }
            Switches(listOf(
            Switch(WifiIcon, R.string.rules_wifi_short, R.string.rules_wifi_help, rules.wifiOnly) { follow(rules.copy(wifiOnly = it)) },
            Switch(BoltIcon, R.string.rules_charging_short, R.string.rules_charging_help, rules.charging) { follow(rules.copy(charging = it)) },
            Switch(MoonIcon, R.string.rules_night_short, R.string.rules_night_help, rules.overnight) { follow(rules.copy(overnight = it)) },
            ))
        }
        // Without a card there is nothing to choose.
        val storage = rememberDownloadStorage()
        if (remember { storage.hasSdCard() }) {
            val picked by app.prefs.downloadStorage.collectAsStateWithLifecycle()
            val sd = remember { storage.sdLabel() }
            Text(stringResource(R.string.settings_storage), style = MaterialTheme.typography.titleMedium, color = p.text)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StorageChoice.entries.forEach { choice -> PickChip(storageLabel(choice, sd), choice == picked) { app.prefs.setDownloadStorage(choice) } }
            }
        }
    }
}

@Composable
private fun Look() {
    val prefs = rememberUserPrefs()
    val theme by prefs.theme.collectAsStateWithLifecycle()
    Part(2, stringResource(R.string.settings_section_look)) {
        val names = listOf(R.string.theme_dark, R.string.theme_light, R.string.theme_system)
        Cells(3, 3, 10.dp) { i, modifier -> ThemePicture(stringResource(names[i]), i, ThemeChoice.entries[i] == theme, modifier) { prefs.setTheme(ThemeChoice.entries[i]) } }
    }
}

/** Controllers for PC games, real ones and the one on the screen: only where those games run. */
@Composable
private fun Controllers() {
    val context = LocalContext.current
    val support by remember(context) { (context.applicationContext as PortKrakenApplication).windowsGames.support }.collectAsStateWithLifecycle()
    if (support != WindowsGames.Support.YES || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    var open by remember { mutableStateOf(false) }
    if (open) ControllersScreen { open = false }
    Part(3, stringResource(R.string.settings_section_pads)) {
        val pads = rememberControllers(open)
        LineGroup {
            GroupLine(stringResource(R.string.pads_title), if (pads.isEmpty()) stringResource(R.string.pads_none_short) else pads.joinToString(", ") { it.name }, { LineIcon(PadIcon) }, onClick = { open = true })
        }
        run {
            var pad by remember { mutableStateOf(PadTheme.chosen(context)) }
            // It can also be changed in a game's menu.
            LifecycleResumeEffect(Unit) {
                pad = PadTheme.chosen(context)
                onPauseOrDispose { }
            }
            Text(stringResource(R.string.settings_pad_look), Modifier.padding(start = 4.dp, top = 8.dp), style = MaterialTheme.typography.titleMedium, color = LocalPalette.current.muted)
            Cells(3, PadTheme.entries.size, 10.dp) { i, modifier ->
                val theme = PadTheme.entries[i]
                PadCard(theme, theme == pad, modifier) {
                    pad = theme
                    PadTheme.choose(context, theme)
                }
            }
        }
    }
}

/** The on-screen controller in one of its looks, over a scene that is bright on one side and dark on the other. */
@Composable
private fun PadCard(theme: PadTheme, picked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val back by animateColorAsState(if (picked) p.accent else p.surface, tween(220), label = "pad")
    Column(modifier.pressable(Role.RadioButton, onClick).background(back, CardShape).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.75f).clip(KeyShape).background(Brush.linearGradient(listOf(Color(0xFF7FB6D6), Color(0xFF3B5E86), Color(0xFF1B2136))))) {
            PadThemePicture(theme, Modifier.fillMaxSize().padding(8.dp))
        }
        Text(stringResource(theme.label), style = MaterialTheme.typography.titleSmall, color = if (picked) p.onAccent else p.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.dp))
    }
}

/** A small picture of the app in one theme: dark, light, or both cut across for the device's own. */
@Composable
private fun ThemePicture(label: String, index: Int, picked: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val dark = paletteOf(AppStyle.CONSOLE)
    val light = paletteOf(AppStyle.CONSOLE, light = true)
    val back by animateColorAsState(if (picked) p.accent else p.surface, tween(220), label = "theme")
    Column(modifier.pressable(Role.RadioButton, onClick).background(back, CardShape).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1.75f).clip(KeyShape)) {
            fun paint(c: StylePalette) {
                val r = CornerRadius(6.dp.toPx())
                fun box(color: Color, x: Float, y: Float, w: Float, h: Float) = drawRoundRect(color, Offset(size.width * x, size.height * y), Size(size.width * w, size.height * h), r)
                drawRect(c.night)
                box(c.rail, 0.04f, 0.08f, 0.18f, 0.84f)
                box(c.surface, 0.27f, 0.08f, 0.69f, 0.52f)
                box(c.accent, 0.31f, 0.18f, 0.24f, 0.13f)
                box(c.raised, 0.27f, 0.68f, 0.69f, 0.24f)
            }
            paint(if (index == 1) light else dark)
            if (index == 2) {
                val half = Path().apply { moveTo(size.width * 0.62f, 0f); lineTo(size.width, 0f); lineTo(size.width, size.height); lineTo(size.width * 0.42f, size.height); close() }
                clipPath(half) { paint(light) }
            }
        }
        Text(label, style = MaterialTheme.typography.titleSmall, color = if (picked) p.onAccent else p.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.dp))
    }
}

@Composable
private fun ThisDevice() {
    val context = LocalContext.current
    val prefs = rememberUserPrefs()
    val updates by prefs.updateNotifications.collectAsStateWithLifecycle()
    val news by prefs.newPortsNotifications.collectAsStateWithLifecycle()
    val free by prefs.freeGameNotifications.collectAsStateWithLifecycle()
    val home by prefs.frontendMode.collectAsStateWithLifecycle()
    val second by prefs.secondScreen.collectAsStateWithLifecycle()
    val stats = (context.applicationContext as io.github.prayasj.portkraken.PortKrakenApplication).stats
    val counted by stats.counted.collectAsStateWithLifecycle()
    // Only where there is another screen to use.
    val two = remember(context) { context.getSystemService(DisplayManager::class.java).displays.size > 1 }
    Part(3, stringResource(R.string.settings_section_device)) {
        LineGroup { Switches(buildList {
            add(Switch(BellIcon, R.string.settings_notify_short, R.string.settings_notify_tile, updates, prefs::setUpdateNotifications))
            add(Switch(StarIcon, R.string.settings_new_short, R.string.settings_new_tile, news, prefs::setNewPortsNotifications))
            add(Switch(StarIcon, R.string.free_setting, R.string.free_setting_help, free, prefs::setFreeGameNotifications))
            add(Switch(HouseIcon, R.string.settings_home_short, R.string.settings_home_tile, home) {
                prefs.setFrontendMode(it)
                // Android asks which app is the home screen, both ways.
                context.startSafely(Intent(Settings.ACTION_HOME_SETTINGS))
            })
            if (stats.there) add(Switch(StarIcon, R.string.settings_count, R.string.settings_count_help, counted == true, stats::count))
            if (two) add(Switch(ScreensIcon, R.string.settings_second_short, R.string.settings_second_tile, second, prefs::setSecondScreen))
        }) }
    }
}

@Composable
private fun YourData(ports: List<Port>) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val votes = remember(context) { (context.applicationContext as PortKrakenApplication).votes }
    val backup = rememberAppBackupActions(ports)
    var forgetting by remember { mutableStateOf(false) }
    var telling by remember { mutableStateOf(false) }
    if (telling) ProblemDialog("") { telling = false }
    val server = (context.applicationContext as PortKrakenApplication).stats.there
    val items = listOfNotNull(
        Triple(StarIcon, R.string.prob_title to R.string.prob_tile) { telling = true }.takeIf { server },
        Triple(SaveIcon, R.string.backup_save to R.string.backup_save_help, backup.save),
        Triple(RestoreIcon, R.string.backup_restore to R.string.backup_restore_help, backup.restore),
        Triple(EraserIcon, R.string.settings_forget_ratings to R.string.settings_forget_tile) { forgetting = true },
    )
    Part(4, stringResource(R.string.settings_data)) {
        LineGroup { items.forEach { (icon, words, action) -> GroupLine(stringResource(words.first), stringResource(words.second), { LineIcon(icon) }, onClick = action) } }
    }
    if (forgetting) AlertDialog(
        onDismissRequest = { forgetting = false },
        title = { Text(stringResource(R.string.settings_forget_ratings)) },
        text = { Text(stringResource(R.string.settings_forget_ratings_confirm)) },
        confirmButton = {
            TextButton(onClick = {
                votes.forgetAll()
                forgetting = false
                Toast.makeText(context, R.string.settings_forget_ratings_done, Toast.LENGTH_LONG).show()
            }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.key_forget)) }
        },
        dismissButton = { TextButton(onClick = { forgetting = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun About() {
    val p = LocalPalette.current
    val context = LocalContext.current
    val whatsNew = remember(context) { WhatsNew(context) }
    var notes by remember { mutableStateOf(false) }
    if (notes) WhatsNewDialog(whatsNew, onDismiss = { notes = false })
    val clock = rememberClock(waiting = false)
    fun open(url: String) = context.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    Part(5, stringResource(R.string.settings_about)) {
        LineGroup {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Kraken(64.dp, p.accent, p.surface) { swimming(clock.value) }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, color = p.text)
                    Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
            }
            if (whatsNew.version != null) GroupLine(stringResource(R.string.settings_whats_new), stringResource(R.string.settings_whats_new_help), { LineIcon(StarIcon) }, onClick = { notes = true })
            GroupLine(stringResource(R.string.settings_source), stringResource(R.string.settings_source_help), { LineIcon(CodeIcon) }, onClick = { open(SOURCE_URL) })
            GroupLine(stringResource(R.string.settings_kofi), stringResource(R.string.settings_kofi_help), { LineIcon(CupIcon) }, onClick = { open(KOFI_URL) })
        }
        Text(stringResource(R.string.sources_privacy), style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp), color = p.muted, modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp, bottom = 24.dp))
    }
}
