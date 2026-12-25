package io.github.kalasyan.recompa.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.kalasyan.recompa.R
import io.github.kalasyan.recompa.RecompaApplication
import io.github.kalasyan.recompa.core.sources.FileSource
import io.github.kalasyan.recompa.sources.GameNative
import io.github.kalasyan.recompa.sources.PcGame
import io.github.kalasyan.recompa.ui.theme.LocalPalette

/** Opens [PcGamesScreen], from the side rail. */
internal val LocalOpenPc = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * The player's Steam, GOG and Epic games that no port is for, to play them through GameNative, which
 * translates Windows games. PortKraken installs it and hands it the game.
 */
@Composable
internal fun PcGamesScreen(state: CatalogState, onBack: () -> Unit, onOpenTool: (PortItem) -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as RecompaApplication }
    val ready = state as? CatalogState.Ready
    val known by app.pcLibrary.known.collectAsStateWithLifecycle()
    val work by app.pcLibrary.work.collectAsStateWithLifecycle()
    val steam by app.steam.library.collectAsStateWithLifecycle()
    val gog by app.gog.library.collectAsStateWithLifecycle()
    val epic by app.epic.library.collectAsStateWithLifecycle()
    val stores = connectedSources().filter { it in STORES }
    LaunchedEffect(steam, gog, stores) { app.pcLibrary.refresh() }
    val games = remember(ready?.items, known, steam, gog, epic, stores) {
        if (ready == null) emptyList() else app.pcLibrary.withoutPort(ready.items.map { it.port }, known).filter { it.source in stores }
    }
    var source by rememberSaveable { mutableStateOf<FileSource?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }
    val shown = remember(games, source, query) {
        games.filter { (source == null || it.source == source) && (query.isBlank() || it.title.contains(query.trim(), ignoreCase = true)) }
    }
    val manager = rememberInstallManager()
    val revision by manager.revision.collectAsStateWithLifecycle()
    val runs = remember(revision) { GameNative.installed(context) }
    val tool = ready?.emulators?.firstOrNull { it.port.id == GameNative.TOOL }
    var open by remember { mutableStateOf<PcGame?>(null) }
    open?.let { GameDialog(it, runs, tool, onOpenTool) { open = null } }

    val side = if (isPortrait()) 16.dp else 36.dp
    LazyVerticalGrid(
        GridCells.Adaptive(if (isPortrait()) 132.dp else 156.dp),
        Modifier.fillMaxSize().background(p.night).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)),
        contentPadding = PaddingValues(start = side, end = side, top = 14.dp, bottom = 40.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "top", span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!isPortrait()) IconButton(onClick = onBack, modifier = Modifier.padding(end = 16.dp).focusRing()) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.pc_title), style = MaterialTheme.typography.headlineLarge, color = p.text)
                        Text(
                            if (games.isEmpty()) stringResource(R.string.pc_intro) else pluralStringResource(R.plurals.pc_count, games.size, games.size),
                            style = MaterialTheme.typography.bodyMedium, color = p.muted,
                        )
                    }
                    if (games.isNotEmpty() && !searching) IconButton(onClick = { searching = true }, modifier = Modifier.focusRing()) {
                        Icon(Icons.Filled.Search, contentDescription = stringResource(R.string.search))
                    }
                }
                if (searching) SearchField(query, { query = it }, { query = ""; searching = false }, {}, Modifier.fillMaxWidth())
                if (games.isNotEmpty() && tool != null && !runs) RunnerCard(tool, onOpenTool)
                if (stores.size > 1) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickChip(stringResource(R.string.pc_all), source == null) { source = null }
                    stores.forEach { s -> PickChip(storeName(s), source == s) { source = s } }
                }
                work?.let { w ->
                    if (w.failed) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.pc_failed), style = MaterialTheme.typography.bodyMedium, color = p.muted, modifier = Modifier.weight(1f))
                        OutlinedButton(onClick = { app.pcLibrary.refresh() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.retry)) }
                    } else if (games.isNotEmpty()) ShortWait(stringResource(R.string.pc_looking, w.done, w.total))
                }
            }
        }
        if (games.isEmpty()) item(key = "none", span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth().padding(top = 60.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val w = work
                when {
                    stores.isEmpty() -> {
                        Text(stringResource(R.string.pc_connect), style = MaterialTheme.typography.bodyLarge, color = p.muted)
                        Button(onClick = LocalOpenAccounts.current, modifier = Modifier.focusRing()) { Text(stringResource(R.string.accounts_title)) }
                    }
                    w != null && !w.failed -> KrakenBusy(stringResource(R.string.pc_looking, w.done, w.total))
                    ready == null -> KrakenBusy(stringResource(R.string.one_moment))
                    w == null -> Text(stringResource(R.string.pc_none), style = MaterialTheme.typography.bodyLarge, color = p.muted)
                }
            }
        }
        if (games.isNotEmpty() && shown.isEmpty()) item(key = "nothing", span = { GridItemSpan(maxLineSpan) }) {
            Text(stringResource(R.string.pc_no_match), style = MaterialTheme.typography.bodyLarge, color = p.muted)
        }
        items(shown, key = { it.key }, contentType = { "game" }) { GameTile(it, Modifier.animateItem()) { open = it } }
    }
}

/** GameNative isn't here yet: what it is, and the way to its page, which installs it. */
@Composable
private fun RunnerCard(tool: PortItem, onOpenTool: (PortItem) -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().background(p.surface, CardShape).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.pc_runner_title), style = MaterialTheme.typography.titleMedium, color = p.text)
            Text(stringResource(R.string.pc_runner_help), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        }
        Button(onClick = { onOpenTool(tool) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_runner_get)) }
    }
}

@Composable
private fun Cover(game: PcGame, modifier: Modifier) {
    val p = LocalPalette.current
    var here by remember(game.key) { mutableStateOf(false) }
    Box(modifier.aspectRatio(2f / 3f).clip(CoverShape).background(p.surface)) {
        // Its name stays when the store has no cover.
        if (!here) Text(game.title, style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 5, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.BottomStart).padding(12.dp))
        FallbackImage(game.covers, Modifier.matchParentSize(), contentDescription = game.title, waiting = CoverShape) { here = it }
    }
}

@Composable
private fun GameTile(game: PcGame, modifier: Modifier, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(modifier.consoleRing(focused, LocalPalette.current.corner).clickable(interaction, null, role = Role.Button, onClick = onClick)) {
        Cover(game, Modifier.fillMaxWidth())
        sourceIcon(paneOf(game.source))?.let {
            Icon(it, contentDescription = storeName(game.source), tint = Color.White,
                modifier = Modifier.padding(8.dp).background(sourceColor(paneOf(game.source)), TagShape).padding(5.dp).size(16.dp))
        }
    }
}

/** A game: what to do the first time, and Play. */
@Composable
private fun GameDialog(game: PcGame, runs: Boolean, tool: PortItem?, onOpenTool: (PortItem) -> Unit, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    fun said(ok: Boolean) = if (ok) onDismiss() else Toast.makeText(context, R.string.pc_cant_open, Toast.LENGTH_LONG).show()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(game.title) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Cover(game, Modifier.width(120.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!runs) Text(stringResource(R.string.pc_needs_runner), color = p.text)
                    else {
                        Text(stringResource(if (GameNative.takes(game)) R.string.pc_first_time else R.string.pc_epic, storeName(game.source)), color = p.text)
                        Text(stringResource(R.string.pc_may_not_run), style = MaterialTheme.typography.bodySmall, color = p.muted)
                    }
                }
            }
        },
        confirmButton = {
            if (runs) Button(onClick = { said(GameNative.play(context, game)) }, modifier = Modifier.focusRing()) {
                Text(stringResource(if (GameNative.takes(game)) R.string.pc_play else R.string.pc_open_runner))
            } else if (tool != null) Button(onClick = { onDismiss(); onOpenTool(tool) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_runner_get)) }
        },
        dismissButton = {
            if (runs && GameNative.takes(game)) OutlinedButton(onClick = { said(GameNative.open(context)) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_open_runner)) }
            else TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
        },
    )
}

private val STORES = listOf(FileSource.STEAM, FileSource.GOG, FileSource.EPIC)

private fun paneOf(source: FileSource) = when (source) {
    FileSource.STEAM -> SourcePane.STEAM
    FileSource.EPIC -> SourcePane.EPIC
    else -> SourcePane.GOG
}
