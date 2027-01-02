package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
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
        // The numbers sit over the graph, each with the mark it is drawn as.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val shown = listOf(Triple(R.string.pace_network, pace.network, p.accent), Triple(R.string.pace_peak, pace.peak, p.text), Triple(R.string.pace_disk, pace.disk, DiskColor))
            for ((name, speed, mark) in shown) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(Modifier.size(width = 9.dp, height = if (name == R.string.pace_peak) 2.dp else 9.dp).background(mark, RoundedCornerShape(2.dp)))
                        Text(context.getString(name), style = MaterialTheme.typography.labelMedium, color = p.muted)
                    }
                    Text(speedText(context, speed), style = MaterialTheme.typography.titleSmall, color = p.text, maxLines = 1)
                }
            }
        }
        if (graph && pace.history.size > 2) PaceGraph(pace)
    }
}

internal val DiskColor = Color(0xFF0D9F8C)

/** The last minute: the network as bars, the disk as a line over them, the peak dashed across. The numbers above say the same to a screen reader. */
@Composable
private fun PaceGraph(pace: DownloadPace) {
    val p = LocalPalette.current
    // Only the network's history is measured; the disk's is gathered while the graph is on screen.
    val disk = remember { mutableStateListOf<Long>() }
    LaunchedEffect(pace.history, pace.disk) {
        disk.add(pace.disk)
        while (disk.size > pace.history.size) disk.removeAt(0)
    }
    Canvas(Modifier.fillMaxWidth().height(110.dp).clearAndSetSemantics {}) {
        val top = maxOf(pace.peak, pace.history.max(), disk.maxOrNull() ?: 0, 1) * 1.12f
        val step = size.width / DownloadMeter.POINTS
        fun y(speed: Long) = size.height - size.height * speed / top
        val from = size.width - step * pace.history.size
        pace.history.forEachIndexed { i, speed ->
            drawRect(p.accent, Offset(from + step * i + step * 0.1f, y(speed)), Size(step * 0.8f, size.height - y(speed)), alpha = 0.8f)
        }
        if (disk.size > 1) {
            val line = Path()
            disk.forEachIndexed { i, speed ->
                val x = size.width - step * (disk.size - i - 0.5f)
                if (i == 0) line.moveTo(x, y(speed)) else line.lineTo(x, y(speed))
            }
            drawPath(line, DiskColor, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawLine(p.text, Offset(0f, y(pace.peak)), Offset(size.width, y(pace.peak)), 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())))
    }
}
