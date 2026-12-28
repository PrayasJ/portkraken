package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val told = when (state) {
            State.WAITING, State.LOADING -> R.string.wand_run_waiting
            State.READY -> null
            State.FAILED, State.CLOSED -> R.string.wand_run_failed
        }
        told?.let { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium, color = p.muted) }
        if (state == State.READY) trainer?.groups?.forEach { (group, cheats) ->
            Text(groupName(group), style = MaterialTheme.typography.titleSmall, color = p.accent, modifier = Modifier.padding(top = 6.dp))
            cheats.forEach { Cheat(it, values[it.target], it.id in refused) { value -> session.set(it, value) } }
        }
    }
}

@Composable
private fun Cheat(cheat: WandCheat, value: Double?, refused: Boolean, onSet: (Double) -> Unit) {
    val p = LocalPalette.current
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val control = cheat.control
    val on = (value ?: 0.0) != 0.0
    Column(
        Modifier.fillMaxWidth().consoleRing(focused, p.corner).background(p.surface, CardShape)
            .then(
                if (cheat.usable && control == Control.Switch) {
                    Modifier.semantics(mergeDescendants = true) { toggleableState = ToggleableState(on) }.clickable(interaction, null, role = Role.Switch) { onSet(if (on) 0.0 else 1.0) }
                } else Modifier,
            ).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(cheat.name, style = MaterialTheme.typography.titleSmall, color = if (control is Control.None) p.muted else p.text)
                if (cheat.help.isNotEmpty()) Text(cheat.help, style = MaterialTheme.typography.bodySmall, color = p.muted)
                if (refused) Text(stringResource(R.string.wand_run_refused), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            when {
                control is Control.None -> Text(stringResource(if (control.broken) R.string.wand_kind_broken else R.string.wand_kind_unknown), style = MaterialTheme.typography.labelMedium, color = p.muted)
                !cheat.usable -> value?.let { Text(WandTrainer.plain(it), style = MaterialTheme.typography.titleSmall, color = p.text) }
                control == Control.Switch -> KrakenSwitch(on)
                control is Control.Press -> OutlinedButton(onClick = { onSet(control.value) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.wand_run_do)) }
                else -> Unit
            }
        }
        if (cheat.usable) when (control) {
            is Control.Number -> if (control.slider) Range(control, value, onSet) else Number(control, value, onSet)
            is Control.Choice -> Choice(control, value, onSet)
            else -> Unit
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
        OutlinedButton(onClick = { number?.let { onSet(control.fit(it)) } }, enabled = number != null, modifier = Modifier.focusRing()) {
            Text(stringResource(if (control.adds) R.string.wand_run_add else R.string.wand_run_set))
        }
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
        if (control.confirm) OutlinedButton(onClick = { control.options.getOrNull(at)?.let { onSet(it.second) } }, enabled = at >= 0, modifier = Modifier.focusRing()) {
            Text(stringResource(if (control.adds) R.string.wand_run_add else R.string.wand_run_set))
        }
    }
}

/** Without the crumbs of adding up tenths. */
private fun short(value: Double) = Math.round(value * 1e6) / 1e6
