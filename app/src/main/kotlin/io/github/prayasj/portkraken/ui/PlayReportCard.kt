package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.library.PlayReport
import io.github.prayasj.portkraken.core.library.PlayRun
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** How a game ran on this device: speed, heat and battery of the last time, and the times before. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlayReportCard(game: PcGame) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    var seen by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(game.key) { seen++; onPauseOrDispose {} }
    val report by produceState(PlayReport(emptyList()), game.key, seen) { value = app.windowsGames.report(game) }
    val last = report.runs.firstOrNull() ?: return
    var more by remember(game.key) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().widthIn(max = 900.dp).background(p.surface, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.rep_title), style = MaterialTheme.typography.titleLarge, color = p.text)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(34.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (last.fps > 0) Told(stringResource(R.string.rep_last), stringResource(R.string.rep_fps, last.fps), stringResource(R.string.rep_slow, last.slowFps))
            Told(stringResource(R.string.rep_time), playedText(last.seconds), agoText(last.started))
            if (last.heat > 0) Told(stringResource(R.string.rep_heat), "%.0f °C".format(last.heat), null)
            Told(stringResource(R.string.rep_battery), batteryText(last), if (last.watts > 0) "%.1f W".format(last.watts) else null)
            report.batteryHours?.let { Told(stringResource(R.string.rep_full), stringResource(R.string.rep_hours, it), null) }
        }
        if (report.runs.size > 1) {
            if (more) report.runs.drop(1).take(10).forEach { run ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    val told = listOfNotNull(playedText(run.seconds), if (run.fps > 0) stringResource(R.string.rep_fps, run.fps) else null, if (run.heat > 0) "%.0f °C".format(run.heat) else null, run.size)
                    Text(agoText(run.started), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                    Text(told.joinToString(" • "), style = MaterialTheme.typography.bodyMedium, color = p.text)
                }
            }
            TextButton(onClick = { more = !more }, modifier = Modifier.focusRing()) { Text(stringResource(if (more) R.string.rep_less else R.string.rep_more)) }
        }
    }
}

@Composable
private fun batteryText(run: PlayRun): String =
    if (run.charged) stringResource(R.string.rep_charging) else run.battery?.let { "$it %" } ?: stringResource(R.string.rep_unknown)

private fun playedText(seconds: Long): String = if (seconds < 3600) "${(seconds / 60).coerceAtLeast(1)} min" else "${seconds / 3600} h ${seconds % 3600 / 60} min"

@Composable
private fun Told(name: String, value: String, more: String?) {
    val p = LocalPalette.current
    Column {
        Text(name, style = MaterialTheme.typography.bodySmall, color = p.muted)
        Text(value, style = MaterialTheme.typography.titleMedium, color = p.text)
        if (more != null) Text(more, style = MaterialTheme.typography.bodySmall, color = p.muted)
    }
}

/** "5 minutes ago"; Android would say 0 minutes for what was just now. */
@Composable
internal fun agoText(time: Long): String =
    if (System.currentTimeMillis() - time < 60_000) stringResource(R.string.a_moment_ago) else android.text.format.DateUtils.getRelativeTimeSpanString(time).toString()
