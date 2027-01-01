package io.github.prayasj.portkraken.ui

import io.github.prayasj.portkraken.core.wand.WandGame
import androidx.compose.ui.graphics.vector.ImageVector
import io.github.prayasj.portkraken.core.library.SharedPcSettings
import androidx.compose.runtime.saveable.rememberSaveable
import io.github.prayasj.portkraken.core.sources.FileSource
import app.amphora.sdk.pad.PadProfile
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.PaddingValues
import io.github.prayasj.portkraken.core.library.PcOutlook
import io.github.prayasj.portkraken.core.library.PcTrouble
import io.github.prayasj.portkraken.core.library.PcResolution
import io.github.prayasj.portkraken.core.library.PcChoices
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import io.github.prayasj.portkraken.core.library.UnrealDetails
import io.github.prayasj.portkraken.data.DeviceGpu
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import app.amphora.sdk.settings.splitArgs
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.library.GameInfo
import io.github.prayasj.portkraken.core.library.PcFilter
import io.github.prayasj.portkraken.core.library.Trailer
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.sources.WindowsGames
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

/** Everything about a PC game: Install or Play, what it is, its videos and pictures, and its tags. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PcGamePage(game: PcGame, info: GameInfo?, onTag: (String) -> Unit, versions: @Composable () -> Unit = {}, onBack: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val portrait = isPortrait()
    val side = if (portrait) 18.dp else 40.dp
    var about by remember(game.key) { mutableStateOf<String?>(null) }
    LaunchedEffect(game.key, info?.steam) { if (info == null || info.steam == 0) app.gameInfos.first(game); if (info != null) about = app.gameInfos.description(game) }
    var trailer by remember { mutableStateOf<Trailer?>(null) }
    var picture by remember { mutableStateOf<Int?>(null) }
    BackHandler(onBack = onBack)
    Column(Modifier.fillMaxSize().background(p.night).verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth()) {
            val art = remember(info) { listOfNotNull(info?.hero?.ifEmpty { null }, info?.shots?.firstOrNull()) }
            Box(Modifier.matchParentSize()) {
                if (art.isNotEmpty()) FallbackImage(art, Modifier.matchParentSize(), waiting = androidx.compose.ui.graphics.RectangleShape)
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(p.night.copy(alpha = if (p.light) 0.72f else 0.55f), p.night.copy(alpha = if (p.light) 0.88f else 0.8f), p.night))))
            }
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = side, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    IconButton(onClick = onBack, modifier = Modifier.focusRing()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                    Spacer(Modifier.weight(1f))
                    val favorites by app.prefs.favorites.collectAsStateWithLifecycle()
                    var choosing by rememberSaveable { mutableStateOf(false) }
                    if (portrait) IconButton(onClick = { choosing = true }, modifier = Modifier.focusRing(KeyShape)) { Icon(ShelfIcon, contentDescription = stringResource(R.string.action_collections)) }
                    else OutlinedButton(onClick = { choosing = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_collections)) }
                    if (choosing) CollectionsDialog(game.key) { choosing = false }
                    IconButton(onClick = { app.prefs.toggleFavorite(game.key) }, modifier = Modifier.focusRing(KeyShape)) { Heart(game.key in favorites) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(if (portrait) 16.dp else 28.dp)) {
                    PcCover(game, info, Modifier.width(if (portrait) 112.dp else 190.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(game.title, style = if (portrait) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineLarge, color = p.text)
                        Text(
                            (listOf(storeName(game.source)) + info?.genres.orEmpty().take(3) + listOfNotNull(info?.let(::pcSize))).joinToString(" \u2022 "),
                            style = MaterialTheme.typography.bodyMedium, color = p.muted,
                        )
                        if (!portrait) {
                            versions()
                            Actions(game)
                        }
                    }
                }
                if (portrait) {
                    versions()
                    Actions(game)
                }
            }
        }
        Column(Modifier.padding(horizontal = side).padding(bottom = 48.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
            val installed by app.windowsGames.games.collectAsStateWithLifecycle()
            val jobs by app.gameDownloads.items.collectAsStateWithLifecycle()
            // The options that work on the game's files, once those are all here.
            val ready = game.key in installed && app.windowsGames.whole(game.key, jobs)
            // A row is shown only when its screen has something to draw: these are what the cards ask.
            val plain = ready && app.ownGames.of(game)?.installer?.isNotEmpty() != true
            val modded = plain && !remember(game.key) { app.windowsGames.guarded(game) }
            val own = game.key in installed && remember(game.key, info) { app.ownCheats.allowed(game) }
            // Wand's trainer is shown before the game is installed too.
            var offer by remember(game.key) { mutableStateOf<WandGame?>(null) }
            LaunchedEffect(game.key, game.key in installed, info?.steam) { offer = app.wandTrainers.find(game) }
            LaunchedEffect(game.key, plain, modded, own) {
                if (plain) app.pcSaves.look(game)
                if (modded) app.pcMods.look(game)
                if (own) app.ownCheats.look(game)
            }
            val saves by app.pcSaves.status.collectAsStateWithLifecycle()
            val shelves by app.pcMods.shelves.collectAsStateWithLifecycle()
            val tables by app.ownCheats.all.collectAsStateWithLifecycle()
            val rows = listOfNotNull(
                PcOption.SAVES.takeIf { plain && saves[game.key] != null },
                PcOption.CHEATS.takeIf { offer != null || own && tables[game.key] != null },
                PcOption.MODS.takeIf { modded && shelves[game.key] != null },
            )
            var chosen by rememberSaveable(game.key) { mutableStateOf<PageTab?>(null) }
            val picked = chosen ?: if (ready || rows.isNotEmpty()) PageTab.PLAY else PageTab.GAME
            var opened by rememberSaveable(game.key) { mutableStateOf<PcOption?>(null) }
            KrakenTabs(PageTab.entries.map { stringResource(it.label) }, picked.ordinal, { chosen = PageTab.entries[it] })
            if (picked == PageTab.PLAY) {
                CloudCard(game)
                if (rows.isNotEmpty()) LineGroup {
                    rows.forEach { option -> GroupLine(stringResource(option.title), null, { LineIcon(option.icon) }, onClick = { opened = option }) }
                }
                PlayReportCard(game)
            }
            if (picked == PageTab.MORE) {
                var collecting by rememberSaveable { mutableStateOf(false) }
                if (collecting) CollectionsDialog(game.key) { collecting = false }
                PcMore(game, ready) { collecting = true }
            }
            opened?.let { option ->
                ArtScreen(game.title, stringResource(option.title), { at ->
                    FallbackImage(listOfNotNull(info?.hero?.ifEmpty { null }, info?.shots?.firstOrNull()), at)
                }, { opened = null }) {
                    when (option) {
                        PcOption.SAVES -> PcSavesCard(game)
                        PcOption.CHEATS -> { WandCheatsCard(game); OwnCheatsCard(game) }
                        PcOption.MODS -> PcModsCard(game)
                    }
                }
            }
            if (picked == PageTab.GAME) {
            if (game.source != FileSource.STEAM && info != null) FindGame(game, info)
            SteamProgressCard(game)
            StorePlayedCard(game)
            if (info == null) KrakenBusy(stringResource(R.string.one_moment)) else {
                val reads by app.windowsGames.read.collectAsStateWithLifecycle()
                Facts(info, reads[game.key]?.uses.orEmpty())
                if (info.trailers.isNotEmpty() || info.shots.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.pcg_media), style = MaterialTheme.typography.titleLarge, color = p.text)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        itemsIndexed(info.trailers) { _, t -> Thumb(t.image, stringResource(R.string.pcg_trailer), t.name) { trailer = t } }
                        itemsIndexed(info.shots) { n, url -> Thumb(url, stringResource(R.string.pcg_picture, n + 1, info.shots.size), null) { picture = n } }
                    }
                }
                About(info.about, about)
                if (info.tags.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.pcg_tags), style = MaterialTheme.typography.titleLarge, color = p.text)
                    Text(stringResource(R.string.pcg_tags_help), style = MaterialTheme.typography.bodySmall, color = p.muted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        info.tags.forEach { tag -> Tag(tag, Modifier.focusRing(TagShape).clickable(role = Role.Button) { onTag(tag) }.padding(vertical = 3.dp), p.surface) }
                    }
                }
                if (info.about.isEmpty() && about != null && about!!.isEmpty()) Text(stringResource(R.string.pcg_nothing), style = MaterialTheme.typography.bodyLarge, color = p.muted)
            }
            }
        }
    }
    trailer?.let { t -> Full({ trailer = null }) { TrailerPlayer(t, Modifier.fillMaxSize()) } }
    picture?.let { first ->
        val shots = info?.shots.orEmpty()
        Full({ picture = null }) {
            HorizontalPager(rememberPagerState(first) { shots.size }, Modifier.fillMaxSize()) { n ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    FallbackImage(listOf(shots[n]), Modifier.fillMaxWidth().aspectRatio(16f / 9f, matchHeightConstraintsFirst = !portrait), stringResource(R.string.pcg_picture, n + 1, shots.size),
                        ContentScale.Fit, waiting = androidx.compose.ui.graphics.RectangleShape)
                }
            }
        }
    }
}

/** The More tab: what is not about playing it. */
@Composable
private fun PcMore(game: PcGame, here: Boolean, onCollections: () -> Unit) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val scope = rememberCoroutineScope()
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val own = app.ownGames.games.collectAsStateWithLifecycle().value.takeIf { game.source == FileSource.OWN }?.firstOrNull { it.id == game.id }
    // An own game still to be installed has only its installer.
    val whole = here && (own == null || own.installer.isEmpty())
    var renaming by remember { mutableStateOf(false) }
    var giving by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    if (renaming) RenameOwnGameDialog(game) { renaming = false }
    if (giving) NearGiveDialog(game) { giving = false }
    if (exporting) FrontendDialog(game) { exporting = false }
    if (deleting) ConfirmDialog(game.title, stringResource(if (own != null) R.string.own_delete_sure else R.string.pc_delete_sure), stringResource(R.string.pc_delete),
        onConfirm = { deleting = false; app.windowsGames.delete(game) }, onDismiss = { deleting = false })
    LineGroup {
        GroupLine(stringResource(R.string.action_collections), null, { LineIcon(ShelfIcon) }, onClick = onCollections)
        if (!whole) return@LineGroup
        if (own != null) GroupLine(stringResource(R.string.own_rename), null, { LineIcon(CodeIcon) }, onClick = { renaming = true })
        if (remember { canPinShortcuts(context) }) GroupLine(stringResource(R.string.action_shortcut), null, { LineIcon(StarIcon) },
            onClick = { scope.launch { pinShortcut(context, game, coversOf(game, infos[game.key])) } })
        GroupLine(stringResource(R.string.frontend_add), null, { LineIcon(BoxIcon) }, onClick = { exporting = true })
        if (app.nearby.canGive(game)) GroupLine(stringResource(R.string.near_send), null, { LineIcon(DownloadIcon) }, onClick = { giving = true })
        GroupLine(stringResource(R.string.pc_delete), null, { LineIcon(Icons.Filled.Close) }, onClick = { deleting = true })
    }
}

/** What can be done with an installed game's files, each on its own screen. */
private enum class PcOption(val title: Int, val icon: ImageVector) {
    SAVES(R.string.section_saves, DownloadIcon), CHEATS(R.string.section_cheats, StarIcon), MODS(R.string.section_mods, ShelfIcon)
}

/** Over the whole screen, with a way out. */
@Composable
private fun Full(onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            content()
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).focusRing()) {
                Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.pc_close))
            }
        }
    }
}

@Composable
private fun Thumb(url: String, label: String, name: String?, onClick: () -> Unit) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        Modifier.height(if (isPortrait()) 126.dp else 170.dp).aspectRatio(16f / 9f).consoleRing(focused, p.corner).clip(CardShape).background(p.surface)
            .clickable(interaction, null, onClickLabel = label, role = Role.Button, onClick = onClick),
    ) {
        // Steam has a small one of each screenshot.
        FallbackImage(listOf(url.replace(Regex("/(ss_[0-9a-f]+)\\.jpg"), "/$1.600x338.jpg"), url).distinct().filter { it.isNotEmpty() }, Modifier.matchParentSize(), label, waiting = CardShape)
        if (name != null) {
            Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.3f)))
            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = p.onAccent, modifier = Modifier.align(Alignment.Center).background(p.accent, ChipShape).padding(10.dp).size(28.dp))
            if (name.isNotEmpty()) Text(name, style = MaterialTheme.typography.labelLarge, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Facts(info: GameInfo, uses: List<String>) {
    val p = LocalPalette.current
    val facts = listOfNotNull(
        if (info.reviews >= PcFilter.ENOUGH_REVIEWS) R.string.pcg_reviews to stringResource(R.string.pcg_reviews_value, info.score, countText(info.reviews.toLong())) else null,
        if (info.released > 0) R.string.pcg_released to DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(info.released * 1000)) else null,
        info.developer.ifEmpty { null }?.let { R.string.pcg_developer to it },
        info.publisher.ifEmpty { null }?.takeIf { it != info.developer }?.let { R.string.pcg_publisher to it },
        info.modes.ifEmpty { null }?.let { R.string.pcg_players to it.joinToString(", ") },
        when (info.controller) { 2 -> R.string.pcg_controller_full; 1 -> R.string.pcg_controller_some; else -> null }?.let { R.string.pcg_controller to stringResource(it) },
        uses.ifEmpty { null }?.let { R.string.pcg_uses to it.joinToString(", ") },
    )
    // One panel with even columns, so that names and values line up.
    val columns = if (isPortrait()) 2 else 3
    if (facts.isNotEmpty()) Column(Modifier.fillMaxWidth().widthIn(max = 900.dp).background(p.surface, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        facts.chunked(columns).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                line.forEach { (label, value) ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = p.muted)
                        Text(value, style = MaterialTheme.typography.titleSmall, color = p.text)
                    }
                }
                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** The short description, then the whole one, folded while it is long. */
@Composable
private fun About(short: String, long: String?) {
    val p = LocalPalette.current
    if (short.isEmpty() && long.isNullOrEmpty()) return
    var whole by remember { mutableStateOf(false) }
    Column(Modifier.widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.pcg_about), style = MaterialTheme.typography.titleLarge, color = p.text)
        if (short.isNotEmpty()) Text(short, style = MaterialTheme.typography.bodyLarge, color = p.text)
        if (long == null) Box(Modifier.fillMaxWidth().height(72.dp).shimmer(CardShape))
        else if (long.isNotEmpty() && long != short) {
            Text(long, style = MaterialTheme.typography.bodyMedium, color = p.muted, maxLines = if (whole) Int.MAX_VALUE else 6, overflow = TextOverflow.Ellipsis)
            if (long.length > 400) TextButton(onClick = { whole = !whole }, modifier = Modifier.focusRing(), contentPadding = PaddingValues(0.dp)) { Text(stringResource(if (whole) R.string.pcg_less else R.string.pcg_more), color = p.accentText) }
        }
    }
}

/** Its size and Install, then its download, then Play. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(game: PcGame) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val host = androidx.activity.compose.LocalActivity.current
    val windows = app.windowsGames
    val installed by windows.games.collectAsStateWithLifecycle()
    val plans by windows.plans.collectAsStateWithLifecycle()
    val engine by windows.engine.collectAsStateWithLifecycle()
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    val job = downloads[windows.jobKey(game)]
    val own = app.ownGames.games.collectAsStateWithLifecycle().value.takeIf { game.source == FileSource.OWN }?.firstOrNull { it.id == game.id }
    val here = game.key in installed && windows.whole(game.key, downloads)
    val getting = game.key in installed && job != null && !here
    val plan = plans[game.key]
    LaunchedEffect(game.key, here, getting) { if (!here && !getting && game.source != FileSource.OWN) windows.ask(game) }
    var programs by remember(game.key) { mutableStateOf<List<String>?>(null) }
    // An own game has other files once its installer is done.
    LaunchedEffect(here, own?.installer, own?.prefix) { if (here) programs = windows.programs(game) }
    var picking by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var sorting by remember { mutableStateOf<io.github.prayasj.portkraken.core.download.DownloadOptions?>(null) }
    sorting?.let { options -> DownloadPickDialog(game, options, windows.pick(game), { windows.pick(game, it) }) { sorting = null } }
    var taking by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val support by windows.support.collectAsStateWithLifecycle()
    val no = support == WindowsGames.Support.OLD_ANDROID || support == WindowsGames.Support.OTHER_CHIP
    // While an installed game's page is open, the engine warms up; it cools down when the page is left.
    LifecycleResumeEffect(here, engine) {
        val warming = if (here && engine == WindowsGames.Engine.READY) scope.launch { windows.getReady() } else null
        onPauseOrDispose {
            warming?.cancel()
            windows.standDown()
        }
    }
    LifecycleResumeEffect(here) {
        val watching = if (here) scope.launch { windows.watch(game) } else null
        onPauseOrDispose { watching?.cancel() }
    }
    val troubles by windows.troubles.collectAsStateWithLifecycle()
    var settings by remember { mutableStateOf(false) }
    var choices by remember(game.key, here) { mutableStateOf(windows.choices(game)) }
    fun play(program: String) {
        val activity = host ?: return
        scope.launch {
            starting = true
            val started = try { windows.play(activity, game, program) } finally { starting = false }
            if (!started) Toast.makeText(context, R.string.pc_cant_start, Toast.LENGTH_LONG).show()
        }
    }
    val asked by DeepLinks.pcGame.collectAsStateWithLifecycle()
    LaunchedEffect(asked, programs, engine, job?.status) {
        if (asked != game.key) return@LaunchedEffect
        // Known to be gone or not whole: the page says the rest.
        if (!here && (game.key !in installed || job != null)) {
            DeepLinks.consumePc()
            if (game.key !in installed) Toast.makeText(context, R.string.pcg_shortcut_gone, Toast.LENGTH_LONG).show()
            return@LaunchedEffect
        }
        val program = programs?.firstOrNull() ?: return@LaunchedEffect
        if (engine != WindowsGames.Engine.READY) return@LaunchedEffect
        DeepLinks.consumePc()
        if (!starting) play(program)
    }
    fun set(new: PcChoices) {
        val fix = new.fix != choices.fix
        choices = new
        windows.choose(game, new)
        // The fix may have named the program.
        if (fix) scope.launch { programs = windows.programs(game) }
    }
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    // The store page may bring the number the lists know a game by.
    val steam = infos[game.key]?.steam ?: 0
    var outlook by remember(game.key) { mutableStateOf<PcOutlook?>(null) }
    // What to say of a chip that little or nothing was tried on; 0 for nothing.
    var chipNote by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        val renderer = withContext(Dispatchers.IO) { DeviceGpu.renderer(app) }
        val chip = SharedPcSettings.chip(renderer)
        chipNote = when {
            renderer == null -> 0
            chip == null || chip < 600 -> R.string.pc_own_driver
            chip < 700 -> R.string.pc_old_chip
            else -> 0
        }
    }
    LaunchedEffect(game.key, steam, troubles[game.key], starting, here, choices, programs) { outlook = windows.outlook(game) }
    Column(Modifier.widthIn(max = 620.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            no && !here && !getting -> EngineCard()
            here && own != null && own.installer.isNotEmpty() -> {
                Text(stringResource(R.string.own_installer), style = MaterialTheme.typography.bodyLarge, color = p.text)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { play(own.installer) }, enabled = !starting && engine == WindowsGames.Engine.READY, modifier = Modifier.focusRing()) { Text(stringResource(R.string.own_installer_start)) }
                    OutlinedButton(onClick = { windows.choose(game, own.installer); app.ownGames.isInstaller(game, "") }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.own_installer_not)) }
                    OutlinedButton(onClick = { deleting = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_delete)) }
                }
                if (starting) ShortWait(stringResource(R.string.pc_starting))
                EngineCard()
            }
            here -> {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (engine != WindowsGames.Engine.READY && engine != WindowsGames.Engine.GETTING && engine != WindowsGames.Engine.UNPACKING && windows.canGetEngine) {
                        Button(onClick = { windows.getEngine() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_get_engine, sizeText(windows.engineBytes))) }
                    } else Button(
                        onClick = { programs?.firstOrNull()?.let(::play) },
                        enabled = !starting && !programs.isNullOrEmpty() && engine == WindowsGames.Engine.READY, modifier = Modifier.focusRing(),
                    ) { Text(stringResource(R.string.pc_play)) }
                    OutlinedButton(onClick = { settings = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pcs_open)) }
                }
                if (remember(programs) { installed[game.key]?.let { app.pcMover.gone(it.dir) } == true }) Text(stringResource(R.string.storage_card_gone), style = MaterialTheme.typography.bodyMedium, color = p.alert)
                val fetched by windows.fetched.collectAsStateWithLifecycle()
                if (starting) ShortWait(fetched?.let { stringResource(R.string.pcp_getting, (it * 100).toInt()) } ?: stringResource(R.string.pc_starting))
                else troubles[game.key]?.let { trouble ->
                    val size = rememberSizes(game, choices)
                    val smaller = size?.let { (all, auto) ->
                        val now = PcResolution.parse(choices.size) ?: PcResolution.parse(windows.lastSize(game)) ?: auto
                        all.firstOrNull { it.height < now.height }
                    }
                    TroubleCard(
                        trouble, trouble.ways(smaller != null, programs.orEmpty().size > 1, choices.fix && windows.needs(game) != null, windows.canHaveSteam(game) && choices.steam != PcChoices.STEAM_ON), smaller,
                        onClose = { windows.forget(game) },
                    ) { way ->
                        when (way) {
                            PcTrouble.Way.OTHER_PROGRAM -> picking = true
                            PcTrouble.Way.SMALLER -> {
                                set(choices.copy(size = smaller.toString()))
                                programs?.firstOrNull()?.let(::play)
                            }
                            PcTrouble.Way.WITH_STEAM -> {
                                set(choices.copy(steam = PcChoices.STEAM_ON))
                                programs?.firstOrNull()?.let(::play)
                            }
                            PcTrouble.Way.WITHOUT_FIX -> scope.launch {
                                choices = choices.copy(fix = false)
                                windows.choose(game, choices)
                                programs = windows.programs(game)
                                programs?.firstOrNull()?.let(::play)
                            }
                            PcTrouble.Way.AGAIN -> programs?.firstOrNull()?.let(::play)
                        }
                    }
                }
                val list = programs
                if (list != null) Text(if (list.isEmpty()) stringResource(R.string.pc_no_program) else stringResource(R.string.pc_starts_with, list.first().substringAfterLast('/')),
                    style = MaterialTheme.typography.bodyMedium, color = p.muted)
                EngineCard()
            }
            getting -> {
                val near by app.nearby.from.collectAsStateWithLifecycle()
                val from = near[job!!.key]
                DownloadProgress(context, job, stringResource(R.string.pc_getting, from ?: storeName(game.source)), stringResource(R.string.phase_paused), app.gameDownloads, job.key)
                val lost by app.nearby.lost.collectAsStateWithLifecycle()
                if (from != null && job.key in lost) {
                    Text(stringResource(R.string.near_lost, from), style = MaterialTheme.typography.bodyMedium, color = p.text)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { taking = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.near_again)) }
                        OutlinedButton(onClick = { app.nearby.forget(job.key); app.gameDownloads.resume(job.key) }, modifier = Modifier.focusRing()) {
                            Text(stringResource(R.string.near_rest, storeName(game.source)))
                        }
                    }
                }
            }
            plan is WindowsGames.Plan.Error -> {
                Text(stringResource(plan.message), color = p.text)
                val openAccounts = LocalOpenAccounts.current
                if (accountExpired()) Button(onClick = openAccounts, modifier = Modifier.focusRing()) { Text(stringResource(R.string.settings_sign_in_again)) }
                else OutlinedButton(onClick = { windows.ask(game) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.retry)) }
            }
            plan is WindowsGames.Plan.Ready -> {
                val can = engine == WindowsGames.Engine.READY || windows.canGetEngine
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { windows.install(game) }, enabled = can, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_install)) }
                    OutlinedButton(onClick = { taking = true }, enabled = can, modifier = Modifier.focusRing()) { Text(stringResource(R.string.near_get)) }
                    if (plan.options.any) OutlinedButton(onClick = { sorting = plan.options }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pick_open)) }
                }
                Text(stringResource(R.string.pc_size, sizeText(plan.bytes), storeName(game.source)), style = MaterialTheme.typography.bodyMedium, color = p.text)
                if (engine != WindowsGames.Engine.READY) Text(
                    if (windows.canGetEngine) stringResource(R.string.pc_engine_with, sizeText(windows.engineBytes)) else stringResource(R.string.pc_engine_none),
                    style = MaterialTheme.typography.bodyMedium, color = p.muted,
                )
            }
            else -> ShortWait(stringResource(R.string.pc_asking, storeName(game.source)))
        }
        if (!no && chipNote != 0) Text(stringResource(chipNote), style = MaterialTheme.typography.bodySmall, color = p.muted)
        if (!no) outlook?.let { OutlookLine(it) }
        if (!no) CommunityPart(game, here)
        if (!no && outlook == null) Text(stringResource(R.string.pc_may_not_run), style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
    if (settings) GameSettings(
        game, choices, programs.orEmpty(), hasFix = windows.needs(game) != null, onChange = ::set, onProgram = { picking = true },
        onReset = {
            windows.reset(game)
            choices = PcChoices()
            scope.launch { programs = windows.programs(game) }
        },
        onClose = { settings = false },
    )
    if (taking) NearTakeDialog(game, onYes = {
        taking = false
        if (job == null) windows.install(game) else app.gameDownloads.resume(job.key)
    }) { taking = false }
    if (picking) AlertDialog(
        onDismissRequest = { picking = false },
        title = { Text(stringResource(R.string.pc_pick_program)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                programs.orEmpty().take(20).forEach { program ->
                    PickChip(program, program == programs?.firstOrNull()) {
                        windows.choose(game, program)
                        programs = listOf(program) + programs.orEmpty().filter { it != program }
                        picking = false
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { picking = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_close)) } },
    )
    if (deleting) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text(game.title) },
        text = { Text(stringResource(if (own != null) R.string.own_delete_sure else R.string.pc_delete_sure)) },
        confirmButton = { Button(onClick = { deleting = false; windows.delete(game) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_delete)) } },
        dismissButton = { TextButton(onClick = { deleting = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_close)) } },
    )
}

/** Whether the game will run here, as far as anyone can tell before trying. */
@Composable
private fun OutlookLine(outlook: PcOutlook) {
    val p = LocalPalette.current
    val names = outlook.names.joinToString(", ")
    val (title, help) = when (outlook.kind) {
        PcOutlook.Kind.RAN -> stringResource(R.string.pco_ran) to stringResource(R.string.pco_ran_help)
        PcOutlook.Kind.ANTI_CHEAT -> stringResource(R.string.pco_cheat) to stringResource(R.string.pco_cheat_help, names)
        PcOutlook.Kind.PARTS -> stringResource(R.string.pco_parts) to stringResource(R.string.pco_parts_help, names)
        PcOutlook.Kind.FIX -> stringResource(R.string.pco_fix) to
            if (outlook.bytes == 0L) stringResource(R.string.pco_fix_help)
            else stringResource(R.string.pco_fix_get, android.text.format.Formatter.formatShortFileSize(LocalContext.current, outlook.bytes))
        PcOutlook.Kind.GETS -> stringResource(R.string.pco_gets) to
            stringResource(R.string.pco_gets_help, names, android.text.format.Formatter.formatShortFileSize(LocalContext.current, outlook.bytes))
    }
    val good = outlook.kind != PcOutlook.Kind.ANTI_CHEAT && outlook.kind != PcOutlook.Kind.PARTS
    Row(Modifier.fillMaxWidth().background(p.surface, CardShape).padding(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.padding(top = 6.dp).size(10.dp).background(if (good) p.accent else p.alert, ChipShape))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = p.text)
            Text(help, style = MaterialTheme.typography.bodyMedium, color = p.muted)
        }
    }
}

/** The sizes for this screen and the automatic one, looked up again when [choices] change. */
@Composable
private fun rememberSizes(game: PcGame, choices: PcChoices): Pair<List<PcResolution>, PcResolution>? {
    val activity = androidx.activity.compose.LocalActivity.current ?: return null
    val windows = (LocalContext.current.applicationContext as PortKrakenApplication).windowsGames
    var sizes by remember(game.key) { mutableStateOf<Pair<List<PcResolution>, PcResolution>?>(null) }
    LaunchedEffect(game.key, choices) { sizes = windows.sizes(activity, game) }
    return sizes
}

private fun PcResolution.shown() = "$width \u00d7 $height"

/** What went wrong with the last start, and what to try next. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TroubleCard(trouble: PcTrouble, ways: List<PcTrouble.Way>, smaller: PcResolution?, onClose: () -> Unit, onWay: (PcTrouble.Way) -> Unit) {
    val p = LocalPalette.current
    val (title, help) = when (trouble) {
        PcTrouble.NOT_OPENED -> R.string.pct_not_opened to R.string.pct_not_opened_help
        PcTrouble.CLOSED -> R.string.pct_closed to R.string.pct_closed_help
        PcTrouble.NO_PICTURE -> R.string.pct_no_picture to R.string.pct_no_picture_help
        PcTrouble.CRASHED -> R.string.pct_crashed to R.string.pct_crashed_help
        PcTrouble.MEMORY -> R.string.pct_memory to R.string.pct_memory_help
        PcTrouble.LIBRARY -> R.string.pct_library to R.string.pct_library_help
        PcTrouble.NET -> R.string.pct_net to R.string.pct_net_help
        PcTrouble.STEAM -> R.string.pct_steam to R.string.pct_steam_help
        PcTrouble.STEAM_SILENT -> R.string.pct_steam_silent to R.string.pct_steam_silent_help
        PcTrouble.STEAM_NOT_OWNED -> R.string.pct_steam_not_owned to R.string.pct_steam_not_owned_help
    }
    Column(Modifier.fillMaxWidth().background(p.surface, CardShape).padding(start = 18.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = p.text, modifier = Modifier.weight(1f).padding(top = 6.dp))
            IconButton(onClick = onClose, modifier = Modifier.focusRing()) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.pc_close), tint = p.muted) }
        }
        Text(stringResource(help), style = MaterialTheme.typography.bodyMedium, color = p.muted, modifier = Modifier.padding(end = 18.dp, bottom = 8.dp))
        FlowRow(Modifier.padding(end = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ways.forEachIndexed { i, way ->
                val label = when (way) {
                    PcTrouble.Way.SMALLER -> stringResource(R.string.pct_smaller, smaller?.shown().orEmpty())
                    PcTrouble.Way.OTHER_PROGRAM -> stringResource(R.string.pc_other_program)
                    PcTrouble.Way.WITHOUT_FIX -> stringResource(R.string.pct_without_fix)
                    PcTrouble.Way.WITH_STEAM -> stringResource(R.string.pct_with_steam)
                    PcTrouble.Way.AGAIN -> stringResource(R.string.pct_again)
                }
                if (i == 0) Button(onClick = { onWay(way) }, modifier = Modifier.focusRing()) { Text(label) }
                else OutlinedButton(onClick = { onWay(way) }, modifier = Modifier.focusRing()) { Text(label) }
            }
        }
    }
}

/** What the player can set for one game. Every change counts at once, from the next start. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GameSettings(
    game: PcGame, choices: PcChoices, programs: List<String>, hasFix: Boolean,
    onChange: (PcChoices) -> Unit, onProgram: () -> Unit, onReset: () -> Unit, onClose: () -> Unit,
) {
    val sizes = rememberSizes(game, choices)
    val view = LocalView.current
    val limits = remember(view) { PcChoices.limits(view.display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 60f) }
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    var unreal by remember(game.key) { mutableStateOf(false) }
    var makesFrames by remember { mutableStateOf(choices.generate) }
    LaunchedEffect(game.key) {
        unreal = app.windowsGames.unreal(game)
        makesFrames = withContext(Dispatchers.IO) { DeviceGpu.makesFrames(app) }
    }
    var args by remember(choices.args) { mutableStateOf(choices.args) }
    val wrong = splitArgs(args) == null
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(game.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                SharedSettingsPart(game, choices)
                Setting(R.string.pcs_size, R.string.pcs_size_help) {
                    if (sizes != null) {
                        PickChip(stringResource(R.string.pcs_size_auto, sizes.second.shown()), choices.size.isEmpty(), reveal = false) { onChange(choices.copy(size = "")) }
                        sizes.first.forEach { s -> PickChip(s.shown(), choices.size == s.toString(), reveal = false) { onChange(choices.copy(size = s.toString())) } }
                    }
                }
                Setting(R.string.pcs_limit, R.string.pcs_limit_help) {
                    PickChip(stringResource(R.string.pcs_limit_none), choices.limit != PcChoices.STEADY && choices.limit !in limits, reveal = false) { onChange(choices.copy(limit = 0)) }
                    PickChip(stringResource(R.string.pcs_limit_steady), choices.limit == PcChoices.STEADY, reveal = false) { onChange(choices.copy(limit = PcChoices.STEADY)) }
                    limits.forEach { n -> PickChip(stringResource(R.string.pcs_limit_fps, n), choices.limit == n, reveal = false) { onChange(choices.copy(limit = n)) } }
                }
                if (unreal) Setting(R.string.pcs_details, R.string.pcs_details_help) {
                    listOf(
                        UnrealDetails.AUTO to R.string.pcs_details_auto, UnrealDetails.FULL to R.string.pcs_details_full,
                        UnrealDetails.LIGHTER to R.string.pcs_details_lighter, UnrealDetails.FASTEST to R.string.pcs_details_fastest,
                    ).forEach { (level, name) -> PickChip(stringResource(name), choices.details == level, reveal = false) { onChange(choices.copy(details = level)) } }
                }
                Setting(R.string.pcs_sharp, R.string.pcs_sharp_help) {
                    PickChip(stringResource(R.string.pcs_on), choices.sharp, reveal = false) { onChange(choices.copy(sharp = true)) }
                    PickChip(stringResource(R.string.pcs_off), !choices.sharp, reveal = false) { onChange(choices.copy(sharp = false)) }
                }
                if (makesFrames) Setting(R.string.pcs_generate, R.string.pcs_generate_help) {
                    PickChip(stringResource(R.string.pcs_off), !choices.generate, reveal = false) { onChange(choices.copy(generate = false)) }
                    PickChip(stringResource(R.string.pcs_on), choices.generate, reveal = false) { onChange(choices.copy(generate = true)) }
                }
                if (programs.isNotEmpty()) Setting(R.string.pcs_program, null) {
                    PickChip(programs.first().substringAfterLast('/'), true, reveal = false) { if (programs.size > 1) onProgram() }
                    if (programs.size > 1) PickChip(stringResource(R.string.pc_other_program), false, reveal = false, onClick = onProgram)
                }
                var arranging by remember { mutableStateOf(false) }
                val pad = remember(choices.pad) { PadProfile.read(choices.pad) }
                Setting(R.string.pcs_pad, R.string.pcs_pad_help) {
                    PickChip(stringResource(R.string.pcs_pad_plain), pad == PadProfile(), reveal = false) { onChange(choices.copy(pad = "")) }
                    PickChip(stringResource(R.string.pcs_pad_keyboard), pad == PadProfile.KEYBOARD, reveal = false) { onChange(choices.copy(pad = PadProfile.KEYBOARD.write())) }
                    PickChip(stringResource(R.string.pcs_pad_own), pad != PadProfile() && pad != PadProfile.KEYBOARD, reveal = false) { arranging = true }
                }
                if (arranging) PadProfileScreen(game.title, pad, { onChange(choices.copy(pad = it.write())) }) { arranging = false }
                if (app.windowsGames.canHaveSteam(game)) Setting(R.string.pcs_steam, R.string.pcs_steam_help) {
                    listOf(PcChoices.STEAM_AUTO to R.string.pcs_details_auto, PcChoices.STEAM_ON to R.string.pcs_on, PcChoices.STEAM_OFF to R.string.pcs_off)
                        .forEach { (steam, name) -> PickChip(stringResource(name), choices.steam == steam, reveal = false) { onChange(choices.copy(steam = steam)) } }
                }
                if (app.windowsGames.canSignInToEpic(game)) Setting(R.string.pcs_epic, R.string.pcs_epic_help) {
                    PickChip(stringResource(R.string.pcs_on), choices.epic, reveal = false) { onChange(choices.copy(epic = true)) }
                    PickChip(stringResource(R.string.pcs_off), !choices.epic, reveal = false) { onChange(choices.copy(epic = false)) }
                }
                if (hasFix) Setting(R.string.pcs_fix, R.string.pcs_fix_help) {
                    PickChip(stringResource(R.string.pcs_fix_on), choices.fix, reveal = false) { onChange(choices.copy(fix = true)) }
                    PickChip(stringResource(R.string.pcs_fix_off), !choices.fix, reveal = false) { onChange(choices.copy(fix = false)) }
                }
                var older by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { older = app.windowsGames.olderDxvk() }
                if (older) Setting(R.string.pcs_d3d, R.string.pcs_d3d_help) {
                    PickChip(stringResource(R.string.pcs_d3d_dxvk), !choices.plainD3d, reveal = false) { onChange(choices.copy(plainD3d = false)) }
                    PickChip(stringResource(R.string.pcs_d3d_wine), choices.plainD3d, reveal = false) { onChange(choices.copy(plainD3d = true)) }
                }
                Setting(R.string.pcs_cpu, R.string.pcs_cpu_help) {
                    PickChip(stringResource(R.string.pcs_off), !choices.fastCpu, reveal = false) { onChange(choices.copy(fastCpu = false)) }
                    PickChip(stringResource(R.string.pcs_on), choices.fastCpu, reveal = false) { onChange(choices.copy(fastCpu = true)) }
                }
                Setting(R.string.pcs_crash, R.string.pcs_crash_help) {
                    PickChip(stringResource(R.string.pcs_off), !choices.crashFix, reveal = false) { onChange(choices.copy(crashFix = false)) }
                    PickChip(stringResource(R.string.pcs_on), choices.crashFix, reveal = false) { onChange(choices.copy(crashFix = true)) }
                }
                OutlinedTextField(
                    args,
                    onValueChange = { text ->
                        args = text.replace('\n', ' ')
                        if (splitArgs(args) != null) onChange(choices.copy(args = args))
                    },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, isError = wrong,
                    label = { Text(stringResource(R.string.pcs_args)) },
                    supportingText = { Text(stringResource(if (wrong) R.string.pcs_args_quote else R.string.pcs_args_help)) },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                )
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_close)) } },
        dismissButton = { TextButton(onClick = onReset, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pcs_reset)) } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Setting(title: Int, help: Int?, options: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = p.text)
        if (help != null) Text(stringResource(help), style = MaterialTheme.typography.bodySmall, color = p.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { options() }
    }
}
