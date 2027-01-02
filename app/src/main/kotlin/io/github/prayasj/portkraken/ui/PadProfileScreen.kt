package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.amphora.sdk.pad.GyroUse
import app.amphora.sdk.pad.PadAction
import app.amphora.sdk.pad.PadInput
import app.amphora.sdk.pad.PadProfile
import app.amphora.sdk.pad.StickUse
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** What every button, both sticks and turning the device do in one game. It counts from the game's next start. */
@Composable
internal fun PadProfileScreen(title: String, profile: PadProfile, onChange: (PadProfile) -> Unit, onDismiss: () -> Unit) {
    var picking by remember { mutableStateOf<PadInput?>(null) }
    val first = remember { FocusRequester() }
    val name = stringResource(R.string.pcs_pad)
    PageDialog(onDismissRequest = onDismiss) {
        LaunchedEffect(Unit) {
            delay(250)
            runCatching { first.requestFocus() }
        }
        // Opened over a game's settings, so no way to the downloads from here.
        PageScreen(name, onDismiss, first, downloads = false) {
            PageBanner(name, HugeIcons.Pad)
            PageBody {
                DrawnPad({ false })
                PageNote(stringResource(R.string.ppr_help, title))
                Presets(profile, onChange)
                val buttons: @Composable ColumnScope.() -> Unit = { Buttons(profile) { picking = it } }
                val sticks: @Composable ColumnScope.() -> Unit = { Sticks(profile, onChange) }
                if (LocalConfiguration.current.screenWidthDp >= 900) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1.2f), verticalArrangement = Arrangement.spacedBy(8.dp), content = buttons)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp), content = sticks)
                } else {
                    buttons()
                    sticks()
                }
            }
        }
    }
    picking?.let { input ->
        ActionPicker(input, profile.of(input), { onChange(profile.with(input, it)); picking = null }) { picking = null }
    }
}

/** As a controller, as keyboard and mouse, or the player's own. */
@Composable
private fun Presets(profile: PadProfile, onChange: (PadProfile) -> Unit) {
    val p = LocalPalette.current
    val plain = profile == PadProfile()
    val keys = profile == PadProfile.KEYBOARD
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(
            Triple(R.string.pcs_pad_plain, plain, PadProfile()),
            Triple(R.string.pcs_pad_keyboard, keys, PadProfile.KEYBOARD),
            // The player's own is what the rows under this make.
            Triple(R.string.pcs_pad_own, !plain && !keys, null),
        ).forEach { (label, picked, preset) ->
            Box(
                Modifier.weight(1f).fillMaxHeight().semantics { selected = picked }.pressable(10.dp, Role.RadioButton) { preset?.let(onChange) }
                    .background(if (picked) p.secondary else p.surface, ChipShape).heightIn(min = 40.dp).padding(horizontal = 8.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(label), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold), color = if (picked) p.onSecondary else p.muted, textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun Buttons(profile: PadProfile, onPick: (PadInput) -> Unit) {
    PageHeading(stringResource(R.string.ppr_buttons))
    val p = LocalPalette.current
    PageList(
        PadInput.entries.map { input ->
            val action = profile.of(input)
            val own = action != PadAction.Button(input)
            val label = stringResource(R.string.ctl_button, input.label)
            val value = if (own) actionName(action) else stringResource(R.string.ppr_stick)
            val row: @Composable () -> Unit = {
                PageRow(HugeIcons.Button, label, onClick = { onPick(input) }, end = { Value(value, if (own) p.accentText else p.muted) })
            }
            row
        },
    )
}

@Composable
private fun Value(text: String, color: Color) {
    Text(text, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = color)
}

/** What the sticks do, how fast the mouse goes, and aiming by turning the device. */
@Composable
private fun Sticks(profile: PadProfile, onChange: (PadProfile) -> Unit) {
    PageHeading(stringResource(R.string.ctl_sticks_aim))
    val leftName = stringResource(R.string.ppr_left)
    val rightName = stringResource(R.string.ppr_right)
    val uses = listOf(StickUse.STICK, StickUse.OTHER_STICK, StickUse.WASD, StickUse.ARROWS, StickUse.MOUSE)
    fun names(other: Int) = listOf(R.string.ppr_stick, other, R.string.ppr_wasd, R.string.ppr_arrows, R.string.ppr_mouse)
    val leftNames = names(R.string.ppr_right).map { stringResource(it) }
    val rightNames = names(R.string.ppr_left).map { stringResource(it) }
    val speeds = listOf(50, 75, 100, 150, 200, 300)
    val percents = speeds.map { stringResource(R.string.ppr_percent, it) }
    val mouseSpeed = stringResource(R.string.ppr_speed)
    val gyros = listOf(GyroUse.OFF, GyroUse.STICK, GyroUse.MOUSE)
    val gyroNames = listOf(R.string.pcs_off, R.string.ppr_gyro_stick, R.string.ppr_mouse).map { stringResource(it) }
    val gyro = stringResource(R.string.ppr_gyro)
    val whenTitle = stringResource(R.string.ppr_gyro_when)
    val whens = listOf(R.string.ppr_gyro_aims, R.string.ppr_gyro_always).map { stringResource(it) }
    val turning = stringResource(R.string.ppr_gyro_speed)
    val flip = stringResource(R.string.ppr_gyro_flip)
    PageList(
        buildList {
            add { PagePickRow(HugeIcons.Move, leftName, leftNames, uses.indexOf(profile.left)) { onChange(profile.copy(left = uses[it])) } }
            add { PagePickRow(HugeIcons.Move, rightName, rightNames, uses.indexOf(profile.right)) { onChange(profile.copy(right = uses[it])) } }
            if (profile.left == StickUse.MOUSE || profile.right == StickUse.MOUSE) {
                add { PagePickRow(HugeIcons.Cursor, mouseSpeed, percents, speeds.indexOf(profile.speed)) { onChange(profile.copy(speed = speeds[it])) } }
            }
            add { PagePickRow(HugeIcons.Reload, gyro, gyroNames, gyros.indexOf(profile.gyro)) { onChange(profile.copy(gyro = gyros[it])) } }
            if (profile.gyro != GyroUse.OFF) {
                add { PagePickRow(HugeIcons.Target, whenTitle, whens, if (profile.gyroAims) 0 else 1) { onChange(profile.copy(gyroAims = it == 0)) } }
                add { PagePickRow(HugeIcons.Speed, turning, percents, speeds.indexOf(profile.gyroSpeed)) { onChange(profile.copy(gyroSpeed = speeds[it])) } }
                add { PageSwitchRow(HugeIcons.Vertical, flip, null, profile.gyroFlipped) { onChange(profile.copy(gyroFlipped = it)) } }
            }
        },
    )
    PageNote(stringResource(R.string.ppr_gyro_help))
}

@Composable
private fun actionName(action: PadAction): String = when (action) {
    is PadAction.Button -> action.input.label
    is PadAction.Key -> PadAction.KEYS[action.code].orEmpty()
    is PadAction.Mouse -> stringResource(when (action.button) {
        PadAction.MouseButton.LEFT -> R.string.ppr_click_left
        PadAction.MouseButton.RIGHT -> R.string.ppr_click_right
        PadAction.MouseButton.MIDDLE -> R.string.ppr_click_middle
    })
    PadAction.WheelUp -> stringResource(R.string.ppr_wheel_up)
    PadAction.WheelDown -> stringResource(R.string.ppr_wheel_down)
    PadAction.Nothing -> stringResource(R.string.ppr_nothing)
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ActionPicker(input: PadInput, now: PadAction, onPick: (PadAction) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 640.dp).background(p.surface, CardShape).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(stringResource(R.string.ppr_pick, input.label), style = MaterialTheme.typography.titleLarge, color = p.text)
            Group(R.string.ppr_pad, PadInput.entries.map(PadAction::Button), now, onPick)
            Group(R.string.ppr_mouse, PadAction.MouseButton.entries.map(PadAction::Mouse) + PadAction.WheelUp + PadAction.WheelDown, now, onPick)
            Group(R.string.ppr_keys, PadAction.KEYS.keys.map(PadAction::Key), now, onPick)
            Group(null, listOf(PadAction.Nothing), now, onPick)
            TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Group(title: Int?, actions: List<PadAction>, now: PadAction, onPick: (PadAction) -> Unit) {
    val p = LocalPalette.current
    if (title != null) Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = p.muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { action -> PickChip(actionName(action), action == now, reveal = false) { onPick(action) } }
    }
}
