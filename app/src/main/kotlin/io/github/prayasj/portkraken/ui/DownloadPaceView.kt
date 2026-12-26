package io.github.prayasj.portkraken.ui

import android.content.Context
import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.download.DownloadMeter
import io.github.prayasj.portkraken.core.download.DownloadPace
import io.github.prayasj.portkraken.ui.theme.LocalPalette

internal fun speedText(context: Context, bytes: Long): String = context.getString(R.string.pace_speed, Formatter.formatShortFileSize(context, bytes))

/** "About 1 h 5 min left"; nobody needs the seconds. */
internal fun leftText(context: Context, seconds: Long): String {
    val minutes = (seconds + 30) / 60
    return when {
        seconds < 60 -> context.getString(R.string.pace_left_soon)
        minutes < 60 -> context.getString(R.string.pace_left_min, minutes.toInt())
        else -> context.getString(R.string.pace_left_hours, (minutes / 60).toInt(), (minutes % 60).toInt())
    }
}

/** How much is there, how long the rest takes, and how fast it comes and is written. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PaceNumbers(bytes: Long, total: Long?, pace: DownloadPace?, modifier: Modifier = Modifier, graph: Boolean = true) {
    val context = LocalContext.current
    val p = LocalPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            listOfNotNull(
                Formatter.formatShortFileSize(context, bytes) + (total?.let { " / " + Formatter.formatShortFileSize(context, it) } ?: ""),
                pace?.secondsLeft?.let { leftText(context, it) },
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = p.muted,
        )
        if (pace == null) return@Column
        if (graph && pace.history.size > 2) PaceGraph(pace)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((name, speed) in listOf(R.string.pace_network to pace.network, R.string.pace_peak to pace.peak, R.string.pace_disk to pace.disk)) {
                Column {
                    Text(context.getString(name), style = MaterialTheme.typography.labelMedium, color = p.muted)
                    Text(speedText(context, speed), style = MaterialTheme.typography.titleSmall, color = p.text, maxLines = 1)
                }
            }
        }
    }
}

/** The network's speed over the last minute. The numbers below it say the same to a screen reader. */
@Composable
private fun PaceGraph(pace: DownloadPace) {
    val p = LocalPalette.current
    Canvas(Modifier.fillMaxWidth().height(44.dp).clearAndSetSemantics {}) {
        val top = pace.history.max().coerceAtLeast(1)
        val step = size.width / (DownloadMeter.POINTS - 1)
        val from = size.width - step * (pace.history.size - 1)
        val room = size.height - 4.dp.toPx()
        val line = Path()
        pace.history.forEachIndexed { i, speed ->
            val at = Offset(from + step * i, size.height - 2.dp.toPx() - room * speed / top)
            if (i == 0) line.moveTo(at.x, at.y) else line.lineTo(at.x, at.y)
        }
        val area = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(from, size.height); close() }
        drawPath(area, p.accent, alpha = 0.18f)
        drawPath(line, p.accent, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
