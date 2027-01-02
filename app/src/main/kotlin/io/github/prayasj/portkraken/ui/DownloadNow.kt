package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.install.InstallPhase
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.sources.WindowsGames
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** The download under way: its name, how far it is (null when not known) and its art. */
internal class DownloadNow(val name: String, val progress: Float?, val port: Port?, val art: List<String>)

/** The first thing downloading now, a port or a PC game; null when nothing is. */
@Composable
internal fun rememberDownloading(): DownloadNow? {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val manager = rememberInstallManager()
    val phases by manager.phases.collectAsStateWithLifecycle()
    val files by app.gameDownloads.items.collectAsStateWithLifecycle()
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val ports = LocalBannerPorts.current
    val pcGames = rememberPcGames()
    for ((id, phase) in phases) {
        if (phase !is InstallPhase.Downloading) continue
        val port = ports.firstOrNull { it.id == id }
        return DownloadNow(port?.name ?: manager.label(id), phase.progress, port, port?.art?.backdrops.orEmpty() + port?.art?.covers.orEmpty())
    }
    for (item in files.values) {
        val status = item.status as? GameDownloads.Status.Running ?: continue
        val key = item.key.removePrefix(WindowsGames.PREFIX)
        val port = ports.firstOrNull { it.id == item.key }
        val game = pcGames[key]
        val total = status.total
        return DownloadNow(
            game?.title ?: port?.name ?: manager.label(item.key), if (total != null && total > 0) (status.bytes.toFloat() / total).coerceIn(0f, 1f) else null, port,
            listOfNotNull(infos[key]?.hero?.ifEmpty { null }) + game?.covers.orEmpty() + port?.art?.backdrops.orEmpty(),
        )
    }
    return null
}

private fun percent(progress: Float?) = progress?.let { "${(it * 100).toInt()}%" } ?: "\u2026"

/** In the library's header while something downloads: how far it is, and the way to Activity. */
@Composable
internal fun DownloadKey() {
    val now = rememberDownloading() ?: return
    val p = LocalPalette.current
    val open = LocalOpenDownloads.current
    val label = stringResource(R.string.phase_downloading) + " " + percent(now.progress)
    Box(Modifier.focusRing(ChipShape).background(p.accent, ChipShape).clickable(role = Role.Button, onClickLabel = label, onClick = open).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Text(percent(now.progress), style = MaterialTheme.typography.titleSmall, color = p.onAccent)
    }
}
