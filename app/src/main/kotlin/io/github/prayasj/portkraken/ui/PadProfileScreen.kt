package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PadProfileScreen(title: String, profile: PadProfile, onChange: (PadProfile) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var picking by remember { mutableStateOf<PadInput?>(null) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().background(p.night), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 752.dp).fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                ArtBanner(stringResource(R.string.pcs_pad), HugeIcons.Gear, Modifier.bleed(16.dp), onBack = onDismiss)
                Text(stringResource(R.string.ppr_help, title), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickChip(stringResource(R.string.pcs_pad_plain), profile == PadProfile(), reveal = false) { onChange(PadProfile()) }
                    PickChip(stringResource(R.string.pcs_pad_keyboard), profile == PadProfile.KEYBOARD, reveal = false) { onChange(PadProfile.KEYBOARD) }
                }
                DrawnPad({ false })
                KrakenPanel(Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.ppr_buttons), style = MaterialTheme.typography.titleMedium, color = p.text)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        PadInput.entries.forEach { input ->
                            val action = profile.of(input)
                            val own = action != PadAction.Button(input)
                            Row(
                                Modifier.focusRing().background(p.raised, ChipShape).clickable(role = Role.Button) { picking = input }.heightIn(min = 48.dp).padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(input.label, style = MaterialTheme.typography.titleSmall, color = p.text)
                                if (own) Text("\u2192  ${actionName(action)}", style = MaterialTheme.typography.titleSmall, color = p.accent)
                            }
                        }
                    }
                }
                KrakenPanel(Modifier.fillMaxWidth()) {
                    Stick(R.string.ppr_left, profile.left, true) { onChange(profile.copy(left = it)) }
                    Stick(R.string.ppr_right, profile.right, false) { onChange(profile.copy(right = it)) }
                    if (profile.left == StickUse.MOUSE || profile.right == StickUse.MOUSE) Speed(R.string.ppr_speed, profile.speed) { onChange(profile.copy(speed = it)) }
                }
                KrakenPanel(Modifier.fillMaxWidth()) {
                    Choice(R.string.ppr_gyro, R.string.ppr_gyro_help) {
                        listOf(GyroUse.OFF to R.string.pcs_off, GyroUse.STICK to R.string.ppr_gyro_stick, GyroUse.MOUSE to R.string.ppr_mouse)
                            .forEach { (use, name) -> PickChip(stringResource(name), profile.gyro == use, reveal = false) { onChange(profile.copy(gyro = use)) } }
                    }
                    if (profile.gyro != GyroUse.OFF) {
                        Choice(R.string.ppr_gyro_when, null) {
                            PickChip(stringResource(R.string.ppr_gyro_aims), profile.gyroAims, reveal = false) { onChange(profile.copy(gyroAims = true)) }
                            PickChip(stringResource(R.string.ppr_gyro_always), !profile.gyroAims, reveal = false) { onChange(profile.copy(gyroAims = false)) }
                        }
                        Speed(R.string.ppr_gyro_speed, profile.gyroSpeed) { onChange(profile.copy(gyroSpeed = it)) }
                        Choice(R.string.ppr_gyro_flip, null) {
                            PickChip(stringResource(R.string.pcs_off), !profile.gyroFlipped, reveal = false) { onChange(profile.copy(gyroFlipped = false)) }
                            PickChip(stringResource(R.string.pcs_on), profile.gyroFlipped, reveal = false) { onChange(profile.copy(gyroFlipped = true)) }
                        }
                    }
                }
            }
        }
    }
    picking?.let { input ->
        ActionPicker(input, profile.of(input), { onChange(profile.with(input, it)); picking = null }) { picking = null }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choice(title: Int, help: Int?, options: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = p.text)
        if (help != null) Text(stringResource(help), style = MaterialTheme.typography.bodySmall, color = p.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { options() }
    }
}

@Composable
private fun Stick(title: Int, use: StickUse, left: Boolean, onPick: (StickUse) -> Unit) = Choice(title, null) {
    listOf(
        StickUse.STICK to R.string.ppr_stick, StickUse.OTHER_STICK to if (left) R.string.ppr_right else R.string.ppr_left,
        StickUse.WASD to R.string.ppr_wasd, StickUse.ARROWS to R.string.ppr_arrows, StickUse.MOUSE to R.string.ppr_mouse,
    ).forEach { (one, name) -> PickChip(stringResource(name), use == one, reveal = false) { onPick(one) } }
}

@Composable
private fun Speed(title: Int, now: Int, onPick: (Int) -> Unit) = Choice(title, null) {
    listOf(50, 75, 100, 150, 200, 300).forEach { PickChip(stringResource(R.string.ppr_percent, it), now == it, reveal = false) { onPick(it) } }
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

@OptIn(ExperimentalLayoutApi::class)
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Group(title: Int?, actions: List<PadAction>, now: PadAction, onPick: (PadAction) -> Unit) {
    val p = LocalPalette.current
    if (title != null) Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = p.muted)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        actions.forEach { action -> PickChip(actionName(action), action == now, reveal = false) { onPick(action) } }
    }
}
