package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.download.DownloadOptions
import io.github.prayasj.portkraken.core.download.DownloadPick
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import java.util.Locale

/** The language and the parts of a game that come with it, before it is installed. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DownloadPickDialog(game: PcGame, options: DownloadOptions, now: DownloadPick, onPick: (DownloadPick) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    var pick by remember { mutableStateOf(now) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(game.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (options.languages.size > 1) {
                    Text(stringResource(R.string.pick_language), style = MaterialTheme.typography.titleMedium, color = p.text)
                    // One that this game doesn't have means English.
                    val chosen = pick.language.takeIf { it in options.languages } ?: "en"
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        options.languages.forEach { code ->
                            PickChip(Locale.forLanguageTag(code).getDisplayName(Locale.ENGLISH), code == chosen, reveal = false) { pick = pick.copy(language = code) }
                        }
                    }
                    Text(stringResource(R.string.pick_language_help), style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
                if (options.parts.isNotEmpty()) {
                    Text(stringResource(R.string.pick_parts), style = MaterialTheme.typography.titleMedium, color = p.text)
                    options.parts.forEach { part ->
                        val on = part.id !in pick.without
                        CheckRow(on, { pick = pick.copy(without = if (on) pick.without + part.id else pick.without - part.id) }) {
                            Text(if (part.bytes > 0) "${part.name} (${sizeText(part.bytes)})" else part.name)
                        }
                    }
                    Text(stringResource(R.string.pick_parts_help), style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
            }
        },
        confirmButton = { Button(onClick = { if (pick != now) onPick(pick); onDismiss() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pick_done)) } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}
