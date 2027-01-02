package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import io.github.prayasj.portkraken.core.wand.TrainerStep
import androidx.compose.runtime.produceState
import io.github.prayasj.portkraken.core.wand.WandCheat
import io.github.prayasj.portkraken.core.wand.WandCheat.Control
import io.github.prayasj.portkraken.core.wand.WandLink.State
import io.github.prayasj.portkraken.core.wand.WandTrainer
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import io.github.prayasj.portkraken.ui.theme.PortKrakenTheme
import io.github.prayasj.portkraken.wand.WandSession
import kotlin.math.roundToInt

/** The cheats in the menu over the game. */
@Composable
internal fun WandPage(session: WandSession) = PortKrakenTheme {
    val p = LocalPalette.current
    val trainer by session.trainer.collectAsStateWithLifecycle()
    val state by session.state.collectAsStateWithLifecycle()
    val values by session.values.collectAsStateWithLifecycle()
    val refused by session.refused.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (state) {
            State.WAITING, State.LOADING -> {
                // Read again while it isn't up, so a trainer that is stuck says where.
                val progress by produceState(TrainerStep.STARTING to "", session) {
                    while (true) {
                        value = withContext(Dispatchers.IO) { session.progress() }
                        delay(1000)
                    }
                }
                PageNote(stringResource(R.string.wand_run_waiting))
                PageNote(
                    when (progress.first) {
                        TrainerStep.STARTING -> stringResource(R.string.wand_step_starting)
                        TrainerStep.NO_GAME -> stringResource(R.string.wand_step_no_game, progress.second)
                        TrainerStep.NOT_ENTERED -> stringResource(R.string.wand_step_not_entered)
                        TrainerStep.ENTERED -> stringResource(R.string.wand_step_entered)
                        TrainerStep.NO_SERVICE -> stringResource(R.string.wand_step_no_service)
                        TrainerStep.NO_ANSWER -> stringResource(R.string.wand_step_no_answer)
                    },
                )
            }
            State.READY -> Unit
            State.FAILED, State.CLOSED -> PageWarn(stringResource(R.string.wand_run_failed))
        }
        if (state == State.READY) trainer?.groups?.forEach { (group, cheats) ->
            PageHeading(groupName(group))
            PageList(cheats.map<WandCheat, @Composable () -> Unit> { { Cheat(it, values[it.target], it.id in refused) { value -> session.set(it, value) } } })
        }
    }
}

@Composable
private fun Cheat(cheat: WandCheat, value: Double?, refused: Boolean, onSet: (Double) -> Unit) {
    val p = LocalPalette.current
    val control = cheat.control
    val on = (value ?: 0.0) != 0.0
    val icon = cheatIcon(control)
    val help = cheat.help.ifEmpty { null }
    val under = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
    Column(Modifier.fillMaxWidth()) {
        when {
            cheat.usable && control == Control.Switch -> PageSwitchRow(icon, cheat.name, help, on) { onSet(if (on) 0.0 else 1.0) }
            cheat.usable && control is Control.Press -> PageRow(
                icon, cheat.name, help, onClick = { onSet(control.value) },
                end = { Text(stringResource(R.string.wand_run_do), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = p.accentText) },
            )
            else -> PageRow(
                icon, cheat.name, help, Modifier.dimmed(control is Control.None),
                end = {
                    when {
                        control is Control.None -> Text(stringResource(if (control.broken) R.string.wand_kind_broken else R.string.wand_kind_unknown), style = MaterialTheme.typography.labelMedium, color = p.muted)
                        !cheat.usable -> value?.let { Text(WandTrainer.plain(it), style = MaterialTheme.typography.titleSmall, color = p.text) }
                    }
                },
            )
        }
        if (refused) Text(stringResource(R.string.wand_run_refused), under, style = MaterialTheme.typography.bodySmall, color = p.alert)
        if (cheat.usable && (control is Control.Number || control is Control.Choice)) Column(under) {
            if (control is Control.Number) {
                if (control.slider) Range(control, value, onSet) else Number(control, value, onSet)
            } else if (control is Control.Choice) Choice(control, value, onSet)
        }
    }
}

@Composable
private fun Range(control: Control.Number, value: Double?, onSet: (Double) -> Unit) {
    val p = LocalPalette.current
    val now = control.fit(value ?: control.start).toFloat()
    var at by remember(now) { mutableFloatStateOf(now) }
    // In whole steps from the lower end.
    fun step(to: Float) = control.fit(control.min!! + ((to - control.min!!) / control.step).roundToInt() * control.step)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Slider(at, { at = it }, Modifier.weight(1f).focusRing(), valueRange = control.min!!.toFloat()..control.max!!.toFloat(), onValueChangeFinished = { onSet(short(step(at))) })
        Text(WandTrainer.plain(short(step(at))), style = MaterialTheme.typography.titleSmall, color = p.text)
    }
}

@Composable
private fun Number(control: Control.Number, value: Double?, onSet: (Double) -> Unit) {
    val now = value ?: control.start
    var typed by remember(now) { mutableStateOf(WandTrainer.plain(now)) }
    val number = typed.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    fun by(step: Double) {
        val new = short(control.fit((number ?: now) + step))
        typed = WandTrainer.plain(new)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PickChip("\u2212", false, reveal = false) { by(-control.step) }
        OutlinedTextField(
            typed, { typed = it.take(16) }, Modifier.weight(1f), singleLine = true, isError = number == null || control.fit(number) != number,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        )
        PickChip("+", false, reveal = false) { by(control.step) }
        PageButton(stringResource(if (control.adds) R.string.wand_run_add else R.string.wand_run_set), { number?.let { onSet(control.fit(it)) } }, Modifier.width(96.dp), enabled = number != null)
    }
}

/** One step at a time, as some have hundreds. */
@Composable
private fun Choice(control: Control.Choice, value: Double?, onSet: (Double) -> Unit) {
    val p = LocalPalette.current
    val set = control.options.indexOfFirst { it.second == (value ?: control.start) }
    var at by remember(set) { mutableIntStateOf(set) }
    fun by(step: Int) {
        at = (if (at < 0 && step < 0) 0 else at) + step
        at = at.mod(control.options.size)
        if (!control.confirm) onSet(control.options[at].second)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PickChip("\u2039", false, reveal = false) { by(-1) }
        Text(control.options.getOrNull(at)?.first ?: "\u2013", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = p.text, maxLines = 2)
        PickChip("\u203a", false, reveal = false) { by(1) }
        if (control.confirm) PageButton(
            stringResource(if (control.adds) R.string.wand_run_add else R.string.wand_run_set), { control.options.getOrNull(at)?.let { onSet(it.second) } },
            Modifier.width(96.dp), enabled = at >= 0,
        )
    }
}

/** Without the crumbs of adding up tenths. */
private fun short(value: Double) = Math.round(value * 1e6) / 1e6
