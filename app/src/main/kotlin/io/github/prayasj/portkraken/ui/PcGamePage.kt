package io.github.prayasj.portkraken.ui

import io.github.prayasj.portkraken.core.cloud.CloudPlan
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.focusable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.CompositionLocalProvider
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
import io.github.prayasj.portkraken.core.library.PcHelp
import io.github.prayasj.portkraken.core.library.PcHelpFacts
import io.github.prayasj.portkraken.core.library.PcHelper
import io.github.prayasj.portkraken.core.library.PcStep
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

/** The wide art of a PC game; its cover when there is none, so that the top of its page is never bare. */
internal fun heroArt(game: PcGame, info: GameInfo?): List<String> =
    listOfNotNull(game.banner.ifEmpty { null }, info?.hero?.ifEmpty { null }, info?.shots?.firstOrNull()) + coversOf(game, info)

/**
 * Everything about a PC game: its art with the name on it, Install or Play beside favourite, its facts,
 * and the Play, Game and More tabs, laid out as a port's page is.
 */
@Composable
internal fun PcGamePage(game: PcGame, info: GameInfo?, onTag: (String) -> Unit, versions: @Composable () -> Unit = {}, onBack: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val portrait = isPortrait()
    var about by remember(game.key) { mutableStateOf<String?>(null) }
    LaunchedEffect(game.key, info?.steam, info?.gog) { if (info == null || info.steam == 0) app.gameInfos.first(game); if (info != null) about = app.gameInfos.description(game) }
    var trailer by remember { mutableStateOf<Trailer?>(null) }
    var picture by remember { mutableStateOf<Int?>(null) }
    BackHandler(onBack = onBack)
    val art = remember(info, game.covers, game.banner) { heroArt(game, info) }
    // What the player wrote about a game of theirs stands in for what a store says.
    val brought by app.ownGames.games.collectAsStateWithLifecycle()
    val written = brought.takeIf { game.source == FileSource.OWN }?.firstOrNull { it.id == game.id }?.about.orEmpty()
    val scroll = rememberScrollState()
    // What the tabs' lines ask of the keys above them.
    val settings = remember(game.key) { mutableStateOf(false) }
    val arranging = remember(game.key) { mutableStateOf(false) }
    val helping = remember(game.key) { mutableStateOf(false) }
    val choosingFiles = remember(game.key) { mutableStateOf(false) }
    CompositionLocalProvider(LocalLeaveGame provides onBack, LocalConfirmArt provides art) {
        val kind = listOfNotNull(storeName(game.source), info?.let(::pcSize)).joinToString(" · ")
        GameFrame(game.title, onBack, top = scroll, sub = kind, cover = { PcCover(game, info, it) }) {
            val side = gameSide()
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).dpadScroll(scroll)) {
                GameHero { at -> if (art.isNotEmpty()) FallbackImage(art, at, waiting = RectangleShape) else Box(at.background(p.surface)) }
                Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(start = side, end = side, bottom = 20.dp + LocalBarRoom.current)) {
                    val installed by app.windowsGames.games.collectAsStateWithLifecycle()
                    val jobs by app.gameDownloads.items.collectAsStateWithLifecycle()
                    // The options that work on the game's files, once those are all here.
                    val ready = game.key in installed && app.windowsGames.whole(game.key, jobs)
                    // A line is shown only when its screen has something to draw: these are what the cards ask.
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
                    val clouds by app.cloudSaves.status.collectAsStateWithLifecycle()
                    val cloudy = clouds[game.key]?.let { it.state != CloudPlan.State.NOTHING && (it.state != null || it.trouble != null) } == true
                    val shelves by app.pcMods.shelves.collectAsStateWithLifecycle()
                    val tables by app.ownCheats.all.collectAsStateWithLifecycle()
                    val options = listOfNotNull(
                        // Wand's list can be searched for any installed game that may have a trainer at all.
                        PcOption.CHEATS.takeIf { offer != null || modded || own && tables[game.key] != null },
                        PcOption.MODS.takeIf { modded && shelves[game.key] != null },
                        PcOption.SAVES.takeIf { plain && (saves[game.key] != null || cloudy) },
                        PcOption.FILES.takeIf { ready },
                    )
                    var chosen by rememberSaveable(game.key) { mutableStateOf<PageTab?>(null) }
                    val picked = chosen ?: if (ready || options.isNotEmpty()) PageTab.PLAY else PageTab.GAME
                    var opened by rememberSaveable(game.key) { mutableStateOf<PcOption?>(null) }
                    // How it ran is looked up again on the way back from the game.
                    var seen by remember { mutableIntStateOf(0) }
                    LifecycleResumeEffect(game.key) { seen++; onPauseOrDispose {} }
                    val ran by produceState(false, game.key, seen) { value = app.windowsGames.report(game).runs.isNotEmpty() }
                    val plans by app.windowsGames.plans.collectAsStateWithLifecycle()
                    val plan = plans[game.key] as? WindowsGames.Plan.Ready

                    versions()
                    val favorites by app.prefs.favorites.collectAsStateWithLifecycle()
                    Actions(game, settings, arranging, helping, choosingFiles, side = { SideKey({ app.prefs.toggleFavorite(game.key) }) { Heart(game.key in favorites) } }) {
                        FactChips(
                            listOfNotNull(
                                Fact(sourceIcon(paneOf(game.source)), storeName(game.source)),
                                (plan?.takeIf { game.key !in installed }?.let { sizeText(it.bytes) } ?: info?.let(::pcSize))?.let { Fact(MingIcons.Box, it) },
                                info?.takeIf { it.reviews >= PcFilter.ENOUGH_REVIEWS }?.let { Fact(MingIcons.Star, "${it.score}%") },
                            ),
                        )
                    }

                    // Made on every tab, so what a line opens stays open.
                    val (gameLines, moreLines) = pcLines(game, ready)
                    val playLines = buildList {
                        if (plain) {
                            add(ListLine(MingIcons.Tune, stringResource(R.string.pcs_open), stringResource(R.string.gp_settings_sub)) { settings.value = true })
                            add(ListLine(MingIcons.Pad, stringResource(R.string.gp_controller), stringResource(R.string.gp_controller_sub)) { arranging.value = true })
                            add(ListLine(HugeIcons.Stethoscope, stringResource(R.string.help_open), stringResource(R.string.help_open_sub)) { helping.value = true })
                        }
                        options.forEach { option ->
                            add(ListLine(option.icon, stringResource(option.title), option.help?.let { stringResource(it) }) { opened = option })
                        }
                    }
                    val infoLines = listOfNotNull(
                        if (info == null) null else ListLine(MingIcons.Info, stringResource(R.string.gp_about), stringResource(R.string.gp_about_sub)) { opened = PcOption.ABOUT },
                        if (plan?.options?.any != true || game.key in installed) null
                        else ListLine(MingIcons.Translate, stringResource(R.string.pick_open)) { choosingFiles.value = true },
                        if (!ran) null else ListLine(MingIcons.Speed, stringResource(R.string.gp_howran)) { opened = PcOption.HOWRAN },
                    ) + gameLines

                    PageTabs(picked) { chosen = it }
                    when (picked) {
                        PageTab.PLAY -> {
                            GameRows(playLines) { SteamProgressCard(game, art, divided = playLines.isNotEmpty()) }
                            // Only when the saves want something of the player; the rest is under Saves.
                            Column(Modifier.padding(top = 10.dp)) { CloudCard(game, quiet = true) }
                        }
                        PageTab.GAME -> {
                            GameRows(infoLines)
                            Column(Modifier.padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (game.source != FileSource.STEAM && info != null) FindGame(game, info)
                                StorePlayedCard(game)
                                if (info == null) KrakenBusy(stringResource(R.string.one_moment))
                                else if (written.isEmpty() && info.about.isEmpty() && about != null && about!!.isEmpty()) Text(stringResource(R.string.pcg_nothing), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                            }
                        }
                        PageTab.MORE -> GameRows(moreLines)
                    }
                    written.ifEmpty { info?.about.orEmpty() }.takeIf { it.isNotEmpty() }?.let { Description(it) }

                    opened?.let { option ->
                        ArtScreen(game.title, stringResource(option.title), { at -> FallbackImage(art, at) }, { opened = null }) {
                            when (option) {
                                PcOption.SAVES -> { CloudCard(game); PcSavesCard(game) }
                                PcOption.CHEATS -> {
                                    if (own && tables[game.key] != null) PageWarn(stringResource(R.string.och_help))
                                    WandCheatsCard(game)
                                    OwnCheatsCard(game)
                                }
                                PcOption.MODS -> PcModsCard(game)
                                PcOption.FILES -> GameFilesCard(game)
                                PcOption.HOWRAN -> PlayReportCard(game)
                                PcOption.ABOUT -> if (info != null) {
                                    val reads by app.windowsGames.read.collectAsStateWithLifecycle()
                                    AboutGame(info, about, reads[game.key]?.uses.orEmpty(), onTag, { trailer = it }, { picture = it })
                                }
                            }
                        }
                    }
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
                        ContentScale.Fit, waiting = RectangleShape)
                }
            }
        }
    }
}

/** A few words on the game under the lines; the gamepad can rest on them to bring them into view. */
@Composable
private fun Description(text: String) {
    Text(
        text, Modifier.padding(top = 12.dp).focusRing(GameShape).focusable(),
        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp), color = LocalPalette.current.muted,
    )
}

/** What the About screen holds: the facts, the videos and pictures, the whole text and the tags. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutGame(info: GameInfo, long: String?, uses: List<String>, onTag: (String) -> Unit, onTrailer: (Trailer) -> Unit, onPicture: (Int) -> Unit) {
    val p = LocalPalette.current
    Facts(info, uses)
    if (info.trailers.isNotEmpty() || info.shots.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.pcg_media), style = MaterialTheme.typography.titleLarge, color = p.text)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(info.trailers) { _, t -> Thumb(t.image, stringResource(R.string.pcg_trailer), t.name) { onTrailer(t) } }
            itemsIndexed(info.shots) { n, url -> Thumb(url, stringResource(R.string.pcg_picture, n + 1, info.shots.size), null) { onPicture(n) } }
        }
    }
    About(info.about, long)
    if (info.genres.isNotEmpty()) Text(info.genres.joinToString(" \u2022 "), style = MaterialTheme.typography.bodyMedium, color = p.muted)
    if (info.tags.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.pcg_tags), style = MaterialTheme.typography.titleLarge, color = p.text)
        Text(stringResource(R.string.pcg_tags_help), style = MaterialTheme.typography.bodySmall, color = p.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            info.tags.forEach { tag -> Tag(tag, Modifier.focusRing(TagShape).clickable(role = Role.Button) { onTag(tag) }.padding(vertical = 3.dp), p.surface) }
        }
    }
    if (info.about.isEmpty() && long != null && long.isEmpty()) Text(stringResource(R.string.pcg_nothing), style = MaterialTheme.typography.bodyLarge, color = p.muted)
}

/** The lines about a game that are not about playing it: those of the Game tab, and those of the More tab. */
@Composable
private fun pcLines(game: PcGame, here: Boolean): Pair<List<ListLine>, List<ListLine>> {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val scope = rememberCoroutineScope()
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val own = app.ownGames.games.collectAsStateWithLifecycle().value.takeIf { game.source == FileSource.OWN }?.firstOrNull { it.id == game.id }
    // An own game still to be installed has only its installer.
    val whole = here && (own == null || own.installer.isEmpty())
    var editing by rememberSaveable { mutableStateOf(false) }
    var giving by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var collecting by rememberSaveable { mutableStateOf(false) }
    if (collecting) CollectionsDialog(game.key) { collecting = false }
    if (editing) EditOwnGameScreen(game) { editing = false }
    if (giving) NearGiveDialog(game) { giving = false }
    if (exporting) FrontendDialog(game) { exporting = false }
    if (deleting) ConfirmDialog(stringResource(R.string.gp_delete_title, game.title), stringResource(if (own != null) R.string.own_delete_sure else R.string.pc_delete_sure), stringResource(R.string.pc_delete),
        onConfirm = { deleting = false; app.windowsGames.delete(game) }, onDismiss = { deleting = false })
    val pins = remember { canPinShortcuts(context) }
    val send = if (!whole || !app.nearby.canGive(game)) null else ListLine(MingIcons.Send, stringResource(R.string.near_send)) { giving = true }
    val more = listOfNotNull(
        if (!whole || !pins) null else ListLine(MingIcons.Pin, stringResource(R.string.action_shortcut)) { scope.launch { pinShortcut(context, game, coversOf(game, infos[game.key])) } },
        if (!whole) null else ListLine(MingIcons.Plugin, stringResource(R.string.frontend_add)) { exporting = true },
        ListLine(MingIcons.FolderStar, stringResource(R.string.action_collections)) { collecting = true },
        if (!whole || own == null) null else ListLine(MingIcons.Pencil, stringResource(R.string.own_edit)) { editing = true },
        if (!whole) null else ListLine(MingIcons.Trash, stringResource(R.string.pc_delete)) { deleting = true },
    )
    return listOfNotNull(send) to more
}

/** What opens on its own screen. */
private enum class PcOption(val title: Int, val icon: ImageVector, val help: Int? = null) {
    CHEATS(R.string.section_cheats, MingIcons.Magic, R.string.gp_cheats_sub),
    MODS(R.string.section_mods, MingIcons.Puzzle),
    SAVES(R.string.section_saves, MingIcons.SaveDisk, R.string.gp_cloud_sub),
    FILES(R.string.section_game_files, MingIcons.FolderOpen, R.string.files_sub),
    ABOUT(R.string.gp_about, MingIcons.Info),
    HOWRAN(R.string.gp_howran, MingIcons.Speed),
}

/** Over the whole screen, with a way out. */
@Composable
private fun Full(onClose: () -> Unit, content: @Composable () -> Unit) {
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            content()
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd).windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp).focusRing()) {
                Icon(MingIcons.Close, contentDescription = stringResource(R.string.pc_close))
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
            Icon(MingIcons.Play, contentDescription = null, tint = p.onAccent, modifier = Modifier.align(Alignment.Center).background(p.accent, ChipShape).padding(10.dp).size(28.dp))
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

/**
 * The main key with [side] beside it: Install, then the download under way, then Play. [facts] go
 * under it, and under those how the game is expected to run.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(
    game: PcGame, settings: MutableState<Boolean>, arranging: MutableState<Boolean>, helping: MutableState<Boolean>, choosingFiles: MutableState<Boolean>,
    side: @Composable () -> Unit, facts: @Composable () -> Unit,
) {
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
    if (choosingFiles.value && !here && !getting) (plan as? WindowsGames.Plan.Ready)?.let { ready ->
        DownloadPickDialog(game, ready.options, windows.pick(game), { windows.pick(game, it) }) { choosingFiles.value = false }
    }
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
    var choices by remember(game.key, here) { mutableStateOf(windows.choices(game)) }
    var help by remember(game.key) { mutableStateOf(windows.help(game)) }
    fun play(program: String) {
        val activity = host ?: return
        scope.launch {
            starting = true
            val started = try { windows.play(activity, game, program) } finally { starting = false }
            help = windows.help(game)
            if (!started) Toast.makeText(context, R.string.pc_cant_start, Toast.LENGTH_LONG).show()
        }
    }
    fun tryStep(step: PcStep) {
        val activity = host ?: return
        helping.value = false
        scope.launch {
            starting = true
            val started = try { windows.tryStep(activity, game, step) } finally { starting = false }
            help = windows.help(game)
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
    val helpFacts by produceState<PcHelpFacts?>(null, game.key, here, starting, choices, programs) {
        value = host?.takeIf { here }?.let { windows.helpFacts(it, game) }
    }
    val trouble = troubles[game.key]
    val steps = helpFacts?.let { PcHelper.steps(choices, it, trouble) }.orEmpty()
    fun tell(now: PcHelp) {
        windows.help(game, now)
        help = now
    }
    /** The player's settings were written: the page shows them, and the program they name. */
    suspend fun reread() {
        help = windows.help(game)
        choices = windows.choices(game)
        programs = windows.programs(game)
    }
    val helper = HelperActions(
        ready = !starting && engine == WindowsGames.Engine.READY,
        attempt = ::tryStep,
        skip = { tell(help.skip(it)) },
        keep = { host?.let { activity -> scope.launch { windows.keepStep(activity, game); windows.forget(game); helping.value = false; reread() } } },
        stop = { tell(help.stop()); windows.forget(game); helping.value = false },
        again = { tell(help.stop()) },
        undo = { windows.undoHelp(game); scope.launch { reread() } },
    )
    val tall = Modifier.heightIn(min = 50.dp)
    val bar: @Composable (@Composable RowScope.() -> Unit) -> Unit = { main ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) { main(); side() }
    }
    Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        when {
            no && !here && !getting -> {
                EngineCard()
                bar { Spacer(Modifier.weight(1f)) }
            }
            here && own != null && own.installer.isNotEmpty() -> {
                Text(stringResource(R.string.own_installer), style = MaterialTheme.typography.bodyLarge, color = p.text)
                bar {
                    Button(onClick = { play(own.installer) }, enabled = !starting && engine == WindowsGames.Engine.READY, modifier = Modifier.weight(1f).then(tall).focusRing()) { KeyLabel(MingIcons.PlayLine, stringResource(R.string.own_installer_start)) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = { windows.choose(game, own.installer); app.ownGames.isInstaller(game, "") }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.own_installer_not)) }
                    OutlinedButton(onClick = { deleting = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_delete)) }
                }
                if (starting) ShortWait(stringResource(R.string.pc_starting))
                EngineCard()
            }
            here -> {
                bar {
                    if (engine != WindowsGames.Engine.READY && engine != WindowsGames.Engine.GETTING && engine != WindowsGames.Engine.UNPACKING && windows.canGetEngine) {
                        Button(onClick = { windows.getEngine() }, modifier = Modifier.weight(1f).then(tall).focusRing()) { KeyLabel(MingIcons.Download, stringResource(R.string.pc_get_engine, sizeText(windows.engineBytes))) }
                    } else Button(
                        onClick = { programs?.firstOrNull()?.let(::play) },
                        enabled = !starting && !programs.isNullOrEmpty() && engine == WindowsGames.Engine.READY, modifier = Modifier.weight(1f).then(tall).focusRing(),
                    ) { KeyLabel(MingIcons.PlayLine, stringResource(R.string.pc_play)) }
                }
                if (remember(programs) { installed[game.key]?.let { app.pcMover.gone(it.dir) } == true }) Text(stringResource(R.string.storage_card_gone), style = MaterialTheme.typography.bodyMedium, color = p.alert)
                val fetched by windows.fetched.collectAsStateWithLifecycle()
                if (starting) ShortWait(fetched?.let { stringResource(R.string.pcp_getting, (it * 100).toInt()) } ?: stringResource(R.string.pc_starting))
                else if (help.trying != null && PcHelper.helps(trouble)) HelperAnswer(help, steps, trouble != null, helper)
                else trouble?.let { trouble ->
                    val size = rememberSizes(game, choices)
                    val smaller = size?.let { (all, auto) ->
                        val now = PcResolution.parse(choices.size) ?: PcResolution.parse(windows.lastSize(game)) ?: auto
                        all.firstOrNull { it.height < now.height }
                    }
                    val ways = trouble.ways(smaller != null, programs.orEmpty().size > 1, choices.fix && windows.needs(game) != null, windows.canHaveSteam(game) && choices.steam != PcChoices.STEAM_ON)
                    val helped = help.next(steps) != null
                    // The helper has the other ways, one at a time and taken back if they don't work.
                    TroubleCard(
                        trouble, if (helped) ways.filter { it == PcTrouble.Way.OTHER_PROGRAM || it == PcTrouble.Way.AGAIN } else ways, smaller,
                        onHelp = { helping.value = true }.takeIf { helped },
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
                if (programs?.isEmpty() == true) Text(stringResource(R.string.pc_no_program), style = MaterialTheme.typography.bodyMedium, color = p.muted)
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
                bar { Spacer(Modifier.weight(1f)) }
            }
            plan is WindowsGames.Plan.Error -> {
                Text(stringResource(plan.message), color = p.text)
                val openAccounts = LocalOpenAccounts.current
                val expired = accountExpired()
                bar {
                    if (expired) Button(onClick = openAccounts, modifier = Modifier.weight(1f).then(tall).focusRing()) { Text(stringResource(R.string.settings_sign_in_again)) }
                    else Button(onClick = { windows.ask(game) }, modifier = Modifier.weight(1f).then(tall).focusRing()) { Text(stringResource(R.string.retry)) }
                }
            }
            plan is WindowsGames.Plan.Ready -> {
                val can = engine == WindowsGames.Engine.READY || windows.canGetEngine
                bar {
                    Button(onClick = { windows.install(game) }, enabled = can, modifier = Modifier.weight(1f).then(tall).focusRing()) { KeyLabel(MingIcons.Download, stringResource(R.string.pc_install)) }
                }
                OutlinedButton(onClick = { taking = true }, enabled = can, modifier = Modifier.fillMaxWidth().focusRing()) { Text(stringResource(R.string.near_get)) }
                if (engine != WindowsGames.Engine.READY) Text(
                    if (windows.canGetEngine) stringResource(R.string.pc_engine_with, sizeText(windows.engineBytes)) else stringResource(R.string.pc_engine_none),
                    style = MaterialTheme.typography.bodyMedium, color = p.muted,
                )
            }
            else -> {
                bar { Button(onClick = {}, enabled = false, modifier = Modifier.weight(1f).then(tall).focusRing()) { KeyLabel(MingIcons.Download, stringResource(R.string.pc_install)) } }
                ShortWait(stringResource(R.string.pc_asking, storeName(game.source)))
            }
        }
        // The stack's own gap is enough over the chips, which bring theirs.
        Column { facts() }
        if (!no && chipNote != 0) Text(stringResource(chipNote), style = MaterialTheme.typography.bodySmall, color = p.muted)
        if (!no) outlook?.let { OutlookLine(it) }
        if (!no) CommunityPart(game, here)
        if (!no && outlook == null) Text(stringResource(R.string.pc_may_not_run), style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
    if (arranging.value) PadProfileScreen(game.title, remember(choices.pad) { PadProfile.read(choices.pad) }, { set(choices.copy(pad = it.write())) }) { arranging.value = false }
    if (settings.value) GameSettings(
        game, choices, programs.orEmpty(), hasFix = windows.needs(game) != null, onChange = ::set, onProgram = { picking = true },
        onReset = {
            windows.reset(game)
            choices = PcChoices()
            help = PcHelp()
            scope.launch { programs = windows.programs(game) }
        },
        onClose = { settings.value = false },
    )
    if (helping.value) HelperScreen(game, help, steps, trouble != null, helper, known = helpFacts != null) { helping.value = false }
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
    if (deleting) ConfirmDialog(stringResource(R.string.gp_delete_title, game.title), stringResource(if (own != null) R.string.own_delete_sure else R.string.pc_delete_sure), stringResource(R.string.pc_delete),
        onConfirm = { deleting = false; windows.delete(game) }, onDismiss = { deleting = false })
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
private fun TroubleCard(trouble: PcTrouble, ways: List<PcTrouble.Way>, smaller: PcResolution?, onHelp: (() -> Unit)?, onClose: () -> Unit, onWay: (PcTrouble.Way) -> Unit) {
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
            IconButton(onClick = onClose, modifier = Modifier.focusRing()) { Icon(MingIcons.Close, contentDescription = stringResource(R.string.pc_close), tint = p.muted) }
        }
        Text(stringResource(help), style = MaterialTheme.typography.bodyMedium, color = p.muted, modifier = Modifier.padding(end = 18.dp, bottom = 8.dp))
        FlowRow(Modifier.padding(end = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onHelp != null) Button(onClick = onHelp, modifier = Modifier.focusRing()) { Text(stringResource(R.string.help_try_settings)) }
            ways.forEachIndexed { i, way ->
                val label = when (way) {
                    PcTrouble.Way.SMALLER -> stringResource(R.string.pct_smaller, smaller?.shown().orEmpty())
                    PcTrouble.Way.OTHER_PROGRAM -> stringResource(R.string.pc_other_program)
                    PcTrouble.Way.WITHOUT_FIX -> stringResource(R.string.pct_without_fix)
                    PcTrouble.Way.WITH_STEAM -> stringResource(R.string.pct_with_steam)
                    PcTrouble.Way.AGAIN -> stringResource(R.string.pct_again)
                }
                if (i == 0 && onHelp == null) Button(onClick = { onWay(way) }, modifier = Modifier.focusRing()) { Text(label) }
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
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val info = infos[game.key]
    ArtScreen(game.title, stringResource(R.string.pcs_open), { at ->
        FallbackImage(heroArt(game, info), at)
    }, onClose) {
        var arranging by remember { mutableStateOf(false) }
        var typing by remember { mutableStateOf(false) }
        val pad = remember(choices.pad) { PadProfile.read(choices.pad) }
        var older by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { older = app.windowsGames.olderDxvk() }

        PageHeading(stringResource(R.string.pcs_picture))
        PageList(buildList {
            add {
                val all = sizes?.first.orEmpty()
                val auto = stringResource(R.string.pcs_details_auto)
                PagePickRow(
                    MingIcons.Desktop, stringResource(R.string.pcs_size),
                    listOf(stringResource(R.string.pcs_size_auto, sizes?.second?.shown().orEmpty())) + all.map { it.shown() },
                    all.indexOfFirst { it.toString() == choices.size } + 1, stringResource(R.string.pcs_size_short), stringResource(R.string.pcs_size_help),
                    value = if (choices.size.isEmpty()) auto else null,
                ) { i -> onChange(choices.copy(size = if (i == 0) "" else all[i - 1].toString())) }
            }
            add {
                val values = listOf(0, PcChoices.STEADY) + limits
                PagePickRow(
                    MingIcons.Speed, stringResource(R.string.pcs_limit),
                    listOf(stringResource(R.string.pcs_limit_none), stringResource(R.string.pcs_limit_steady)) + limits.map { stringResource(R.string.pcs_limit_fps, it) },
                    values.indexOf(choices.limit).coerceAtLeast(0), about = stringResource(R.string.pcs_limit_help),
                ) { onChange(choices.copy(limit = values[it])) }
            }
            if (unreal) add {
                val levels = listOf(
                    UnrealDetails.AUTO to R.string.pcs_details_auto, UnrealDetails.FULL to R.string.pcs_details_full,
                    UnrealDetails.LIGHTER to R.string.pcs_details_lighter, UnrealDetails.FASTEST to R.string.pcs_details_fastest,
                )
                PagePickRow(
                    MingIcons.Picture, stringResource(R.string.pcs_details), levels.map { stringResource(it.second) },
                    levels.indexOfFirst { it.first == choices.details }.coerceAtLeast(0), about = stringResource(R.string.pcs_details_help),
                ) { onChange(choices.copy(details = levels[it].first)) }
            }
            add { PageSwitchRow(MingIcons.Sparkle, stringResource(R.string.pcs_sharp), stringResource(R.string.pcs_sharp_short), choices.sharp) { onChange(choices.copy(sharp = it)) } }
            if (makesFrames) add {
                PageSwitchRow(MingIcons.Layers, stringResource(R.string.pcs_generate), stringResource(R.string.pcs_generate_short), choices.generate) { onChange(choices.copy(generate = it)) }
            }
        })

        PageHeading(stringResource(R.string.pcs_starting))
        PageList(buildList {
            if (programs.isNotEmpty()) add {
                PageRow(
                    MingIcons.Play, stringResource(R.string.pcs_program), programs.first().substringAfterLast('/'),
                    onClick = onProgram.takeIf { programs.size > 1 },
                )
            }
            add { PageRow(HugeIcons.Code, stringResource(R.string.pcs_args), choices.args.ifBlank { stringResource(R.string.pcs_args_short) }, onClick = { typing = true }) }
            add {
                PagePickRow(
                    MingIcons.Pad, stringResource(R.string.pcs_pad),
                    listOf(stringResource(R.string.pcs_pad_plain), stringResource(R.string.pcs_pad_keyboard), stringResource(R.string.pcs_pad_own)),
                    when (pad) { PadProfile() -> 0; PadProfile.KEYBOARD -> 1; else -> 2 }, about = stringResource(R.string.pcs_pad_help),
                ) {
                    when (it) {
                        0 -> onChange(choices.copy(pad = ""))
                        1 -> onChange(choices.copy(pad = PadProfile.KEYBOARD.write()))
                        else -> arranging = true
                    }
                }
            }
            add { PageSwitchRow(HugeIcons.Stethoscope, stringResource(R.string.pcs_crash), stringResource(R.string.pcs_crash_short), choices.crashFix) { onChange(choices.copy(crashFix = it)) } }
            if (hasFix) add {
                PagePickRow(
                    HugeIcons.Wrench, stringResource(R.string.pcs_fix), listOf(stringResource(R.string.pcs_fix_on), stringResource(R.string.pcs_fix_off)),
                    if (choices.fix) 0 else 1, about = stringResource(R.string.pcs_fix_help),
                ) { onChange(choices.copy(fix = it == 0)) }
            }
            if (app.windowsGames.canHaveSteam(game)) add {
                val ways = listOf(PcChoices.STEAM_AUTO to R.string.pcs_details_auto, PcChoices.STEAM_ON to R.string.pcs_on, PcChoices.STEAM_OFF to R.string.pcs_off)
                PagePickRow(
                    SteamIcon, stringResource(R.string.pcs_steam_beside), ways.map { stringResource(it.second) },
                    ways.indexOfFirst { it.first == choices.steam }.coerceAtLeast(0), stringResource(R.string.pcs_steam_short), stringResource(R.string.pcs_steam_help),
                ) { onChange(choices.copy(steam = ways[it].first)) }
            }
            if (app.windowsGames.canSignInToEpic(game)) add {
                PageSwitchRow(EpicIcon, stringResource(R.string.pcs_epic), stringResource(R.string.pcs_epic_help), choices.epic) { onChange(choices.copy(epic = it)) }
            }
        })

        PageHeading(stringResource(R.string.pcs_speed))
        PageList(buildList {
            add { PageSwitchRow(HugeIcons.Chip, stringResource(R.string.pcs_cpu), stringResource(R.string.pcs_cpu_short), choices.fastCpu) { onChange(choices.copy(fastCpu = it)) } }
            if (older) add {
                PagePickRow(
                    MingIcons.Layers, stringResource(R.string.pcs_d3d), listOf(stringResource(R.string.pcs_d3d_dxvk), stringResource(R.string.pcs_d3d_wine)),
                    if (choices.plainD3d) 1 else 0, about = stringResource(R.string.pcs_d3d_help),
                ) { onChange(choices.copy(plainD3d = it == 1)) }
            }
        })
        SharedSettingsPart(game, choices)

        if (arranging) PadProfileScreen(game.title, pad, { onChange(choices.copy(pad = it.write())) }) { arranging = false }
        if (typing) AlertDialog(
            onDismissRequest = { typing = false },
            title = { Text(stringResource(R.string.pcs_args)) },
            text = {
                OutlinedTextField(
                    args,
                    onValueChange = { text ->
                        args = text.replace('\n', ' ')
                        if (splitArgs(args) != null) onChange(choices.copy(args = args))
                    },
                    modifier = Modifier.fillMaxWidth(), singleLine = true, isError = wrong,
                    supportingText = { Text(stringResource(if (wrong) R.string.pcs_args_quote else R.string.pcs_args_help)) },
                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Done),
                )
            },
            confirmButton = { TextButton(onClick = { typing = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pcs_args_done)) } },
        )
        OutlinedButton(onClick = onReset, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pcs_reset)) }
    }
}

