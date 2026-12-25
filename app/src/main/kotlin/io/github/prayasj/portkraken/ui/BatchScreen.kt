package io.github.prayasj.portkraken.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import android.text.format.Formatter
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.core.net.toUri
import io.github.prayasj.portkraken.core.catalog.Asset
import io.github.prayasj.portkraken.core.catalog.Fork
import io.github.prayasj.portkraken.core.device.AbiChoice
import io.github.prayasj.portkraken.core.library.InstalledPort
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.sources.SafWriter
import io.github.prayasj.portkraken.sources.StorePlans
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** Opens [BatchScreen]: with the ports of a backup, or with the games the player owns. */
internal val LocalOpenBatch = staticCompositionLocalOf<(List<InstalledPort>?) -> Unit> { {} }

/** A port to install, and where its files come from, when that needs no more questions. */
private class BatchLine(val item: PortItem, val fork: Fork, val source: FileSource?, val asset: Asset?, val app: Long)

/** Several games at once: what each takes, the total, and what is free. [restore] is a backup's list. */
@Composable
internal fun BatchScreen(state: CatalogState, restore: List<InstalledPort>?, onBack: () -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val manager = rememberInstallManager()
    val items = (state as? CatalogState.Ready)?.items.orEmpty()
    val revision by manager.revision.collectAsStateWithLifecycle()
    val matches by app.sourceMatches.sources.collectAsStateWithLifecycle()
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    val plans by app.storePlans.states.collectAsStateWithLifecycle()
    val games by app.prefs.gamesFolder.collectAsStateWithLifecycle()
    val connected = connectedSources()
    val abis = deviceAbis()
    // What is chosen here must not vanish as it installs: the list is made once per catalog.
    val lines = remember(items, matches, connected, restore) {
        val wanted = restore?.associateBy { it.id }
        items.filter { it.compatible && manager.installedFork(it.port) == null }.mapNotNull { item ->
            val port = item.port
            val fork = (if (wanted != null) port.fork((wanted[port.id] ?: return@mapNotNull null).repo) else null) ?: port.recommendedFork ?: return@mapNotNull null
            if (fork.release == null) return@mapNotNull null
            val from = setupFrom(app, port, fork, io.github.prayasj.portkraken.core.sources.FileSources.have(port.id, matches), connected, downloads.keys)
            if (wanted == null && from == null) return@mapNotNull null
            BatchLine(item, fork, from?.source, from?.asset, AbiChoice.assetFor(fork.release!!, abis).size ?: 0)
        }
    }
    var picked by rememberSaveable(restore) { mutableStateOf(restore?.map { it.id }.orEmpty()) }
    val chosen = lines.filter { it.item.port.id in picked }
    // Only what is ticked is asked to its store: planning takes a moment each.
    LaunchedEffect(chosen.map { it.item.port.id }) { chosen.forEach { l -> if (l.asset != null) app.storePlans.request(l.source!!, l.item.port, l.asset) } }
    fun plan(l: BatchLine): StorePlans.State? = l.asset?.let { plans[app.storePlans.key(l.source!!, l.item.port, it)] }
    fun files(l: BatchLine): Long = (plan(l) as? StorePlans.State.Ready)?.planned?.plan?.totalBytes ?: 0
    val total = chosen.sumOf { it.app + files(it) }
    val planning = chosen.any { it.asset != null && plan(it).let { s -> s == null || s == StorePlans.State.Planning } }
    val free by produceState<Long?>(null, games, revision) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { games?.let { SafWriter.freeBytesOf(it.toUri())?.takeIf { b -> b > 0 } } ?: app.storage.freeInternalBytes() }
    }
    val tight = free?.let { total > it } == true
    val ask = rememberGamesFolderAsk()
    val side = if (isPortrait()) 16.dp else 36.dp
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    fun go() {
        // Without it Android refuses every one of them.
        if (!manager.canInstall()) return context.startSafely(manager.unknownSourcesSettingsIntent())
        app.oneTapSetup.startAll(chosen.map { io.github.prayasj.portkraken.sources.OneTapSetup.Wanted(it.item.port, it.fork, it.source, it.asset) })
        onBack()
    }
    Column(Modifier.fillMaxSize().background(p.night).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = side, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.focusRequester(first).focusRing().size(46.dp)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back))
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(if (restore != null) R.string.batch_restore_title else R.string.batch_title), style = MaterialTheme.typography.headlineSmall, color = p.text)
                Text(
                    stringResource(R.string.batch_total, Formatter.formatShortFileSize(context, total), free?.let { Formatter.formatShortFileSize(context, it) } ?: "?"),
                    style = MaterialTheme.typography.bodyMedium, color = if (tight) p.alert else p.muted,
                )
            }
            Button(
                onClick = { if (chosen.any { it.asset != null && app.storePlans.where(it.item.port, it.asset, "") == StorePlans.Where.NeedGamesFolder }) ask { go() } else go() },
                enabled = chosen.isNotEmpty() && !planning && !tight, modifier = Modifier.focusRing(),
            ) { Text(pluralStringResource(R.plurals.batch_install, chosen.size, chosen.size)) }
        }
        when {
            state !is CatalogState.Ready -> Column(Modifier.padding(side)) { SearchWait(stringResource(R.string.loading_apps)) }
            lines.isEmpty() -> Text(stringResource(if (restore != null) R.string.batch_restore_none else R.string.batch_none), Modifier.padding(side), style = MaterialTheme.typography.titleMedium, color = p.muted)
            else -> LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = side), contentPadding = PaddingValues(bottom = 26.dp)) {
                item { Text(stringResource(R.string.batch_help), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.bodyMedium, color = p.muted) }
                items(lines, key = { it.item.port.id }) { line ->
                    val id = line.item.port.id
                    CheckRow(id in picked, { picked = if (id in picked) picked - id else picked + id }) {
                        PortCover(line.item.port, Modifier.width(44.dp))
                        Column(Modifier.weight(1f)) {
                            Text(line.item.port.name, style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val plan = plan(line)
                            val text = when {
                                line.asset == null -> stringResource(R.string.batch_app_only)
                                id in picked && plan is StorePlans.State.Error -> stringResource(plan.message)
                                id in picked && plan is StorePlans.State.Ready -> stringResource(R.string.storage_files, Formatter.formatShortFileSize(context, files(line)))
                                id in picked -> stringResource(R.string.setup_planning)
                                else -> stringResource(R.string.batch_from, storeName(line.source!!))
                            }
                            Text(text, style = MaterialTheme.typography.bodyMedium, color = if (id in picked && plan is StorePlans.State.Error) p.alert else p.muted)
                        }
                        Text(Formatter.formatShortFileSize(context, line.app + if (id in picked) files(line) else 0), color = p.text)
                    }
                }
            }
        }
    }
}
