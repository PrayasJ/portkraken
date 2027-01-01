package io.github.prayasj.portkraken.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.stats.ChipGame
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import kotlinx.coroutines.launch

/** What others with this graphics chip found for a game, and, once it is [here], a way to say it didn't work. */
@Composable
internal fun CommunityPart(game: PcGame, here: Boolean) {
    val context = LocalContext.current
    val app = context.applicationContext as PortKrakenApplication
    if (!app.stats.there) return
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val found by produceState<ChipGame?>(null, game.key) { value = app.stats.chipGame(game) }
    var said by remember(game.key) { mutableStateOf(app.stats.saidFailed(game)) }
    var telling by remember { mutableStateOf(false) }
    // Only a game that was started can have failed; asked again on the way back from it.
    var tried by remember(game.key) { mutableStateOf(false) }
    LifecycleResumeEffect(game.key) {
        tried = app.windowsGames.tried(game)
        onPauseOrDispose { }
    }
    Column(verticalArrangement = Arrangement.Top) {
        found?.let { others ->
            val worked = others.reports - others.failed
            if (worked > 0 && others.fps > 0) {
                Text(pluralStringResource(R.plurals.com_runs, worked, others.fps, worked), style = MaterialTheme.typography.bodySmall, color = p.text)
            }
            if (others.failed > 0) {
                Text(pluralStringResource(R.plurals.com_failed, others.failed, others.failed), style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
        }
        if (here && tried && app.stats.known(game)) {
            TextButton(
                onClick = {
                    said = true
                    scope.launch {
                        if (!app.stats.failed(game)) {
                            said = false
                            Toast.makeText(context, R.string.shs_share_failed, Toast.LENGTH_LONG).show()
                        }
                    }
                },
                enabled = !said, modifier = Modifier.focusRing(),
            ) { Text(stringResource(if (said) R.string.com_said else R.string.com_didnt_work)) }
            if (said) TextButton(onClick = { telling = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.prob_title)) }
        }
    }
    if (telling) ProblemDialog(game.title) { telling = false }
}
