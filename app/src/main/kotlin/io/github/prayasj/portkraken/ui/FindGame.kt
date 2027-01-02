package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.library.GameInfo
import io.github.prayasj.portkraken.core.library.OwnClues
import io.github.prayasj.portkraken.core.library.StoreInfo
import io.github.prayasj.portkraken.sources.PcGame
import java.io.IOException
import kotlinx.coroutines.launch

/** For a game that doesn't come from Steam: which game it is there, looked up by the player when PortKraken didn't, or wrongly. */
@Composable
internal fun FindGame(game: PcGame, info: GameInfo) {
    var open by rememberSaveable(game.key) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.focusRing()) {
        Text(stringResource(if (info.steam == 0 && info.gog.isEmpty()) R.string.find_game_unknown else R.string.find_game_wrong))
    }
    if (open) FindGameDialog(game) { open = false }
}

@Composable
private fun FindGameDialog(game: PcGame, onDismiss: () -> Unit) {
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    val scope = rememberCoroutineScope()
    var text by rememberSaveable { mutableStateOf(OwnClues.plain(game.title).ifEmpty { game.title }) }
    var found by remember { mutableStateOf<List<StoreInfo.Found>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    // One question at a time; a failed one is said and can be asked again.
    fun ask(work: suspend () -> Unit) {
        if (busy) return
        busy = true
        failed = false
        scope.launch {
            try { work() } catch (_: IOException) { failed = true } catch (_: IllegalArgumentException) { failed = true } finally { busy = false }
        }
    }
    fun search() = ask { found = app.gameInfos.search(text.trim()) }
    fun choose(one: StoreInfo.Found?) = ask { app.gameInfos.choose(game, one); onDismiss() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.find_game_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.find_game_help), style = MaterialTheme.typography.bodyMedium)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(text, { text = it }, Modifier.weight(1f), singleLine = true)
                    OutlinedButton(onClick = { search() }, enabled = !busy && text.isNotBlank(), modifier = Modifier.focusRing()) { Text(stringResource(R.string.find_game_search)) }
                }
                if (busy) KrakenBusy(stringResource(R.string.one_moment))
                if (failed) Text(stringResource(R.string.find_game_failed), style = MaterialTheme.typography.bodyMedium)
                if (found?.isEmpty() == true) Text(stringResource(R.string.find_game_none), style = MaterialTheme.typography.bodyMedium)
                LazyColumn(Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(found.orEmpty(), key = { "${it.id}:${it.gog}" }) { one ->
                        Row(
                            Modifier.fillMaxWidth().focusRing().clickable(role = Role.Button) { choose(one) }.padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            FallbackImage(listOf(one.image), Modifier.width(96.dp).height(36.dp))
                            Column {
                                Text(one.name, style = MaterialTheme.typography.titleMedium)
                                Text(if (one.gog.isEmpty()) "Steam" else "GOG", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
        dismissButton = {
            if (app.gameInfos.choseOne(game)) TextButton(onClick = { choose(null) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.find_game_auto)) }
        },
    )
}
