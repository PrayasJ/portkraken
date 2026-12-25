package io.github.prayasj.portkraken.ui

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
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
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.sources.WindowsGames
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** Opens [PcGamesScreen], from the side rail. */
internal val LocalOpenPc = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * The player's Steam, GOG and Epic games that no port is for: installed whole from their store and
 * run by the Windows engine inside PortKraken.
 */
@Composable
internal fun PcGamesScreen(state: CatalogState, onBack: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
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
    val here by app.windowsGames.games.collectAsStateWithLifecycle()
    val shown = remember(games, source, query, here) {
        games.filter { (source == null || it.source == source) && (query.isBlank() || it.title.contains(query.trim(), ignoreCase = true)) }
            // What is on the device first.
            .sortedByDescending { it.key in here }
    }
    var open by remember { mutableStateOf<PcGame?>(null) }
    open?.let { GameDialog(it) { open = null } }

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
                EngineCard()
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

/** The engine on its way in, or what went wrong with it; nothing once it is ready. */
@Composable
private fun EngineCard() {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val engine by app.windowsGames.engine.collectAsStateWithLifecycle()
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    val job = downloads[WindowsGames.ENGINE_KEY]
    if (engine == WindowsGames.Engine.READY || (engine == WindowsGames.Engine.MISSING && job == null)) return
    Column(Modifier.fillMaxWidth().background(p.surface, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.pc_engine), style = MaterialTheme.typography.titleMedium, color = p.text)
        when {
            engine == WindowsGames.Engine.UNPACKING -> ShortWait(stringResource(R.string.pc_engine_unpacking))
            engine == WindowsGames.Engine.FAILED -> {
                Text(stringResource(R.string.pc_engine_failed), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                OutlinedButton(onClick = { app.windowsGames.getEngine() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.retry)) }
            }
            job != null -> DownloadProgress(context, job, stringResource(R.string.pc_engine_getting), stringResource(R.string.phase_paused), app.gameDownloads, job.key)
        }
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

/** A game: its size and Install, then its download, then Play. */
@Composable
private fun GameDialog(game: PcGame, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val windows = app.windowsGames
    val installed by windows.games.collectAsStateWithLifecycle()
    val plans by windows.plans.collectAsStateWithLifecycle()
    val engine by windows.engine.collectAsStateWithLifecycle()
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    val job = downloads[windows.jobKey(game)]
    val here = game.key in installed && job?.status == GameDownloads.Status.Done
    val getting = game.key in installed && job != null && !here
    val plan = plans[game.key]
    LaunchedEffect(game.key, here, getting) { if (!here && !getting) windows.ask(game) }
    var programs by remember(game.key) { mutableStateOf<List<String>?>(null) }
    LaunchedEffect(here) { if (here) programs = windows.programs(game) }
    var picking by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(game.title) },
        text = {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Cover(game, Modifier.width(120.dp))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    when {
                        deleting -> Text(stringResource(R.string.pc_delete_sure), color = p.text)
                        picking -> {
                            Text(stringResource(R.string.pc_pick_program), color = p.text)
                            programs.orEmpty().take(12).forEach { program ->
                                PickChip(program, program == programs?.firstOrNull()) {
                                    windows.choose(game, program)
                                    programs = listOf(program) + programs.orEmpty().filter { it != program }
                                    picking = false
                                }
                            }
                        }
                        here -> {
                            val list = programs
                            when {
                                list == null -> ShortWait(stringResource(R.string.one_moment))
                                list.isEmpty() -> Text(stringResource(R.string.pc_no_program), color = p.text)
                                else -> Text(stringResource(R.string.pc_starts_with, list.first().substringAfterLast('/')), color = p.muted, style = MaterialTheme.typography.bodyMedium)
                            }
                            EngineCard()
                        }
                        getting -> DownloadProgress(context, job!!, stringResource(R.string.pc_getting, storeName(game.source)), stringResource(R.string.phase_paused), app.gameDownloads, job.key)
                        plan is WindowsGames.Plan.Error -> Text(stringResource(plan.message), color = p.text)
                        plan is WindowsGames.Plan.Ready -> {
                            Text(stringResource(R.string.pc_size, sizeText(plan.bytes), storeName(game.source)), color = p.text)
                            if (engine != WindowsGames.Engine.READY) Text(
                                if (windows.canGetEngine) stringResource(R.string.pc_engine_with, sizeText(io.github.prayasj.portkraken.BuildConfig.WINDOWS_PACK_BYTES))
                                else stringResource(R.string.pc_engine_none),
                                style = MaterialTheme.typography.bodyMedium, color = p.muted,
                            )
                        }
                        else -> ShortWait(stringResource(R.string.pc_asking, storeName(game.source)))
                    }
                    if (!deleting && !picking) Text(stringResource(R.string.pc_may_not_run), style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
            }
        },
        confirmButton = {
            when {
                deleting -> Button(onClick = { windows.delete(game); onDismiss() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_delete)) }
                here -> Button(
                    onClick = {
                        val program = programs?.firstOrNull() ?: return@Button
                        scope.launch {
                            if (windows.play(context, game, program)) onDismiss()
                            else Toast.makeText(context, R.string.pc_cant_start, Toast.LENGTH_LONG).show()
                        }
                    },
                    enabled = !programs.isNullOrEmpty() && engine == WindowsGames.Engine.READY, modifier = Modifier.focusRing(),
                ) { Text(stringResource(R.string.pc_play)) }
                !getting && plan is WindowsGames.Plan.Ready -> Button(
                    onClick = { windows.install(game) }, enabled = engine == WindowsGames.Engine.READY || windows.canGetEngine, modifier = Modifier.focusRing(),
                ) { Text(stringResource(R.string.pc_install)) }
            }
        },
        dismissButton = {
            if (here && !deleting && !picking) {
                if (programs.orEmpty().size > 1) OutlinedButton(onClick = { picking = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_other_program)) }
                OutlinedButton(onClick = { deleting = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_delete)) }
            }
            TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pc_close)) }
        },
    )
}

private val STORES = listOf(FileSource.STEAM, FileSource.GOG, FileSource.EPIC)

private fun paneOf(source: FileSource) = when (source) {
    FileSource.STEAM -> SourcePane.STEAM
    FileSource.EPIC -> SourcePane.EPIC
    else -> SourcePane.GOG
}
