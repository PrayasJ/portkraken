package io.github.prayasj.portkraken.ui

import android.text.format.Formatter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.NewPorts
import io.github.prayasj.portkraken.core.cloud.CloudPlan
import io.github.prayasj.portkraken.core.device.AbiChoice
import io.github.prayasj.portkraken.core.download.DownloadPace
import io.github.prayasj.portkraken.data.AppUpdater
import io.github.prayasj.portkraken.install.InstallPhase
import io.github.prayasj.portkraken.sources.CloudSaves
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.sources.WindowsGames
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** Game downloads seen under way since PortKraken opened: once finished, they show under Completed. */
private val seenDownloading = mutableSetOf<String>()

/** One thing under way: a port being installed or a game's files being downloaded. */
private class Job(
    val key: String, val name: String, val item: PortItem?, val pc: PcGame?, val status: String,
    val progress: Float?, val bar: Boolean, val moving: Boolean,
    val open: (() -> Unit)?, val action: JobAction?,
    val bytes: Long = 0, val total: Long? = null, val pace: DownloadPace? = null,
)

private class JobAction(val icon: ImageVector, val label: String, val run: () -> Unit)

private val ListShape = RoundedCornerShape(14.dp)
private val BigShape = RoundedCornerShape(22.dp)

/** What is downloading now and what has a new version, all in one place. */
@Composable
internal fun DownloadsScreen(state: CatalogState, onBack: () -> Unit, onOpen: (PortItem) -> Unit) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val manager = rememberInstallManager()
    val items = (state as? CatalogState.Ready)?.let { it.items }.orEmpty()
    val byId = remember(items) { items.associateBy { it.port.id } }
    val revision by manager.revision.collectAsStateWithLifecycle()
    val phases by manager.phases.collectAsStateWithLifecycle()
    val files by app.gameDownloads.items.collectAsStateWithLifecycle()
    val updatingAll by manager.updatingAll.collectAsStateWithLifecycle()
    val pcGames = rememberPcGames()
    fun pcGame(key: String): PcGame? = if (key.startsWith(WindowsGames.PREFIX)) pcGames[key.removePrefix(WindowsGames.PREFIX)] else null
    fun opener(item: PortItem?, pc: PcGame?): (() -> Unit)? =
        if (item != null) ({ onOpen(item) }) else pc?.let { { DeepLinks.openPc(it.key) } }
    val ports = remember(items) { items.map { it.port } }
    val updates = remember(ports, revision) { manager.pendingUpdates(ports) }
    val breaks = remember(ports, revision) { manager.signatureBreaks(ports) }

    val pause = stringResource(R.string.action_pause)
    val resume = stringResource(R.string.action_resume)
    val dismiss = stringResource(R.string.dismiss)
    val installing = phases.filterValues { it != InstallPhase.Idle }
    val confirming = installing.filterValues { it == InstallPhase.AwaitingUser }.keys
    val jobs = mutableListOf<Job>()
    installing.forEach { (id, phase) ->
        if (id in confirming) return@forEach
        val progress = when (phase) {
            is InstallPhase.Downloading -> phase.progress
            is InstallPhase.Paused -> phase.progress ?: 0f
            else -> null
        }
        val text = when (phase) {
            is InstallPhase.Downloading -> stringResource(R.string.phase_downloading)
            is InstallPhase.Paused -> stringResource(R.string.phase_paused)
            InstallPhase.Verifying -> stringResource(R.string.phase_verifying)
            InstallPhase.Installing -> stringResource(R.string.phase_installing)
            InstallPhase.NeedsPermission -> stringResource(R.string.needs_permission)
            is InstallPhase.Failed -> errorText(phase.error)
            else -> ""
        }
        val moving = phase is InstallPhase.Downloading || phase == InstallPhase.Verifying || phase == InstallPhase.Installing
        val item = byId[id]
        jobs += Job(
            id, item?.port?.name ?: manager.label(id), item, null, text, progress, moving || phase is InstallPhase.Paused, moving, opener(item, null),
            when (phase) {
                is InstallPhase.Downloading -> JobAction(MingIcons.Pause, pause) { manager.pause(id) }
                is InstallPhase.Paused -> JobAction(MingIcons.Play, resume) { manager.resume(id) }
                is InstallPhase.Failed -> JobAction(MingIcons.Close, dismiss) { manager.dismiss(id) }
                else -> null
            },
        )
    }
    val copying = files.values.filter { it.status != GameDownloads.Status.Done }
    copying.forEach { seenDownloading += it.key }
    copying.forEach { file ->
        val key = file.key
        val status = file.status
        val (bytes, total) = when (status) {
            is GameDownloads.Status.Running -> status.bytes to status.total
            is GameDownloads.Status.Paused -> status.bytes to status.total
            is GameDownloads.Status.Waiting -> status.bytes to status.total
            is GameDownloads.Status.Zipping -> status.bytes to status.total
            is GameDownloads.Status.Checking -> status.bytes to status.total
            else -> 0L to null
        }
        val size = total?.takeIf { it > 0 }
        val item = byId[key.substringBefore('/')]
        val pc = pcGame(key)
        val text = when (status) {
            GameDownloads.Status.Queued -> stringResource(R.string.act_waiting)
            is GameDownloads.Status.Paused -> stringResource(R.string.phase_paused)
            is GameDownloads.Status.Waiting -> waitText(status.reason)
            is GameDownloads.Status.Zipping -> stringResource(R.string.store_zipping)
            is GameDownloads.Status.Checking -> stringResource(R.string.files_checking)
            is GameDownloads.Status.Failed, is GameDownloads.Status.NoSpace -> stringResource(R.string.error_download)
            else -> stringResource(if (pc != null) R.string.phase_downloading else R.string.section_files)
        }
        val failed = status is GameDownloads.Status.Failed || status is GameDownloads.Status.NoSpace
        jobs += Job(
            key, item?.port?.name ?: pc?.title ?: file.label, item, pc,
            listOfNotNull(text, size?.let { Formatter.formatShortFileSize(context, it) }).joinToString(" · "),
            if (size != null) (bytes.toFloat() / size).coerceIn(0f, 1f) else if (status == GameDownloads.Status.Queued) 0f else null,
            !failed, status is GameDownloads.Status.Running || status is GameDownloads.Status.Zipping || status is GameDownloads.Status.Checking,
            opener(item, pc),
            when (status) {
                is GameDownloads.Status.Paused, is GameDownloads.Status.Failed, is GameDownloads.Status.NoSpace ->
                    JobAction(MingIcons.Play, resume) { app.gameDownloads.resume(key) }
                is GameDownloads.Status.Waiting -> JobAction(MingIcons.Play, stringResource(waitNow(status.reason))) { app.gameDownloads.resume(key) }
                GameDownloads.Status.Queued, is GameDownloads.Status.Running, is GameDownloads.Status.Checking ->
                    JobAction(MingIcons.Pause, pause) { app.gameDownloads.pause(key) }
                else -> null
            },
            bytes, size, (status as? GameDownloads.Status.Running)?.pace,
        )
    }
    // The big card: what is moving, a download with its speed first; else what waits at the front.
    val current = jobs.firstOrNull { it.moving && it.pace != null } ?: jobs.firstOrNull { it.moving } ?: jobs.firstOrNull()
    val next = jobs.filter { it !== current }
    val finished = files.values.filter { it.status == GameDownloads.Status.Done && it.key in seenDownloading }
    val waiting = updates.filter { it.port.id !in installing }

    val portrait = isPortrait()
    val side = tabSide()
    val first = remember { FocusRequester() }
    val ready = state is CatalogState.Ready
    LaunchedEffect(ready) { runCatching { first.requestFocus() } }

    val flags by app.updateFlags.flags.collectAsStateWithLifecycle()
    val cloud by app.cloudSaves.status.collectAsStateWithLifecycle()
    val release by appRelease.collectAsStateWithLifecycle()
    val free = rememberFreeGames().count { !it.owned }
    val newPorts = remember(items) { NewPorts.latestBatch(ports).mapNotNull { byId[it] } }
    // Which summary line shows its games one by one.
    var unfolded by rememberSaveable { mutableStateOf<String?>(null) }
    fun fold(name: String) { unfolded = name.takeIf { unfolded != it } }

    val downloads: @Composable ColumnScope.() -> Unit = {
        if (current != null) BigCard(current)
        if (next.isNotEmpty()) {
            Heading(stringResource(R.string.act_up_next), top = current == null)
            Lines(next.map { job -> { JobLine(job) } })
        }
        if (finished.isNotEmpty()) {
            Heading(stringResource(R.string.act_completed), top = jobs.isEmpty())
            Lines(finished.map { file ->
                {
                    val item = byId[file.key.substringBefore('/')]
                    val pc = pcGame(file.key)
                    val where = stringResource(if (pc != null) R.string.storage_pc else R.string.section_files)
                    ActionLine(MingIcons.CircleCheck, item?.port?.name ?: pc?.title ?: file.label,
                        stringResource(R.string.act_finished) + " · " + where, opener(item, pc))
                }
            })
        }
    }

    // Updates: only what there is something to do about.
    val updateLines = mutableListOf<@Composable () -> Unit>()
    confirming.forEach { id ->
        updateLines += {
            ActionLine(MingIcons.Package, stringResource(R.string.act_ready_title),
                manager.label(id) + " · " + stringResource(R.string.act_ready_text), chevron = false,
                onClick = { if (!manager.confirm(id)) byId[id]?.let(onOpen) })
        }
    }
    if (waiting.size == 1 && !updatingAll) {
        val update = waiting.first()
        updateLines += {
            val old = manager.installedTag(update.port, update.fork)
            val size = update.fork.release?.let { AbiChoice.assetFor(it, deviceAbis()).size }
            val versions = listOfNotNull(old, update.fork.release?.tag).joinToString(" → ")
            ActionLine(MingIcons.CircleUp, stringResource(R.string.act_one_update, update.port.name),
                listOfNotNull(stringResource(R.string.section_update), versions.ifEmpty { null }, size?.let { sizeText(it) }).joinToString(" · "),
                onClick = { manager.install(update.port, update.fork) },
                more = byId[update.port.id]?.let { item -> More(MingIcons.Forward, stringResource(R.string.action_details)) { onOpen(item) } })
        }
    } else if (waiting.isNotEmpty() || updatingAll) {
        updateLines += {
            ActionLine(MingIcons.CircleUp,
                if (updatingAll) stringResource(R.string.updating_all) else pluralStringResource(R.plurals.act_updates, waiting.size, waiting.size),
                if (updatingAll) null else stringResource(R.string.act_update_all),
                onClick = { if (!updatingAll) manager.updateAll(ports) },
                more = More(if (unfolded == "updates") MingIcons.Up else MingIcons.Down, stringResource(R.string.act_each)) { fold("updates") })
        }
        if (unfolded == "updates") waiting.forEach { update ->
            updateLines += {
                val old = manager.installedTag(update.port, update.fork)
                val size = update.fork.release?.let { AbiChoice.assetFor(it, deviceAbis()).size }
                val versions = listOfNotNull(old, update.fork.release?.tag).joinToString(" → ")
                ActionLine(null, update.port.name, listOfNotNull(stringResource(R.string.section_update), versions.ifEmpty { null }, size?.let { sizeText(it) }).joinToString(" · "),
                    onClick = { manager.install(update.port, update.fork) },
                    more = byId[update.port.id]?.let { item -> More(MingIcons.Forward, stringResource(R.string.action_details)) { onOpen(item) } })
            }
        }
    }
    if (breaks.isNotEmpty()) {
        val one = breaks.singleOrNull()?.let { byId[it.port.id] }
        updateLines += {
            ActionLine(MingIcons.Warning, stringResource(R.string.act_break_title),
                breaks.singleOrNull()?.port?.name ?: pluralStringResource(R.plurals.act_breaks, breaks.size, breaks.size),
                onClick = { if (one != null) onOpen(one) else fold("breaks") })
        }
        if (unfolded == "breaks") breaks.forEach { update ->
            updateLines += {
                ActionLine(null, update.port.name, stringResource(R.string.status_signature_changed), onClick = { byId[update.port.id]?.let(onOpen) })
            }
        }
    }
    flags.forEach { (key, source) ->
        val item = byId[key.substringBefore('/')]
        val pc = pcGame(key)
        val open = opener(item, pc) ?: return@forEach
        val store = io.github.prayasj.portkraken.core.sources.FileSource.entries.firstOrNull { it.id == source } ?: return@forEach
        updateLines += {
            ActionLine(MingIcons.Refresh, stringResource(R.string.act_new_build, storeName(store)), item?.port?.name ?: pc?.title, open)
        }
    }
    val newer = release
    if (newer != null && AppUpdater.UPDATE_ID !in installing) updateLines += {
        ActionLine(MingIcons.Download, stringResource(R.string.act_app_update), newer.version, onClick = {
            val port = AppUpdater.asPort(newer, context.packageName)
            manager.install(port, port.forks.first())
        })
    }

    val saveLines = mutableListOf<@Composable () -> Unit>()
    cloud.forEach { (key, status) ->
        val game = pcGames[key] ?: return@forEach
        val busy = status.work != null && status.work != CloudSaves.Work.LOOKING
        if (!busy && status.state != CloudPlan.State.BOTH) return@forEach
        saveLines += {
            ActionLine(if (busy) MingIcons.Refresh else MingIcons.Warning,
                if (busy) stringResource(R.string.act_syncing, storeName(game.source)) else stringResource(R.string.act_conflict, game.title),
                if (busy) game.title else stringResource(R.string.act_conflict_text), { DeepLinks.openPc(game.key) })
        }
    }

    val openStorage = LocalOpenStorage.current
    val openPc = LocalOpenPc.current
    var showFree by rememberSaveable { mutableStateOf(false) }
    if (showFree) FreeGamesScreen { showFree = false }
    val moreLines = mutableListOf<@Composable () -> Unit>()
    if (free > 0) moreLines += {
        ActionLine(MingIcons.Gift, stringResource(R.string.shortcut_free), pluralStringResource(R.plurals.act_free, free, free), { showFree = true })
    }
    if (newPorts.isNotEmpty()) {
        moreLines += {
            ActionLine(MingIcons.Sparkle, stringResource(R.string.act_new_games), stringResource(R.string.act_new_games_text),
                { fold("new") }, end = if (unfolded == "new") MingIcons.Up else MingIcons.Forward)
        }
        if (unfolded == "new") newPorts.forEach { item -> moreLines += { ActionLine(null, item.port.name, null, { onOpen(item) }) } }
    }
    moreLines += { ActionLine(MingIcons.Drive, stringResource(R.string.storage_title), stringResource(R.string.activity_storage_hint), openStorage) }
    moreLines += { ActionLine(MingIcons.Desktop, stringResource(R.string.pc_title), stringResource(R.string.library_pc_hint), openPc) }

    val rest: @Composable ColumnScope.(Boolean) -> Unit = { top ->
        if (updateLines.isNotEmpty()) {
            Heading(stringResource(R.string.downloads_updates), top)
            Lines(updateLines)
        }
        if (saveLines.isNotEmpty()) {
            Heading(stringResource(R.string.act_saves), top && updateLines.isEmpty())
            Lines(saveLines)
        }
        Heading(stringResource(R.string.act_more), top && updateLines.isEmpty() && saveLines.isEmpty())
        Lines(moreLines)
    }

    val quiet = jobs.isEmpty() && finished.isEmpty()
    // With nothing at all to say about downloads the screen says so; with only updates, they get the width.
    val nothing = quiet && updateLines.isEmpty() && ready
    val none: @Composable () -> Unit = { NothingHere(stringResource(R.string.downloads_none)) }

    Column(
        Modifier.fillMaxSize().background(p.night).windowInsetsPadding(
            WindowInsets.safeDrawing.only(if (hasBottomBar()) WindowInsetsSides.Horizontal + WindowInsetsSides.Top else WindowInsetsSides.Vertical + WindowInsetsSides.End),
        ),
    ) {
        TitleBar(side, onBack.takeIf { !isConsole })
        val page = Modifier.weight(1f).fillMaxWidth().focusRequester(first).focusGroup().verticalScroll(rememberScrollState())
            .padding(start = side, end = side, top = 8.dp, bottom = 22.dp + LocalBarRoom.current)
        if (!portrait && (!quiet || nothing)) Row(page, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1.2f)) { if (nothing) none() else downloads() }
            Column(Modifier.weight(1f)) { rest(true) }
        } else Column(page) {
            if (nothing) none() else downloads()
            rest(quiet && !nothing)
        }
    }
}

/** The screen's name in its own pill, as on the library, with how far the download is at its end. */
@Composable
private fun TitleBar(side: androidx.compose.ui.unit.Dp, onBack: (() -> Unit)?) {
    val p = LocalPalette.current
    val now = rememberDownloading()
    Row(
        Modifier.padding(start = barSide(), end = barSide(), top = 8.dp).fillMaxWidth().background(p.rail, CircleShape).border(1.dp, p.line, CircleShape)
            .heightIn(min = 56.dp).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (onBack != null) IconKey(MingIcons.ArrowBack, stringResource(R.string.back), onClick = onBack)
        if (hasBottomBar()) KrakenTile()
        Text(stringResource(R.string.activity_tab), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 22.sp), color = p.text, maxLines = 1)
        val progress = now?.progress
        if (progress != null) Row(
            Modifier.background(p.night, CircleShape).padding(start = 8.dp, end = 12.dp).heightIn(min = 36.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Canvas(Modifier.size(22.dp)) {
                val w = 4.dp.toPx()
                val box = Size(size.width - w, size.height - w)
                drawArc(p.raised, 0f, 360f, false, Offset(w / 2, w / 2), box, style = Stroke(w))
                drawArc(p.accentText, -90f, 360f * progress, false, Offset(w / 2, w / 2), box, style = Stroke(w))
            }
            Text("${(progress * 100).toInt()}%", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold), color = p.text)
        }
    }
}

@Composable
private fun Heading(text: String, top: Boolean) {
    Text(text, Modifier.padding(top = if (top) 8.dp else 18.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp, lineHeight = 20.sp), color = LocalPalette.current.text)
}

/** Lines on one panel, a hairline between them. Not clipped: the gamepad's ring goes round a line from outside. */
@Composable
private fun Lines(lines: List<@Composable () -> Unit>) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().background(p.surface, ListShape)) {
        lines.forEachIndexed { i, line ->
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
            line()
        }
    }
}

@Composable
private fun Modifier.press(onClick: (() -> Unit)?): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    return if (onClick == null) this
    else consoleRing(focused, 14.dp).clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
}

/** The second key at the end of a line. */
private class More(val icon: ImageVector, val label: String, val run: () -> Unit)

@Composable
private fun ActionLine(
    icon: ImageVector?, title: String, text: String?, onClick: (() -> Unit)?, chevron: Boolean = true, more: More? = null,
    end: ImageVector = MingIcons.Forward,
) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).press(onClick).heightIn(min = 54.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (icon != null) Icon(icon, contentDescription = null, tint = p.accentText, modifier = Modifier.size(22.dp))
            else Spacer(Modifier.width(22.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold), color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (text != null) Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp), color = p.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (more == null && chevron && onClick != null) Icon(end, contentDescription = null, tint = p.text, modifier = Modifier.size(16.dp))
        }
        if (more != null) IconKey(more.icon, more.label, onClick = more.run)
    }
}

@Composable
private fun IconKey(icon: ImageVector, label: String, modifier: Modifier = Modifier, filled: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        modifier.focusRing(CircleShape).size(if (filled) 46.dp else 48.dp).clip(CircleShape).background(if (filled) p.accent else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = if (filled) p.onAccent else p.text, modifier = Modifier.size(22.dp)) }
}

/** A download waiting its turn: cover, name, how it stands, its bar and its key. */
@Composable
private fun JobLine(job: Job) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).press(job.open).padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val cover = Modifier.width(40.dp).height(54.dp)
            if (job.item != null) PortCover(job.item.port, cover) else if (job.pc != null) PcCover(job.pc, null, cover)
            Column(Modifier.weight(1f)) {
                Text(job.name, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(job.status, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp), color = p.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
                if (job.bar) Bar(job.progress, Modifier.padding(top = 6.dp))
            }
        }
        job.action?.let { IconKey(it.icon, it.label, onClick = it.run) }
    }
}

@Composable
private fun Bar(progress: Float?, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    if (progress == null) {
        ListBarWaiting(modifier.fillMaxWidth())
        return
    }
    Box(modifier.fillMaxWidth().height(6.dp).background(p.raised)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(6.dp).background(Brush.horizontalGradient(listOf(p.secondary, p.accentText, p.secondary))))
    }
}

/** A bar for what can't be told how far it is. */
@Composable
private fun ListBarWaiting(modifier: Modifier) =
    androidx.compose.runtime.CompositionLocalProvider(LocalRider provides false) { LinearProgressIndicator(modifier) }

/** The download under way: its art, its speed and graph, how far it is and the key that stops it. */
@Composable
private fun BigCard(job: Job) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    val port = job.item?.port
    val art = listOfNotNull(job.pc?.let { infos[it.key]?.hero?.ifEmpty { null } }) +
        port?.art?.backdrops.orEmpty() + job.pc?.covers.orEmpty() + port?.art?.covers.orEmpty()
    Column(Modifier.fillMaxWidth().background(p.surface, BigShape).border(1.dp, p.line, BigShape)) {
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.fillMaxWidth().height(110.dp).clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))) {
                FallbackImage(art, Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(0.4f to p.surface.copy(alpha = 0f), 1f to p.surface)))
            }
            val pace = job.pace
            if (pace != null) Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 88.dp)) {
                Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    val speed = { bytes: Long -> speedText(context, bytes) }
                    Stat(stringResource(R.string.pace_network), speed(pace.network), p.accent)
                    Stat(stringResource(R.string.pace_peak), speed(pace.peak), p.text, dash = true)
                    Stat(stringResource(R.string.act_disk_usage), speed(pace.disk), DiskColor)
                    Stat(stringResource(R.string.act_downloaded), Formatter.formatShortFileSize(context, job.bytes))
                }
                SpeedGraph(job.key, pace)
            } else Spacer(Modifier.height(if (art.isEmpty()) 0.dp else 110.dp))
        }
        Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val text = if (job.pace != null) listOfNotNull(
                Formatter.formatShortFileSize(context, job.bytes).let { have ->
                    job.total?.let { stringResource(R.string.act_size_of, have, Formatter.formatShortFileSize(context, it)) } ?: have
                },
                job.pace.secondsLeft?.let { leftText(context, it) },
            ).joinToString(" · ") else job.status
            Column(Modifier.weight(1f).press(job.open)) {
                Text(job.name, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(text, style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp, lineHeight = 17.sp), color = p.muted, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            job.progress?.let { Text("${(it * 100).toInt()}%", style = MaterialTheme.typography.headlineSmall.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold), color = p.text) }
            job.action?.let { IconKey(it.icon, it.label, filled = true, onClick = it.run) }
        }
        if (job.bar) Bar(job.progress, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) else Spacer(Modifier.height(6.dp))
    }
}

/** One number over the graph, with the mark it is drawn as. [value] ends in its unit, which is set small. */
@Composable
private fun androidx.compose.foundation.layout.RowScope.Stat(name: String, value: String, mark: androidx.compose.ui.graphics.Color? = null, dash: Boolean = false) {
    val p = LocalPalette.current
    Column(Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            if (mark != null) Box(Modifier.size(width = 8.dp, height = if (dash) 2.dp else 8.dp).background(mark, RoundedCornerShape(2.dp)))
            Text(name.uppercase(), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, letterSpacing = 0.4.sp), color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        val cut = value.indexOfLast { it.isWhitespace() }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(if (cut < 0) value else value.substring(0, cut), Modifier.alignByBaseline(), style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp, fontWeight = FontWeight.Bold), color = p.text, maxLines = 1)
            if (cut >= 0) Text(value.substring(cut + 1), Modifier.alignByBaseline(), style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = p.muted, maxLines = 1)
        }
    }
}

private const val SHOWN = 30

/** The last half minute: the network as bars, the disk as a line over them, the peak dashed across and named. */
@Composable
private fun SpeedGraph(key: String, pace: DownloadPace) {
    val p = LocalPalette.current
    val context = LocalContext.current
    // Only the network's history is measured; the disk's is gathered while the graph is on screen.
    val disk = remember(key) { mutableStateListOf<Long>() }
    LaunchedEffect(key, pace.history) {
        disk.add(pace.disk)
        while (disk.size > SHOWN) disk.removeAt(0)
    }
    val history = pace.history.takeLast(SHOWN)
    val top = maxOf(pace.peak, history.maxOrNull() ?: 0, disk.maxOrNull() ?: 0, 1) * 1.17f
    val height = 110.dp
    Box(Modifier.fillMaxWidth().height(height).clearAndSetSemantics {}) {
        Canvas(Modifier.fillMaxSize()) {
            val step = size.width / SHOWN
            fun y(speed: Long) = size.height - size.height * speed / top
            for (i in 1..3) drawLine(p.text.copy(alpha = 0.08f), Offset(0f, size.height * i / 4), Offset(size.width, size.height * i / 4), 1.dp.toPx())
            val from = size.width - step * history.size
            history.forEachIndexed { i, speed ->
                drawRect(p.accent, Offset(from + step * i + step * 0.1f, y(speed)), Size(step * 0.8f, size.height - y(speed)), alpha = 0.75f)
            }
            if (disk.size > 1) {
                val line = Path()
                disk.forEachIndexed { i, speed ->
                    val x = size.width - step * (disk.size - i - 0.5f)
                    if (i == 0) line.moveTo(x, y(speed)) else line.lineTo(x, y(speed))
                }
                drawPath(line, DiskColor, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            drawLine(p.text, Offset(0f, y(pace.peak)), Offset(size.width, y(pace.peak)), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx())))
        }
        if (pace.peak > 0) Text(
            stringResource(R.string.act_peak_mark, speedText(context, pace.peak)),
            Modifier.align(Alignment.TopEnd).padding(top = (height * (1f - pace.peak / top) - 15.dp).coerceAtLeast(0.dp)),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold), color = p.text,
        )
    }
}
