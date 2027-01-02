package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

private const val DIAGNOSTICS = "#diagnostics"
private const val DOWNLOADS = "#downloads"
private const val STORAGE = "#storage"
private const val BATCH = "#batch"

/** Three screens for now: the catalog, a port's detail page and diagnostics, plus the settings dialog. */
@Composable
fun PortKrakenApp(
    viewModel: CatalogViewModel = viewModel(),
    /** The opening animation is over everything: nothing pops up until it ends. */
    covered: Boolean = false,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Back from the background: check the catalog if its interval has passed, without a spinner.
    LifecycleStartEffect(Unit) {
        viewModel.refreshIfStale()
        onStopOrDispose { }
    }
    var route by rememberSaveable { mutableStateOf<String?>(null) }
    // A game opened from the downloads goes back to them.
    var back by rememberSaveable { mutableStateOf<String?>(null) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val prefs = rememberUserPrefs()
    val frontendMode by prefs.frontendMode.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(AppSection.PORTS) }
    val asked by DeepLinks.section.collectAsStateWithLifecycle()
    LaunchedEffect(asked) {
        val target = asked ?: return@LaunchedEffect
        route = null
        settings = false
        section = target
        DeepLinks.consumeSection()
    }
    // Keeps the catalog's list, selection and scroll while another screen is open.
    val screens = rememberSaveableStateHolder()

    val ready = state as? CatalogState.Ready
    // A port asked for by a link opens once the catalog is there (by its id or an old id).
    val link by DeepLinks.portId.collectAsStateWithLifecycle()
    LaunchedEffect(link, ready?.items) {
        val id = link ?: return@LaunchedEffect
        val items = ready?.items ?: return@LaunchedEffect
        items.firstOrNull { it.port.id == id || id in it.port.aliases }?.let {
            section = AppSection.PORTS
            route = it.port.id
            settings = false
        }
        DeepLinks.consume()
    }
    // A PC game's shortcut: its page starts it.
    val pc by DeepLinks.pcGame.collectAsStateWithLifecycle()
    val pcPage by DeepLinks.pcPage.collectAsStateWithLifecycle()
    LaunchedEffect(pc, pcPage) {
        if (pc == null && pcPage == null) return@LaunchedEffect
        route = null
        back = null
        settings = false
        section = AppSection.PC
    }
    val installs = rememberInstallManager()
    val secondScreen = rememberSecondScreen()
    LaunchedEffect(ready?.items) { secondScreen.setItems(ready?.items.orEmpty()) }
    val notices = rememberNoticeCenter()
    // On open: welcome on a new install, then the release notes after an update, then a notice.
    val welcomeDue = rememberWelcomeDue()
    var showWelcome by rememberSaveable { mutableStateOf(welcomeDue) }
    val whatsNewDue = rememberWhatsNewDue()
    var showWhatsNew by rememberSaveable { mutableStateOf(whatsNewDue) }
    var accounts by rememberSaveable { mutableStateOf(false) }
    // Library, Activity and Settings, from the bar under a screen or beside one opened from a tab.
    val pickTab: (PhoneTab) -> Unit = { tab ->
        if (tab != PhoneTab.SETTINGS) settings = false
        when (tab) {
            PhoneTab.SETTINGS -> settings = true
            PhoneTab.DOWNLOADS -> route = DOWNLOADS
            PhoneTab.GAMES -> {
                route = null
                back = null
                section = AppSection.PORTS
            }
        }
    }
    var toRestore by remember { mutableStateOf<List<io.github.prayasj.portkraken.core.library.InstalledPort>?>(null) }
    CompositionLocalProvider(
        LocalPickTab provides pickTab,
        LocalOpenAccounts provides { accounts = true },
        LocalOpenPc provides {
            route = null
            section = AppSection.PC
        },
        LocalOpenBatch provides {
            settings = false
            back = null
            toRestore = it
            route = BATCH
        },
        LocalBannerPorts provides ready?.items.orEmpty().map { it.port },
        LocalFeedbackUrls provides ready?.feedbackUrls.orEmpty(),
        LocalPlatformNames provides ready?.platformNames.orEmpty(),
        LocalPlatformRomm provides ready?.platformRomm.orEmpty(),
        LocalOpenDownloads provides { settings = false; route = DOWNLOADS },
        LocalOpenStorage provides {
            settings = false
            back = route?.takeIf { it == DOWNLOADS }
            route = STORAGE
        },
    ) {
        // Surface sets the default text colour; without it, text outside a Scaffold is black.
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize()) {
                if (accounts) {
                    // Opened over a tab's screen or a port's page, the tabs stay within reach.
                    val tab = if (settings) PhoneTab.SETTINGS else if (route == DOWNLOADS || route == STORAGE) PhoneTab.DOWNLOADS else PhoneTab.GAMES
                    WithPageNav(tab, ready?.items.orEmpty(), pickTab) { GameSourcesDialog(onDismiss = { accounts = false }) }
                }
                if (route == DIAGNOSTICS) {
                    BackHandler { route = null }
                    DiagnosticsScreen(onBack = { route = null })
                    return@Box
                }
                val selected = (state as? CatalogState.Ready)?.let { r -> r.items }?.firstOrNull { it.port.id == route }
                LaunchedEffect(selected) { secondScreen.open(selected) }
                val leave = {
                    route = back
                    back = null
                }
                if (selected != null && !settings) {
                    BackHandler { leave() }
                    PhoneFrame(isConsole, PhoneTab.GAMES, ready?.items.orEmpty().map { it.port }, pickTab, screen = route) {
                        PortDetailScreen(item = selected, onBack = leave)
                    }
                } else PhoneFrame(
                    // Library, Activity and Settings: a bar along the bottom, or at the side when held across.
                    shown = isConsole,
                    current = when {
                        settings -> PhoneTab.SETTINGS
                        route == DOWNLOADS || route == STORAGE -> PhoneTab.DOWNLOADS
                        else -> PhoneTab.GAMES
                    },
                    ports = ready?.items.orEmpty().map { it.port },
                    onPick = pickTab,
                    screen = if (settings) "settings" else route ?: section,
                ) {
                    if (settings) {
                        WithPageNav(PhoneTab.SETTINGS, ready?.items.orEmpty(), pickTab) {
                            SettingsScreen(
                                remember(ready) { ready?.let { r -> r.items.map { it.port } }.orEmpty() },
                                onDiagnostics = {
                                    settings = false
                                    route = DIAGNOSTICS
                                },
                                onDismiss = { settings = false },
                            )
                        }
                        return@PhoneFrame
                    }
                    if (route == BATCH) {
                        BackHandler { leave() }
                        BatchScreen(state, toRestore, onBack = leave)
                        return@PhoneFrame
                    }
                    if (route == STORAGE) {
                        BackHandler { leave() }
                        StorageScreen(state, onBack = leave) {
                            back = STORAGE
                            route = it.port.id
                        }
                        return@PhoneFrame
                    }
                    if (route == DOWNLOADS) {
                        BackHandler { route = null }
                        DownloadsScreen(state, onBack = { route = null }) {
                            back = DOWNLOADS
                            route = it.port.id
                        }
                        return@PhoneFrame
                    }
                    when (section) {
                        AppSection.PORTS -> {
                            // Composed before the library, so its own Back (closing the search) wins.
                            // As the home app, Back has nowhere to go.
                            if (frontendMode) BackHandler { }
                            screens.SaveableStateProvider("catalog") {
                                WithPageNav(PhoneTab.GAMES, ready?.items.orEmpty(), pickTab) {
                                    CatalogScreen(
                                        state = state,
                                        onRetry = viewModel::refresh,
                                        onOpen = { route = it.port.id },
                                        onDiagnostics = { route = DIAGNOSTICS },
                                        onSettings = { settings = true },
                                        settingsOpen = settings,
                                    )
                                }
                            }
                        }
                        AppSection.PC -> {
                            BackHandler { section = AppSection.PORTS }
                            screens.SaveableStateProvider(section.name) {
                                PcGamesScreen(state, onBack = { section = AppSection.PORTS })
                            }
                        }
                    }
                    UpdateBanner(Modifier.align(Alignment.BottomCenter))
                    WelcomeDialog(showWelcome && !covered) { showWelcome = false }
                    WhatsNewOnUpdate(showWhatsNew && !covered) { showWhatsNew = false }
                    CountMeDialog(!showWelcome && !showWhatsNew && !covered)
                    if (!covered) NotificationPermissionRequest()
                }
                NoticeOnOpen(notices, enabled = !showWhatsNew && !showWelcome && !covered)
                CriticalNoticeBanner(notices, Modifier.align(Alignment.TopCenter))
            }
        }
    }
}

/** Lets the screens [content] opens over itself keep the tabs' bar. */
@Composable
private fun WithPageNav(current: PhoneTab, items: List<PortItem>, pick: (PhoneTab) -> Unit, content: @Composable () -> Unit) {
    val installs = rememberInstallManager()
    val revision by installs.revision.collectAsStateWithLifecycle()
    val updates = remember(items, revision) { installs.pendingUpdates(items.map { it.port }).size }
    val nav = if (isConsole) PageNav(current, updates, pick) else null
    CompositionLocalProvider(LocalPageNav provides nav, content = content)
}

/** [content] with the phone's bar under it, when it is [shown]. */
@Composable
internal fun PhoneFrame(shown: Boolean, current: PhoneTab, ports: List<io.github.prayasj.portkraken.core.catalog.Port>, onPick: (PhoneTab) -> Unit, screen: Any?, content: @Composable BoxScope.() -> Unit) {
    val upright = !hasBottomBar()
    val bar: @Composable () -> Unit = {
        val installs = rememberInstallManager()
        val revision by installs.revision.collectAsStateWithLifecycle()
        val updates = remember(ports, revision) { installs.pendingUpdates(ports).size }
        PhoneBar(current, updates, upright, onPick)
    }
    // The bar already keeps clear of the system's on its side: the screen beside it must not do it again.
    val taken = if (!shown) Modifier else Modifier.consumeWindowInsets(
        if (upright) WindowInsets.safeDrawing.only(WindowInsetsSides.Start) else WindowInsets.navigationBars,
    )
    if (upright) Row(Modifier.fillMaxSize()) {
        if (shown) bar()
        Box(Modifier.weight(1f).fillMaxHeight().then(taken).screenIn(screen), content = content)
    } else Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().then(taken).screenIn(screen), content = content)
        if (shown) bar()
    }
}
