package io.github.prayasj.portkraken.ui

import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.produceState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.TextButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.wand.WandAnswers.Refusal
import io.github.prayasj.portkraken.core.wand.WandCheat
import io.github.prayasj.portkraken.core.wand.WandGame
import io.github.prayasj.portkraken.core.wand.WandTrainer
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import io.github.prayasj.portkraken.wand.WandException

/** The cheats Wand has for a game. Nothing for a game without any. */
@Composable
internal fun WandCheatsCard(game: PcGame) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val login by app.wand.login.collectAsStateWithLifecycle()
    val installed by app.windowsGames.games.collectAsStateWithLifecycle()
    var found by remember(game.key) { mutableStateOf<WandGame?>(null) }
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val picks by app.wandTrainers.chosen.collectAsStateWithLifecycle()
    val picked = picks[game.key]
    LaunchedEffect(game.key, game.key in installed, infos[game.key]?.steam, picked) { found = app.wandTrainers.find(game) }
    val barred by produceState(true, game.key) { value = app.wandTrainers.barred(game) }
    var searching by rememberSaveable(game.key) { mutableStateOf(false) }
    if (searching) WandSearch(game, picked) { searching = false }
    if (barred) return
    val offer = found
    if (offer == null) {
        Column(Modifier.fillMaxWidth().widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PageHeading(stringResource(R.string.cur_cheats_wand))
            PageList(listOf { PageRow(HugeIcons.Search, stringResource(R.string.wand_search), stringResource(R.string.wand_search_none), onClick = { searching = true }) })
        }
        return
    }
    val signedIn = login?.expired == false
    var open by remember(game.key) { mutableStateOf(false) }
    var account by remember { mutableStateOf(false) }
    val about = listOfNotNull(
        pluralStringResource(R.plurals.wand_cheats_count, offer.cheats, offer.cheats) + " \u2022 " + stringResource(if (signedIn) R.string.wand_cheats_see else R.string.wand_cheats_sign_in),
        if (offer.stores.none { it.startsWith("${game.source.id}:") }) stringResource(R.string.wand_cheats_other_copy) else null,
    ).joinToString("\n")
    Column(Modifier.fillMaxWidth().widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageHeading(stringResource(R.string.cur_cheats_wand))
        PageList(
            listOf(
                { PageRow(MingIcons.Magic, offer.name.ifEmpty { stringResource(R.string.wand_cheats_by) }, about, onClick = { if (signedIn) open = true else account = true }) },
                { PageRow(HugeIcons.Search, stringResource(R.string.wand_search), stringResource(if (picked != null) R.string.wand_search_picked else R.string.wand_search_other), onClick = { searching = true }) },
            ),
        )
    }
    if (account) GameSourcesDialog(SourcePane.WAND) { account = false }
    if (open) WandCheats(game, offer) { open = false }
}

/** Wand's list, by name: for a game it has under another name, or that was taken for another. */
@Composable
private fun WandSearch(game: PcGame, picked: String?, onClose: () -> Unit) {
    val p = LocalPalette.current
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    var query by rememberSaveable(game.key) { mutableStateOf(game.title) }
    val found by produceState<List<WandGame>?>(null, query) { value = app.wandTrainers.search(query) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.wand_search)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.wand_search_help), style = MaterialTheme.typography.bodySmall, color = p.muted)
                OutlinedTextField(query, { query = it.take(100) }, Modifier.fillMaxWidth(), singleLine = true)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(found.orEmpty(), key = { it.id }) { one ->
                        val about = pluralStringResource(R.plurals.wand_cheats_count, one.cheats, one.cheats) + " \u2022 " +
                            one.stores.map { it.substringBefore(':').replaceFirstChar(Char::uppercase) }.distinct().joinToString(", ")
                        PageRow(MingIcons.Magic, one.name, about, onClick = { app.wandTrainers.choose(game, one.id); onClose() })
                    }
                }
                if (found?.isEmpty() == true) Text(stringResource(R.string.wand_search_nothing), color = p.muted)
            }
        },
        confirmButton = { TextButton(onClick = onClose, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
        dismissButton = { if (picked != null) TextButton(onClick = { app.wandTrainers.choose(game, null); onClose() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.wand_search_auto)) } },
    )
}

/** All of them, by group. */
@Composable
private fun WandCheats(game: PcGame, offer: WandGame, onClose: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    var trainer by remember { mutableStateOf<WandTrainer?>(null) }
    var wrong by remember { mutableStateOf<Refusal?>(null) }
    var tries by remember { mutableIntStateOf(0) }
    LaunchedEffect(tries) {
        wrong = null
        try {
            trainer = app.wandTrainers.trainer(game, offer)
        } catch (e: WandException) {
            wrong = e.reason
        }
    }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(p.night).windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.widthIn(max = 900.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconButton(onClick = onClose, modifier = Modifier.focusRing()) { Icon(MingIcons.ArrowBack, contentDescription = stringResource(R.string.back)) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(game.title, style = MaterialTheme.typography.titleLarge, color = p.text)
                    Text(stringResource(R.string.wand_cheats_by), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
            }
            val here = trainer
            val no = wrong
            when {
                here != null -> CheatList(game, here, Modifier.widthIn(max = 900.dp).fillMaxWidth().weight(1f))
                no != null -> Column(Modifier.widthIn(max = 900.dp).fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    PageWarn(
                        stringResource(
                            when (no) {
                                Refusal.UNREACHABLE -> R.string.wand_err_unreachable
                                Refusal.SIGNED_OUT -> R.string.wand_expired
                                Refusal.NOT_FOUND -> R.string.wand_cheats_none
                                else -> R.string.wand_cheats_failed
                            },
                        ),
                    )
                    if (no != Refusal.SIGNED_OUT) PageList(listOf { PageRow(HugeIcons.Reload, stringResource(R.string.wand_cheats_again), onClick = { tries++ }, end = {}) })
                }
                else -> KrakenBusy(stringResource(R.string.one_moment))
            }
        }
    }
}

@Composable
private fun CheatList(game: PcGame, trainer: WandTrainer, modifier: Modifier) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    var on by remember(game.key) { mutableStateOf(app.windowsGames.choices(game).cheats) }
    LazyColumn(modifier, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp)) {
        if (trainer.runs) item {
            PageList(listOf {
                PageSwitchRow(MingIcons.Play, stringResource(R.string.wand_start), stringResource(R.string.wand_start_help), on) {
                    on = it
                    app.windowsGames.choose(game, app.windowsGames.choices(game).copy(cheats = it))
                }
            })
        } else item { PageNote(stringResource(R.string.wand_start_kind)) }
        if (trainer.notes.isNotEmpty()) item { PageNote(trainer.notes, Modifier.padding(top = 10.dp)) }
        trainer.groups.forEach { (group, cheats) ->
            item(key = "group $group") {
                Box(Modifier.padding(bottom = 8.dp)) { PageHeading(groupName(group)) }
            }
            itemsIndexed(cheats, key = { _, it -> it.id }) { i, it -> PageSegment(i == 0, i == cheats.lastIndex) { CheatRow(it) } }
        }
    }
}

@Composable
private fun CheatRow(cheat: WandCheat) {
    val none = cheat.control is WandCheat.Control.None
    // Focusable, so that a controller can move through the list.
    PageRow(
        cheatIcon(cheat.control), cheat.name, listOf(cheat.description, cheat.help).filter { it.isNotEmpty() }.distinct().joinToString("\n").ifEmpty { null },
        Modifier.restable().dimmed(none),
        end = { Text(kindOf(cheat.control), style = MaterialTheme.typography.labelMedium, color = LocalPalette.current.muted) },
    )
}

internal fun cheatIcon(control: WandCheat.Control): ImageVector = when (control) {
    WandCheat.Control.Switch -> MingIcons.Bolt
    is WandCheat.Control.Press -> HugeIcons.Tap
    is WandCheat.Control.Number -> MingIcons.Pencil
    is WandCheat.Control.Choice -> MingIcons.Rows
    WandCheat.Control.Shown -> MingIcons.Info
    is WandCheat.Control.None -> MingIcons.Warning
}

/** One row of a panel whose rows are a lazy list's items: the panel's ends are rounded, and a line is between each two. */
@Composable
internal fun PageSegment(first: Boolean, last: Boolean, row: @Composable () -> Unit) {
    val p = LocalPalette.current
    val top = if (first) 12.dp else 0.dp
    val bottom = if (last) 12.dp else 0.dp
    Column(Modifier.fillMaxWidth().background(p.surface, RoundedCornerShape(top, top, bottom, bottom))) {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(p.raised))
        row()
    }
}

/** For what only tells: a controller can rest on it, and so bring it into view. */
@Composable
internal fun Modifier.restable(): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    // Read out as one, as a row that can be pressed is.
    return consoleRing(focused, 12.dp).focusable(interactionSource = interaction).semantics(mergeDescendants = true) {}
}

/** Faded when [faded], without cutting off what is drawn around it. */
internal fun Modifier.dimmed(faded: Boolean): Modifier =
    if (faded) graphicsLayer { alpha = 0.55f; compositingStrategy = CompositingStrategy.ModulateAlpha } else this

@Composable
private fun kindOf(control: WandCheat.Control): String = when (control) {
    WandCheat.Control.Switch -> stringResource(R.string.wand_kind_switch)
    is WandCheat.Control.Press -> stringResource(R.string.wand_kind_press)
    is WandCheat.Control.Number ->
        if (control.min != null && control.max != null) "${WandTrainer.plain(control.min!!)} \u2013 ${WandTrainer.plain(control.max!!)}" else stringResource(R.string.wand_kind_number)
    is WandCheat.Control.Choice -> pluralStringResource(R.plurals.wand_kind_choice, control.options.size, control.options.size)
    WandCheat.Control.Shown -> stringResource(R.string.wand_kind_shown)
    is WandCheat.Control.None -> stringResource(if (control.broken) R.string.wand_kind_broken else R.string.wand_kind_unknown)
}

/** "player_stats" as "Player stats". */
internal fun groupName(group: String) = group.replace('_', ' ').replace('-', ' ').trim().replaceFirstChar { it.uppercase() }
