package io.github.prayasj.portkraken.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.library.PcChoices
import io.github.prayasj.portkraken.core.library.SharedPcSetting
import io.github.prayasj.portkraken.core.library.SharedPcSettings
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** What others with this kind of device use for a game, and a way to send one's own. Nothing while there is neither. */
@Composable
internal fun SharedSettingsPart(game: PcGame, choices: PcChoices) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = context.applicationContext as PortKrakenApplication
    val off by app.sharedSettings.off.collectAsStateWithLifecycle()
    val found by produceState<SharedPcSetting?>(null, game.key) { app.sharedSettings.refresh(); value = app.sharedSettings.found(game) }
    val page by produceState<Uri?>(null, game.key, choices) { value = app.sharedSettings.page(game) }
    val one = found
    if (one == null && page == null) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.shs_title), style = MaterialTheme.typography.titleMedium, color = p.text)
        if (one != null) {
            val on = game.key !in off
            val told = listOfNotNull(
                if (one.height == 0) stringResource(R.string.shs_auto_size) else stringResource(R.string.shs_rows, one.height),
                when (one.limit) { 0 -> null; PcChoices.STEADY -> stringResource(R.string.pcs_limit_steady); else -> stringResource(R.string.pcs_limit_fps, one.limit) },
                if (one.generate) stringResource(R.string.pcs_generate) else null,
                if (one.fps > 0) stringResource(R.string.rep_fps, one.fps) else null,
            ).joinToString(", ")
            Text(stringResource(if (on && SharedPcSettings.untouched(choices)) R.string.shs_used else R.string.shs_not_used, told, one.gpu), style = MaterialTheme.typography.bodySmall, color = p.muted)
            OutlinedButton(onClick = { app.sharedSettings.use(game, !on) }, modifier = Modifier.focusRing()) { Text(stringResource(if (on) R.string.shs_stop else R.string.shs_use)) }
        }
        page?.let { url ->
            Text(stringResource(R.string.shs_send_help), style = MaterialTheme.typography.bodySmall, color = p.muted)
            OutlinedButton(onClick = { context.startSafely(Intent(Intent.ACTION_VIEW, url)) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.shs_send)) }
        }
    }
}
