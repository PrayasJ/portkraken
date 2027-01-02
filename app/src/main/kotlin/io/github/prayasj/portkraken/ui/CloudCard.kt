package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.sources.WindowsGames
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.cloud.CloudPlan.State
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.sources.CloudSaves.Trouble
import io.github.prayasj.portkraken.sources.CloudSaves.Work
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** An installed game's saves here and in its store's cloud. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CloudCard(game: PcGame, quiet: Boolean = false) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val steam by app.steam.login.collectAsStateWithLifecycle()
    val epic by app.epic.login.collectAsStateWithLifecycle()
    val gog by app.gog.login.collectAsStateWithLifecycle()
    val signedIn = when (game.source) { FileSource.EPIC -> epic?.expired == false; FileSource.GOG -> gog?.expired == false; else -> steam?.expired == false }
    val store = storeName(game.source)
    val installed by app.windowsGames.games.collectAsStateWithLifecycle()
    // Saves are in the game's Windows, which can't be looked into without the engine.
    val engine by app.windowsGames.engine.collectAsStateWithLifecycle()
    if (!app.cloudSaves.has(game) || game.key !in installed || !signedIn || engine != WindowsGames.Engine.READY) return
    val all by app.cloudSaves.status.collectAsStateWithLifecycle()
    val now = all[game.key]
    // Also on the way back from the game.
    LifecycleResumeEffect(game.key) {
        app.cloudSaves.look(game)
        onPauseOrDispose {}
    }
    // The game takes a moment to close.
    LaunchedEffect(game.key, now?.trouble) { if (now?.trouble == Trouble.RUNNING) { kotlinx.coroutines.delay(3_000); app.cloudSaves.look(game) } }
    val state = now?.state
    // Nothing to say of a game without cloud saves.
    if (now == null || state == State.NOTHING || state == null && now.trouble == null) return
    // [quiet]: nothing while all is in step and nothing goes on.
    if (quiet && state == State.SAME && now.trouble == null && (now.work == null || now.work == Work.LOOKING)) return
    var asking by remember(game.key) { mutableStateOf<Work?>(null) }
    LaunchedEffect(state) { asking = null }
    Column(
        Modifier.fillMaxWidth().widthIn(max = 900.dp).background(p.surface, CardShape).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.cloud_title, store), style = MaterialTheme.typography.titleLarge, color = p.text)
        val told = when (now.work) {
            Work.LOOKING -> null
            Work.GETTING -> R.string.cloud_getting
            Work.SENDING -> R.string.cloud_sending
            Work.SYNCING -> R.string.cloud_syncing
            Work.UNDOING -> R.string.cloud_undoing
            null -> when (now.trouble) {
                Trouble.OFFLINE -> R.string.cloud_offline
                Trouble.SIGNED_OUT -> R.string.cloud_signed_out
                Trouble.RUNNING -> R.string.cloud_running
                Trouble.FAILED -> R.string.cloud_failed
                null -> null
            }
        } ?: when (state) {
            State.SAME -> R.string.cloud_same
            State.CLOUD_NEWER -> R.string.cloud_newer
            State.HERE_NEWER -> R.string.cloud_here_newer
            State.BOTH -> R.string.cloud_both
            State.STORE_ONLY -> R.string.cloud_store_only
            else -> R.string.one_moment
        }
        Text(stringResource(told, store), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        if (now.work != null && now.work != Work.LOOKING) return@Column
        val free = now.work == null
        asking?.let { what ->
            Text(stringResource(if (what == Work.GETTING) R.string.cloud_get_sure else R.string.cloud_send_sure, store), style = MaterialTheme.typography.bodyMedium, color = p.text)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { asking = null; if (what == Work.GETTING) app.cloudSaves.get(game) else app.cloudSaves.send(game) }, enabled = free, modifier = Modifier.focusRing()) {
                    Text(stringResource(if (what == Work.GETTING) R.string.cloud_get else R.string.cloud_send, store))
                }
                TextButton(onClick = { asking = null }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
            }
            return@Column
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Over saves that went on by themselves, only after a second word.
            if (now.get > 0) OutlinedButton(onClick = { if (state == State.CLOUD_NEWER) app.cloudSaves.get(game) else asking = Work.GETTING }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cloud_get, store)) }
            if (now.send > 0) OutlinedButton(onClick = { if (state == State.HERE_NEWER) app.cloudSaves.send(game) else asking = Work.SENDING }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cloud_send, store)) }
            if (now.trouble != null) OutlinedButton(onClick = { app.cloudSaves.look(game) }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.wand_cheats_again)) }
            if (now.copies > 0) TextButton(onClick = { app.cloudSaves.undo(game) }, enabled = free, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cloud_undo)) }
        }
    }
}
