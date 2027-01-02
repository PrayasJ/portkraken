package io.github.prayasj.portkraken.ui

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
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.amphora.sdk.pad.PadThemePicture
import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.library.DownloadRules
import io.github.prayasj.portkraken.data.StorageChoice
import io.github.prayasj.portkraken.data.ThemeChoice
import io.github.prayasj.portkraken.data.WhatsNew
import io.github.prayasj.portkraken.sources.WindowsGames
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import kotlinx.coroutines.delay

/** This app's code. */
private const val SOURCE_URL = "https://github.com/PrayasJ/portkraken"
private const val KOFI_URL = "https://ko-fi.com/percyx"

internal val CardShape = RoundedCornerShape(18.dp)
private val ListShape = RoundedCornerShape(12.dp)
private val AccountShape = RoundedCornerShape(20.dp)

/** The screens that open over the settings, each under its own art. */
private enum class Sub { ENGINE, DOWNLOADS, NOTIFICATIONS, HOME, DATA, ABOUT }

/**
 * The settings tab: its name in a bar, the stores' accounts as cards, and under them the rows that lead
 * to each part, in two columns where there is room.
 */
@Composable
fun SettingsScreen(ports: List<Port> = emptyList(), onDiagnostics: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val portrait = isPortrait()
    val side = tabSide()
    val two = LocalConfiguration.current.screenWidthDp >= 900
    var sub by rememberSaveable { mutableStateOf<Sub?>(null) }
    var source by rememberSaveable { mutableStateOf<SourcePane?>(null) }
    BackHandler(onBack = onDismiss)
    source?.let { GameSourcesDialog(start = it) { source = null } }
    when (sub) {
        Sub.ENGINE -> EngineScreen { sub = null }
        Sub.DOWNLOADS -> DownloadSettings({ source = SourcePane.GAMES }) { sub = null }
        Sub.NOTIFICATIONS -> NotificationSettings { sub = null }
        Sub.HOME -> HomeSettings { sub = null }
        Sub.DATA -> DataSettings(ports) { sub = null }
        Sub.ABOUT -> AboutScreen(onDiagnostics) { sub = null }
        null -> Unit
    }
    Column(
        Modifier.fillMaxSize().background(p.night)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
    ) {
        Row(
            Modifier.padding(start = barSide(), end = barSide(), top = 8.dp).fillMaxWidth().background(p.rail, CircleShape).border(1.dp, p.line, CircleShape)
                .heightIn(min = 56.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            KrakenTile()
            Text(stringResource(R.string.settings_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 22.sp), color = p.text, maxLines = 1)
            DownloadKey()
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = side, end = side, top = 8.dp, bottom = 24.dp + LocalBarRoom.current)) {
            Heading(stringResource(R.string.set_accounts))
            StoreCards { source = it }
            Spacer(Modifier.height(8.dp))
            val main: @Composable ColumnScope.() -> Unit = {
                Servers { source = it }
                Playing { sub = it }
            }
            val rest: @Composable ColumnScope.() -> Unit = { AppRows(ports) { sub = it } }
            if (two) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1.2f), content = main)
                Column(Modifier.weight(1f), content = rest)
            } else {
                main()
                rest()
            }
        }
    }
}

@Composable
private fun Heading(text: String) {
    Text(text, Modifier.padding(top = 10.dp, bottom = 8.dp), style = MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp, lineHeight = 20.sp), color = LocalPalette.current.text)
}

/** The stores' accounts, as cards across the top of the page. */
@Composable
private fun StoreCards(onOpen: (SourcePane) -> Unit) {
    val p = LocalPalette.current
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        // The screen comes in before it can take the gamepad's focus.
        delay(250)
        runCatching { first.requestFocus() }
    }
    val stores = sourceRows().filter { it.pane in STORES }
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        stores.forEachIndexed { i, row ->
            val ready = row.on && !row.expired
            Column(
                Modifier.weight(1f).fillMaxHeight().then(if (i == 0) Modifier.focusRequester(first) else Modifier).pressable(20.dp) { onOpen(row.pane) }
                    .background(p.surface, AccountShape).border(1.dp, p.raised, AccountShape).padding(horizontal = 6.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                sourceIcon(row.pane)?.let { Icon(it, contentDescription = null, tint = p.text, modifier = Modifier.size(28.dp)) }
                Text(
                    if (row.pane == SourcePane.EPIC) stringResource(R.string.set_epic) else row.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                row.stats.firstOrNull()?.first?.toIntOrNull()?.let {
                    Text(pluralStringResource(R.plurals.set_games, it, it), style = MaterialTheme.typography.bodySmall, color = p.muted, textAlign = TextAlign.Center, maxLines = 2)
                }
                Text(
                    stringResource(if (ready) R.string.settings_connected else if (row.expired) R.string.settings_sign_in_again else R.string.key_connect),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold), color = p.onAccent, textAlign = TextAlign.Center,
                    modifier = Modifier.background(if (ready) p.secondary else p.accent, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }
    }
}

private val STORES = setOf(SourcePane.STEAM, SourcePane.GOG, SourcePane.EPIC)

/** The other places games come from. */
@Composable
private fun Servers(onOpen: (SourcePane) -> Unit) {
    val rows = sourceRows().associateBy { it.pane }
    val romm = rows.getValue(SourcePane.ROMM)
    val wand = rows.getValue(SourcePane.WAND)
    val local = rows.getValue(SourcePane.LOCAL)
    SetList(
        { SetRow(HugeIcons.Box, stringResource(R.string.sources_romm), if (romm.on) romm.status else stringResource(R.string.set_not_connected)) { onOpen(SourcePane.ROMM) } },
        { SetRow(HugeIcons.Wand, wand.title, if (wand.on || wand.expired) wand.status else stringResource(R.string.set_wand_help)) { onOpen(SourcePane.WAND) } },
        { SetRow(HugeIcons.Folder, stringResource(R.string.set_copies), if (local.on) local.status else stringResource(R.string.set_copies_help)) { onOpen(SourcePane.LOCAL) } },
    )
}

@Composable
private fun Playing(onOpen: (Sub) -> Unit) {
    val context = LocalContext.current
    val support by remember(context) { (context.applicationContext as PortKrakenApplication).windowsGames.support }.collectAsStateWithLifecycle()
    // Controllers and the engine are for PC games: only where those run.
    val pc = support == WindowsGames.Support.YES && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var pads by rememberSaveable { mutableStateOf(false) }
    if (pc && pads) ControllersScreen { pads = false }
    Heading(stringResource(R.string.set_playing))
    SetList(
        *buildList<@Composable () -> Unit> {
            if (pc) add { SetRow(HugeIcons.Pad, stringResource(R.string.set_controllers), stringResource(R.string.set_controllers_help)) { pads = true } }
            if (pc) add { SetRow(HugeIcons.Chip, stringResource(R.string.set_engine)) { onOpen(Sub.ENGINE) } }
            add { SetRow(HugeIcons.Download, stringResource(R.string.settings_downloads), stringResource(R.string.set_downloads_help)) { onOpen(Sub.DOWNLOADS) } }
        }.toTypedArray(),
    )
}

@Composable
private fun AppRows(ports: List<Port>, onOpen: (Sub) -> Unit) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val prefs = rememberUserPrefs()
    val theme by prefs.theme.collectAsStateWithLifecycle()
    val counted by app.stats.counted.collectAsStateWithLifecycle()
    val server = app.stats.there
    // Only where there is another screen to use.
    val second = remember(context) { hasSecondDisplay(context) }
    var telling by rememberSaveable { mutableStateOf(false) }
    if (telling) ProblemDialog("") { telling = false }
    var suggesting by rememberSaveable { mutableStateOf(false) }
    if (suggesting) SuggestPortDialog(ports, initialGame = "", onDismiss = { suggesting = false })
    val themes = listOf(R.string.theme_dark, R.string.theme_light, R.string.theme_system).map { stringResource(it) }
    Heading(stringResource(R.string.set_app))
    SetList(
        *buildList<@Composable () -> Unit> {
            add { PickRow(HugeIcons.Moon, stringResource(R.string.set_theme), themes, theme.ordinal) { prefs.setTheme(ThemeChoice.entries[it]) } }
            add { SetRow(HugeIcons.Bell, stringResource(R.string.set_notifications)) { onOpen(Sub.NOTIFICATIONS) } }
            add { SetRow(HugeIcons.House, stringResource(R.string.set_home), stringResource(if (second) R.string.set_home_help_second else R.string.set_home_help)) { onOpen(Sub.HOME) } }
            add { SetRow(MingIcons.Bulb, stringResource(R.string.suggest_title), stringResource(R.string.shortcut_suggest_hint)) { suggesting = true } }
            add { SetRow(HugeIcons.Database, stringResource(R.string.settings_data), stringResource(R.string.set_data_help)) { onOpen(Sub.DATA) } }
            add { SetRow(HugeIcons.Info, stringResource(R.string.settings_about), stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)) { onOpen(Sub.ABOUT) } }
            if (server) add { SwitchRow(HugeIcons.Chart, R.string.settings_count, R.string.settings_count_help, counted == true, app.stats::count) }
            if (server) add { SetRow(HugeIcons.Bug, stringResource(R.string.prob_title), stringResource(R.string.prob_tile)) { telling = true } }
        }.toTypedArray(),
    )
}

private fun hasSecondDisplay(context: Context) = context.getSystemService(DisplayManager::class.java).displays.size > 1

/** What can be pressed here: it shrinks a little under the finger and wears the ring under the gamepad. */
@Composable
private fun Modifier.pressable(radius: Dp, role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, tween(110), label = "press")
    return graphicsLayer { scaleX = scale; scaleY = scale }.consoleRing(focused, radius).clickable(interaction, indication = null, role = role, onClick = onClick)
}

/** Rows on one panel, a line between each two. */
@Composable
private fun SetList(vararg rows: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().background(p.surface, ListShape)) {
        rows.forEachIndexed { i, row ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.raised))
            row()
        }
    }
}

@Composable
private fun SetRow(
    icon: ImageVector, title: String, help: String? = null, modifier: Modifier = Modifier, role: Role = Role.Button,
    end: @Composable () -> Unit = { Icon(HugeIcons.Forward, contentDescription = null, tint = LocalPalette.current.text, modifier = Modifier.size(16.dp)) },
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Row(
        modifier.fillMaxWidth().pressable(12.dp, role, onClick).heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = p.accentText, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = p.text)
            if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = p.muted)
        }
        end()
    }
}

/** An on/off setting: a row with a switch at its end. */
@Composable
private fun SwitchRow(icon: ImageVector, title: Int, help: Int, on: Boolean, set: (Boolean) -> Unit) {
    val p = LocalPalette.current
    val state = stringResource(if (on) R.string.settings_on else R.string.settings_off)
    val x by animateDpAsState(if (on) 18.dp else 0.dp, tween(220), label = "switch")
    SetRow(
        icon, stringResource(title), stringResource(help),
        Modifier.semantics(mergeDescendants = true) { toggleableState = ToggleableState(on); stateDescription = state }, Role.Switch,
        end = {
            Box(Modifier.size(42.dp, 24.dp).background(if (on) p.accent else p.raised, CircleShape).padding(4.dp)) {
                Box(Modifier.offset(x = x).size(16.dp).background(Color.White, CircleShape))
            }
        },
    ) { set(!on) }
}

/** A setting with a few values: the row shows the one in use, and pressing it offers them all. */
@Composable
private fun PickRow(icon: ImageVector, title: String, options: List<String>, picked: Int, pick: (Int) -> Unit) {
    val p = LocalPalette.current
    var choosing by rememberSaveable { mutableStateOf(false) }
    SetRow(
        icon, title,
        end = { Text(options[picked], style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = p.accentText) },
    ) { choosing = true }
    if (choosing) AlertDialog(
        onDismissRequest = { choosing = false },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                options.forEachIndexed { i, name -> PickChip(name, i == picked) { pick(i); choosing = false } }
            }
        },
        confirmButton = { TextButton(onClick = { choosing = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun EngineScreen(onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val windows = remember(context) { (context.applicationContext as PortKrakenApplication).windowsGames }
    val engine by windows.engine.collectAsStateWithLifecycle()
    BannerScreen(stringResource(R.string.set_engine), HugeIcons.Chip, onDismiss) {
        // On its way in, or failed.
        EngineCard()
        if (engine == WindowsGames.Engine.READY) Text(stringResource(R.string.set_engine_ready), style = MaterialTheme.typography.bodyLarge, color = p.text)
        if (engine == WindowsGames.Engine.MISSING) {
            Text(stringResource(R.string.set_engine_missing), style = MaterialTheme.typography.bodyLarge, color = p.text)
            if (windows.canGetEngine) {
                val bytes = windows.engineBytes
                Button(onClick = { windows.getEngine() }, modifier = Modifier.focusRing()) {
                    Text(if (bytes > 0) stringResource(R.string.set_engine_get_size, Formatter.formatShortFileSize(context, bytes)) else stringResource(R.string.set_engine_get))
                }
            }
        }
    }
}

@Composable
private fun DownloadSettings(onFolder: () -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val rules by app.downloadGate.rules.collectAsStateWithLifecycle()
    fun follow(new: DownloadRules) {
        app.downloadGate.set(new)
        // What waited for the old rules is looked at again under the new ones.
        app.gameDownloads.resumeWaiting()
    }
    val openStorage = LocalOpenStorage.current
    val storage = rememberDownloadStorage()
    // Without a card there is nothing to choose.
    val card = remember { storage.hasSdCard() }
    val picked by app.prefs.downloadStorage.collectAsStateWithLifecycle()
    val sd = remember { storage.sdLabel() }
    val free = remember { StatFs(Environment.getDataDirectory().path).availableBytes }
    val folder = sourceRows().first { it.pane == SourcePane.GAMES }
    BannerScreen(stringResource(R.string.settings_downloads), HugeIcons.Download, onDismiss) {
        val places = StorageChoice.entries.map { storageLabel(it, sd) }
        SetList(
            *buildList<@Composable () -> Unit> {
                add { SwitchRow(HugeIcons.Wifi, R.string.rules_wifi_short, R.string.rules_wifi_help, rules.wifiOnly) { follow(rules.copy(wifiOnly = it)) } }
                add { SwitchRow(HugeIcons.Battery, R.string.rules_charging_short, R.string.rules_charging_help, rules.charging) { follow(rules.copy(charging = it)) } }
                add { SwitchRow(HugeIcons.Moon, R.string.rules_night_short, R.string.rules_night_help, rules.overnight) { follow(rules.copy(overnight = it)) } }
                if (card) add { PickRow(HugeIcons.Box, stringResource(R.string.settings_storage), places, picked.ordinal) { app.prefs.setDownloadStorage(StorageChoice.entries[it]) } }
            }.toTypedArray(),
        )
        SetList(
            { SetRow(HugeIcons.Folder, folder.title, folder.status, onClick = onFolder) },
            { SetRow(HugeIcons.Box, stringResource(R.string.storage_title), stringResource(R.string.settings_free, Formatter.formatShortFileSize(context, free)), onClick = openStorage) },
        )
    }
}

@Composable
private fun NotificationSettings(onDismiss: () -> Unit) {
    val prefs = rememberUserPrefs()
    val updates by prefs.updateNotifications.collectAsStateWithLifecycle()
    val news by prefs.newPortsNotifications.collectAsStateWithLifecycle()
    val free by prefs.freeGameNotifications.collectAsStateWithLifecycle()
    BannerScreen(stringResource(R.string.set_notifications), HugeIcons.Bell, onDismiss) {
        SetList(
            { SwitchRow(HugeIcons.Update, R.string.settings_notify_short, R.string.settings_notify_tile, updates, prefs::setUpdateNotifications) },
            { SwitchRow(HugeIcons.Sparkles, R.string.settings_new_short, R.string.settings_new_tile, news, prefs::setNewPortsNotifications) },
            { SwitchRow(HugeIcons.Gift, R.string.free_setting, R.string.free_setting_help, free, prefs::setFreeGameNotifications) },
        )
    }
}

@Composable
private fun HomeSettings(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val prefs = rememberUserPrefs()
    val home by prefs.frontendMode.collectAsStateWithLifecycle()
    val second by prefs.secondScreen.collectAsStateWithLifecycle()
    val two = remember(context) { hasSecondDisplay(context) }
    BannerScreen(stringResource(R.string.set_home), HugeIcons.House, onDismiss) {
        SetList(
            *buildList<@Composable () -> Unit> {
                add {
                    SwitchRow(HugeIcons.House, R.string.settings_home_short, R.string.settings_home_tile, home) {
                        prefs.setFrontendMode(it)
                        // Android asks which app is the home screen, both ways.
                        context.startSafely(Intent(Settings.ACTION_HOME_SETTINGS))
                    }
                }
                if (two) add { SwitchRow(HugeIcons.Screens, R.string.settings_second_short, R.string.settings_second_tile, second, prefs::setSecondScreen) }
            }.toTypedArray(),
        )
    }
}

@Composable
private fun DataSettings(ports: List<Port>, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val votes = remember(context) { (context.applicationContext as PortKrakenApplication).votes }
    var forgetting by remember { mutableStateOf(false) }
    BannerScreen(stringResource(R.string.settings_data), HugeIcons.Database, onDismiss) {
        val backup = rememberAppBackupActions(ports)
        SetList(
            { SetRow(HugeIcons.Save, stringResource(R.string.backup_save), stringResource(R.string.backup_save_help), onClick = backup.save) },
            { SetRow(HugeIcons.Restore, stringResource(R.string.backup_restore), stringResource(R.string.backup_restore_help), onClick = backup.restore) },
            { SetRow(HugeIcons.Eraser, stringResource(R.string.settings_forget_ratings), stringResource(R.string.settings_forget_tile)) { forgetting = true } },
        )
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
private fun AboutScreen(onDiagnostics: () -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val whatsNew = remember(context) { WhatsNew(context) }
    var notes by remember { mutableStateOf(false) }
    if (notes) WhatsNewDialog(whatsNew, onDismiss = { notes = false })
    fun open(url: String) = context.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    BannerScreen(stringResource(R.string.app_name), HugeIcons.Info, onDismiss) {
        Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = p.muted, textAlign = TextAlign.Center)
        SetList(
            *buildList<@Composable () -> Unit> {
                if (whatsNew.version != null) add { SetRow(HugeIcons.Sparkles, stringResource(R.string.settings_whats_new), stringResource(R.string.settings_whats_new_help)) { notes = true } }
                // Diagnostics only in nightlies, not in releases.
                if (BuildConfig.DEBUG) add { SetRow(HugeIcons.Stethoscope, stringResource(R.string.diagnostics_title), onClick = onDiagnostics) }
                add { SetRow(HugeIcons.Code, stringResource(R.string.settings_source), stringResource(R.string.settings_source_help)) { open(SOURCE_URL) } }
                add { SetRow(HugeIcons.Cup, stringResource(R.string.settings_kofi), stringResource(R.string.settings_kofi_help)) { open(KOFI_URL) } }
            }.toTypedArray(),
        )
        Text(stringResource(R.string.about_credit), style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp), color = p.muted)
        Text(stringResource(R.string.sources_privacy), style = MaterialTheme.typography.bodySmall.copy(lineHeight = 18.sp), color = p.muted)
    }
}
