package io.github.prayasj.portkraken.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.material3.IconButton
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import io.github.prayasj.portkraken.sources.GameMover
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.catalog.DeliveryMode
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.sources.WindowsGames
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Opens [StorageScreen], from the settings. */
internal val LocalOpenStorage = androidx.compose.runtime.staticCompositionLocalOf<() -> Unit> { {} }

/** One game's room on the device: its app and the files downloaded for it. */
private class Taken(val id: String, val name: String, val item: PortItem?, val app: Long, val files: List<GameDownloads.Item>, pcSize: Long? = null, val onCard: Boolean = false) {
    val filesSize = pcSize ?: files.sumOf { it.plan.totalBytes ?: 0 }
    val total = app + filesSize
    val key get() = id.removePrefix(WindowsGames.PREFIX)
    /** A game for Windows: its files are the game itself. */
    val pc = id.startsWith(WindowsGames.PREFIX)
}

/** What is under [dir], each file once: a link isn't followed. */
private fun sizeOf(dir: java.io.File): Long {
    var all = 0L
    val waiting = ArrayDeque(listOf(dir))
    while (waiting.isNotEmpty()) for (file in waiting.removeLast().listFiles().orEmpty()) when {
        java.nio.file.Files.isSymbolicLink(file.toPath()) -> Unit
        file.isDirectory -> waiting += file
        else -> all += file.length()
    }
    return all
}

/** What each game takes up, the largest first, with a way to delete its files or uninstall it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StorageScreen(state: CatalogState, onBack: () -> Unit, onOpen: (PortItem) -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val manager = rememberInstallManager()
    val items = (state as? CatalogState.Ready)?.let { it.items }.orEmpty()
    val revision by manager.revision.collectAsStateWithLifecycle()
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    // Only a finished download is offered for deletion; one under way has its own Cancel.
    val done = downloads.values.filter { it.status == GameDownloads.Status.Done }
    LifecycleResumeEffect(manager) {
        manager.refresh()
        onPauseOrDispose { }
    }
    val pcMoves by app.pcMover.states.collectAsStateWithLifecycle()
    val pcHere by app.windowsGames.games.collectAsStateWithLifecycle()
    val moved = pcMoves.filterValues { it == GameMover.State.Done }.keys
    val card = remember(pcMoves) { app.pcMover.card() }
    val rows by produceState<List<Taken>?>(null, items, revision, done.map { it.key }, pcHere.keys, moved) {
        value = withContext(Dispatchers.IO) {
            val files = done.filter { !it.key.startsWith(io.github.prayasj.portkraken.mods.SteamWorkshop.PREFIX) && !it.key.startsWith(WindowsGames.PREFIX) }
                .groupBy { it.key.substringBefore('/') }
            // What a PC game really takes, with what it wrote and what was added to it.
            val pc = pcHere.filterKeys { app.windowsGames.whole(it) }.map { (key, here) ->
                val job = done.firstOrNull { it.key == WindowsGames.PREFIX + key }
                Taken(WindowsGames.PREFIX + key, job?.label ?: app.ownGames.games.value.firstOrNull { key == "own:${it.id}" }?.title ?: here.dir.name, null, 0, listOfNotNull(job), sizeOf(here.dir), app.pcMover.onCard(here.dir))
            }
            val known = items.map { it.port.id }.toSet()
            val installed = items.mapNotNull { item ->
                val size = manager.installedFork(item.port)?.let { manager.installedSize(item.port, it) } ?: 0
                val own = files[item.port.id].orEmpty()
                if (size == 0L && own.isEmpty()) null else Taken(item.port.id, item.port.name, item, size, own)
            }
            // Files of a port that left the catalog still take room.
            (installed + files.filterKeys { it !in known }.map { (id, own) -> Taken(id, own.first().label, null, 0, own) } + pc).sortedByDescending { it.total }
        }
    }
    val pcGames = rememberPcGames()
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val rest by produceState<List<Pair<Int, Long>>>(emptyList(), rows) {
        value = withContext(Dispatchers.IO) {
            fun at(path: String) = sizeOf(java.io.File(context.filesDir, path))
            listOf(
                R.string.storage_seg_windows to at("amphora/prefixes") + at("amphora/userdata") + at("amphora/templates"),
                R.string.storage_seg_engine to at("amphora/runtimes") + at("amphora/driver") + at("pc-parts"),
                R.string.storage_seg_saves to at("pc-saves"),
                R.string.storage_seg_temp to sizeOf(context.cacheDir),
            ).filter { it.second > 0 }
        }
    }
    val free = remember(rows) { app.storage.freeInternalBytes() }
    val size = remember { android.os.StatFs(context.filesDir.path).totalBytes }
    // The row showing what can be done with its game.
    var unfolded by rememberSaveable { mutableStateOf<String?>(null) }
    val moves by app.gameMover.states.collectAsStateWithLifecycle()
    var moving by rememberSaveable { mutableStateOf<String?>(null) }
    val pickPlace = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val key = moving
        moving = null
        val tree = result.data?.data
        if (key != null && tree != null && runCatching {
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.isSuccess) app.gameMover.move(key, tree)
    }
    var asking by remember { mutableStateOf<GameDownloads.Item?>(null) }
    asking?.let { item ->
        ConfirmDialog(
            stringResource(R.string.storage_move_title, item.label), stringResource(R.string.storage_move_text), stringResource(R.string.games_folder_pick),
            onConfirm = {
                moving = item.key
                asking = null
                runCatching {
                    pickPlace.launch(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION))
                }
            },
            onDismiss = { asking = null },
        )
    }
    val portrait = isPortrait()
    val side = if (portrait) 16.dp else 36.dp
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(Modifier.fillMaxSize().background(p.night).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack, modifier = Modifier.focusRequester(first).focusRing(CircleShape)) {
                Icon(MingIcons.ArrowBack, contentDescription = stringResource(R.string.back), tint = p.text)
            }
            Text(stringResource(R.string.storage_title), style = MaterialTheme.typography.titleLarge, color = p.text)
        }
        val list = rows
        val ring: @Composable () -> Unit = {
            if (list != null && free != null) {
                // A game on the SD card takes none of the device's room.
                val games = list.filter { !it.onCard }.sumOf { it.total }
                val known = listOf(R.string.storage_seg_games to games) + rest
                val other = (size - free - known.sumOf { it.second }).coerceAtLeast(0)
                StorageRing(free, size, known + (R.string.storage_seg_other to other))
            }
        }
        val games: LazyListScope.() -> Unit = {
            if (list == null || state !is CatalogState.Ready) item { SearchWait(stringResource(R.string.loading_apps)) }
            else if (list.isEmpty()) item { Text(stringResource(R.string.storage_none), style = MaterialTheme.typography.bodyMedium, color = p.muted) }
            else {
                if (card != null) item(key = "card") {
                    Text(stringResource(R.string.storage_card_help, Formatter.formatShortFileSize(context, card.parentFile?.usableSpace ?: 0)), style = MaterialTheme.typography.bodySmall, color = p.muted)
                }
                items(list, key = { it.id }) { row ->
                    val moving = listOfNotNull(row.id.takeIf { row.pc }?.let { it to pcMoves[row.key] }).plus(row.files.filter { !row.pc }.map { it.key to moves[it.key] })
                    Column(Modifier.fillMaxWidth().background(p.surface, RowShape)) {
                        Row(
                            Modifier.fillMaxWidth().focusRing(RowShape).clip(RowShape)
                                .clickable(role = Role.Button) { unfolded = row.id.takeIf { unfolded != it } }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            row.item?.let { PortCover(it.port, Modifier.width(40.dp)) } ?: pcGames[row.id.removePrefix(WindowsGames.PREFIX)]?.let { PcCover(it, infos[it.key], Modifier.width(40.dp)) }
                            Column(Modifier.weight(1f)) {
                                Text(row.name, style = MaterialTheme.typography.titleSmall, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val parts = if (row.pc) listOf(stringResource(if (row.onCard) R.string.storage_pc_card else R.string.storage_pc)) else listOfNotNull(
                                    if (row.app > 0) stringResource(R.string.storage_app, Formatter.formatShortFileSize(context, row.app)) else stringResource(R.string.storage_not_installed),
                                    if (row.files.isNotEmpty()) stringResource(R.string.storage_files, Formatter.formatShortFileSize(context, row.filesSize)) else null,
                                )
                                Text(parts.joinToString(", "), style = MaterialTheme.typography.bodySmall, color = p.muted)
                            }
                            Text(Formatter.formatShortFileSize(context, row.total), style = MaterialTheme.typography.titleMedium, color = p.text)
                        }
                        moving.forEach { (key, state) ->
                            val move = state ?: return@forEach
                            val text = when (move) {
                                is GameMover.State.Moving -> stringResource(R.string.storage_moving, Formatter.formatShortFileSize(context, move.bytes), Formatter.formatShortFileSize(context, move.total))
                                GameMover.State.Done -> stringResource(if (row.pc) R.string.storage_pc_moved else R.string.storage_moved)
                                GameMover.State.Taken -> stringResource(R.string.storage_move_taken)
                                is GameMover.State.NoSpace -> stringResource(R.string.storage_move_space, Formatter.formatShortFileSize(context, move.missing))
                                GameMover.State.Failed -> stringResource(R.string.storage_move_failed)
                            }
                            val fine = move is GameMover.State.Moving || move == GameMover.State.Done
                            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = if (fine) p.text else p.alert)
                                if (move is GameMover.State.Moving) TextButton(onClick = { if (row.pc) app.pcMover.cancel(row.key) else app.gameMover.cancel(key) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
                            }
                        }
                        if (unfolded == row.id) FlowRow(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.item?.let { item ->
                                OutlinedButton(onClick = { onOpen(item) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_details)) }
                                if (row.app > 0) OutlinedButton(onClick = {
                                    manager.installedFork(item.port)?.let { manager.uninstallIntent(item.port, it) }?.let(context::startSafely)
                                }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_uninstall)) }
                            }
                            if (row.pc && (row.onCard || card != null) && pcMoves[row.key] !is GameMover.State.Moving) {
                                OutlinedButton(onClick = { app.pcMover.move(row.key) }, modifier = Modifier.focusRing()) { Text(stringResource(if (row.onCard) R.string.storage_pc_back else R.string.storage_pc_out)) }
                            }
                            row.files.filter { !row.pc && app.gameMover.canMove(it) && moves[it.key] !is GameMover.State.Moving }.forEach { file ->
                                OutlinedButton(onClick = { asking = file }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.storage_move)) }
                            }
                            if (row.pc && pcMoves[row.key] !is GameMover.State.Moving || row.files.isNotEmpty() && row.files.none { moves[it.key] is GameMover.State.Moving }) DeleteFilesButton {
                                if (row.pc) row.filesSize.also { pcGames[row.key]?.let(app.windowsGames::delete) ?: app.windowsGames.delete(row.id) } else row.files.sumOf { file ->
                                    // The port's own folder stays: it may hold its settings and saves.
                                    val assets = row.item?.port?.let { port -> port.assets + port.forks.flatMap { it.assets } }.orEmpty()
                                    val asset = assets.firstOrNull { it.id == file.key.substringAfter('/') }
                                    app.gameDownloads.deleteFiles(file.key, keepFolder = asset == null || asset.delivery.mode == DeliveryMode.SHARED_FOLDER)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (portrait) LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = side),
            verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 4.dp, bottom = 26.dp + LocalBarRoom.current),
        ) {
            item(key = "ring") { ring() }
            games()
        } else Row(Modifier.weight(1f).fillMaxWidth().padding(horizontal = side), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.width(280.dp).verticalScroll(rememberScrollState()).padding(bottom = LocalBarRoom.current)) { ring() }
            LazyColumn(
                Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(top = 4.dp, bottom = 26.dp + LocalBarRoom.current),
            ) { games() }
        }
    }
}

private val RowShape = RoundedCornerShape(16.dp)

/** The device's room as a ring, what is free in its middle, and what each stretch of it is. */
@Composable
private fun StorageRing(free: Long, size: Long, parts: List<Pair<Int, Long>>) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val colors = mapOf(
        R.string.storage_seg_games to p.accent, R.string.storage_seg_windows to Color(0xFF4F8CFF), R.string.storage_seg_engine to Color(0xFFFF9D4D),
        R.string.storage_seg_saves to Color(0xFF5BE0B0), R.string.storage_seg_temp to Color(0xFFF2D45C), R.string.storage_seg_other to p.muted,
    )
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(180.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val w = 18.dp.toPx()
                val box = Size(this.size.width - w, this.size.height - w)
                drawArc(p.raised, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                var from = -90f
                parts.forEach { (name, bytes) ->
                    val sweep = 360f * bytes / size.coerceAtLeast(1)
                    drawArc(colors.getValue(name), from, sweep, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                    from += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(Formatter.formatShortFileSize(context, free), style = MaterialTheme.typography.headlineSmall, color = p.text)
                Text(stringResource(R.string.storage_ring_free, Formatter.formatShortFileSize(context, size)), style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            parts.filter { it.second > 0 }.forEach { (name, bytes) ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).background(colors.getValue(name), CircleShape))
                    Text(stringResource(name) + " " + Formatter.formatShortFileSize(context, bytes), style = MaterialTheme.typography.labelMedium, color = p.muted)
                }
            }
        }
    }
}
