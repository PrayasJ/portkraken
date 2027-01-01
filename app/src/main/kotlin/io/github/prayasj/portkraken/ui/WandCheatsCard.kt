package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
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
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val login by app.wand.login.collectAsStateWithLifecycle()
    val installed by app.windowsGames.games.collectAsStateWithLifecycle()
    var found by remember(game.key) { mutableStateOf<WandGame?>(null) }
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    LaunchedEffect(game.key, game.key in installed, infos[game.key]?.steam) { found = app.wandTrainers.find(game) }
    val offer = found ?: return
    val signedIn = login?.expired == false
    var open by remember(game.key) { mutableStateOf(false) }
    var account by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth().widthIn(max = 900.dp).consoleRing(focused, p.corner).clip(CardShape).background(p.surface)
            .clickable(interaction, null, role = Role.Button) { if (signedIn) open = true else account = true }.padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(stringResource(R.string.wand_cheats), style = MaterialTheme.typography.titleLarge, color = p.text)
            Text(
                pluralStringResource(R.plurals.wand_cheats_count, offer.cheats, offer.cheats) + " \u2022 " + stringResource(if (signedIn) R.string.wand_cheats_see else R.string.wand_cheats_sign_in),
                style = MaterialTheme.typography.bodyMedium, color = p.muted,
            )
            if (offer.stores.none { it.startsWith("${game.source.id}:") }) {
                Text(stringResource(R.string.wand_cheats_other_copy), style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
        }
        Chevron()
    }
    if (account) GameSourcesDialog(SourcePane.WAND) { account = false }
    if (open) WandCheats(game, offer) { open = false }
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
                IconButton(onClick = onClose, modifier = Modifier.focusRing()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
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
                    Text(
                        stringResource(
                            when (no) {
                                Refusal.UNREACHABLE -> R.string.wand_err_unreachable
                                Refusal.SIGNED_OUT -> R.string.wand_expired
                                Refusal.NOT_FOUND -> R.string.wand_cheats_none
                                else -> R.string.wand_cheats_failed
                            },
                        ),
                        style = MaterialTheme.typography.bodyLarge, color = p.text,
                    )
                    if (no != Refusal.SIGNED_OUT) OutlinedButton(onClick = { tries++ }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.wand_cheats_again)) }
                }
                else -> KrakenBusy(stringResource(R.string.one_moment))
            }
        }
    }
}

@Composable
private fun CheatList(game: PcGame, trainer: WandTrainer, modifier: Modifier) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    var on by remember(game.key) { mutableStateOf(app.windowsGames.choices(game).cheats) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LazyColumn(modifier, contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (trainer.runs) item {
            Row(
                Modifier.fillMaxWidth().consoleRing(focused, p.corner).background(p.surface, CardShape)
                    .semantics(mergeDescendants = true) { toggleableState = ToggleableState(on) }
                    .clickable(interaction, null, role = Role.Switch) {
                        on = !on
                        app.windowsGames.choose(game, app.windowsGames.choices(game).copy(cheats = on))
                    }.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(stringResource(R.string.wand_start), style = MaterialTheme.typography.titleMedium, color = p.text)
                    Text(stringResource(R.string.wand_start_help), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
                KrakenSwitch(on)
            }
        } else item { Text(stringResource(R.string.wand_start_kind), style = MaterialTheme.typography.bodyMedium, color = p.muted, modifier = Modifier.padding(6.dp)) }
        if (trainer.notes.isNotEmpty()) item { Text(trainer.notes, style = MaterialTheme.typography.bodyMedium, color = p.text, modifier = Modifier.padding(6.dp)) }
        trainer.groups.forEach { (group, cheats) ->
            item(key = "group $group") {
                Text(groupName(group), style = MaterialTheme.typography.titleMedium, color = p.accent, modifier = Modifier.padding(start = 6.dp, top = 12.dp))
            }
            items(cheats, key = { it.id }) { CheatRow(it) }
        }
    }
}

@Composable
private fun CheatRow(cheat: WandCheat) {
    val p = LocalPalette.current
    // Focusable, so that a controller can move through the list.
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth().consoleRing(focused, p.corner).background(p.surface, CardShape).clickable(interaction, null) {}.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(cheat.name, style = MaterialTheme.typography.titleMedium, color = if (cheat.control is WandCheat.Control.None) p.muted else p.text)
            listOf(cheat.description, cheat.help).filter { it.isNotEmpty() }.distinct().forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = p.muted) }
        }
        Text(kindOf(cheat.control), style = MaterialTheme.typography.labelMedium, color = p.muted)
    }
}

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
