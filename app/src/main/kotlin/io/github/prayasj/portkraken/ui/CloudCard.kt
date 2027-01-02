package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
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

/** An installed game's saves here and in its store's cloud. */
@Composable
internal fun CloudCard(game: PcGame, quiet: Boolean = false) {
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
    val working = now.work != null && now.work != Work.LOOKING
    val free = now.work == null
    Column(Modifier.fillMaxWidth().widthIn(max = 900.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        PageHeading(stringResource(R.string.cloud_title, store))
        PageList(buildList {
            add {
                val icon = when {
                    working -> MingIcons.Refresh
                    now.trouble != null -> HugeIcons.Warning
                    state == State.SAME -> MingIcons.CircleCheck
                    else -> MingIcons.Info
                }
                PageRow(icon, stringResource(told, store))
            }
            if (working || asking != null) return@buildList
            // Over saves that went on by themselves, only after a second word.
            if (now.get > 0) add {
                SaveRow(MingIcons.Download, stringResource(R.string.cloud_get, store), stringResource(R.string.cur_saves_get_help), free) {
                    if (state == State.CLOUD_NEWER) app.cloudSaves.get(game) else asking = Work.GETTING
                }
            }
            if (now.send > 0) add {
                SaveRow(MingIcons.CircleUp, stringResource(R.string.cloud_send, store), stringResource(R.string.cur_saves_send_help), free) {
                    if (state == State.HERE_NEWER) app.cloudSaves.send(game) else asking = Work.SENDING
                }
            }
            if (now.trouble != null) add {
                SaveRow(MingIcons.Refresh, stringResource(R.string.wand_cheats_again), stringResource(R.string.cur_saves_again_help), free) { app.cloudSaves.look(game) }
            }
            if (now.copies > 0) add {
                SaveRow(HugeIcons.Restore, stringResource(R.string.cloud_undo), stringResource(R.string.cur_saves_undo_help), free) { app.cloudSaves.undo(game) }
            }
        })
        if (!working) asking?.let { what ->
            PageWarn(stringResource(if (what == Work.GETTING) R.string.cloud_get_sure else R.string.cloud_send_sure, store))
            PageButtons {
                PageButton(
                    stringResource(if (what == Work.GETTING) R.string.cloud_get else R.string.cloud_send, store),
                    onClick = { asking = null; if (what == Work.GETTING) app.cloudSaves.get(game) else app.cloudSaves.send(game) },
                    modifier = Modifier.weight(1f), primary = true, enabled = free,
                )
                PageButton(stringResource(R.string.cancel), onClick = { asking = null }, modifier = Modifier.weight(1f))
            }
        }
    }
}
