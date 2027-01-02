package app.amphora.sdk.internal.session

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.amphora.sdk.R
import app.amphora.ui.components.AmphoraButton
import app.amphora.ui.components.ButtonKind
import app.amphora.ui.components.ButtonSize
import app.amphora.ui.theme.Amphora

/** What can be done to the part picked on the on-screen controller, in the middle where no part is. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PadEditBar(ui: SessionUi, onMove: (Float, Float) -> Unit) {
    val colors = Amphora.colors
    val part = ui.padPicked
    val change = part?.let(ui.padLayout::of)
    Column(
        Modifier.padding(12.dp).widthIn(max = 300.dp).background(colors.surface, RoundedCornerShape(20.dp))
            // Held anywhere that isn't a button, it follows the finger.
            .pointerInput(Unit) {
                var from = Offset.Zero
                detectDragGestures(onDragStart = { from = it }) { change, _ ->
                    change.consume()
                    onMove(change.position.x - from.x, change.position.y - from.y)
                }
            }
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.amphora_pad_edit_title), style = MaterialTheme.typography.titleMedium, color = colors.text)
        Text(
            stringResource(if (part == null) R.string.amphora_pad_edit_help else R.string.amphora_pad_edit_picked),
            style = MaterialTheme.typography.bodySmall, color = colors.textMuted, textAlign = TextAlign.Center,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (part != null && change != null) {
                AmphoraButton(stringResource(R.string.amphora_pad_smaller), { SessionHost.resizePad(part, -STEP) }, size = ButtonSize.Compact, enabled = change.size > PadLayout.SMALLEST)
                AmphoraButton(stringResource(R.string.amphora_pad_bigger), { SessionHost.resizePad(part, STEP) }, size = ButtonSize.Compact, enabled = change.size < PadLayout.BIGGEST)
                AmphoraButton(
                    stringResource(if (change.hidden) R.string.amphora_pad_show else R.string.amphora_pad_hide),
                    { SessionHost.changePad(ui.padLayout.with(part, change.copy(hidden = !change.hidden))) }, size = ButtonSize.Compact,
                )
            }
            AmphoraButton(stringResource(R.string.amphora_pad_reset), { SessionHost.changePad(PadLayout()) }, size = ButtonSize.Compact, enabled = ui.padLayout.changes.isNotEmpty())
            AmphoraButton(stringResource(R.string.amphora_pad_done), { SessionHost.editPad(false) }, kind = ButtonKind.Primary, size = ButtonSize.Compact)
        }
    }
}

private const val STEP = 0.1f
