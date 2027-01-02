package io.github.prayasj.portkraken.ui

import io.github.prayasj.portkraken.ui.theme.OnAccent
import io.github.prayasj.portkraken.ui.theme.OnSecondary
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import android.widget.Toast
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Fork
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.catalog.Release
import io.github.prayasj.portkraken.core.install.PortStatus
import io.github.prayasj.portkraken.data.AndroidDevice
import io.github.prayasj.portkraken.install.InstallError
import io.github.prayasj.portkraken.install.InstallPhase
import io.github.prayasj.portkraken.ui.theme.Accent
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/**
 * The picked version's latest release and the earlier ones the catalog keeps, to go back
 * to one when an update breaks something.
 */
@Composable
fun VersionsSection(item: PortItem, fork: Fork) {
    val port = item.port
    val latest = fork.release ?: return
    val manager = rememberInstallManager()
    val phases by manager.phases.collectAsStateWithLifecycle()
    val revision by manager.revision.collectAsStateWithLifecycle()
    val status = remember(port, fork, revision) { manager.status(port, fork) }
    val installedTag = remember(port, fork, revision) { manager.installedTag(port, fork) }
    val phase = phases[port.id] ?: InstallPhase.Idle
    val busy = phase !is InstallPhase.Idle && phase !is InstallPhase.Failed && phase != InstallPhase.NeedsPermission
    // Going back only makes sense for the fork that is installed, or before installing anything.
    val canPick = item.compatible && !busy && (status is PortStatus.NotInstalled || status is PortStatus.UpToDate ||
        status is PortStatus.UpdateAvailable)
    var signatureTarget by remember { mutableStateOf<Release?>(null) }
    // Notes open on one release, with L1/R1 to the others of the same line.
    var notesOf by remember { mutableStateOf<Pair<List<Release>, Int>?>(null) }
    val currentLine = listOf(latest) + fork.history

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageNote(stringResource(R.string.versions_help))
        if (phase is InstallPhase.Failed && phase.error == InstallError.Downgrade) PageWarn(stringResource(R.string.error_downgrade))
        PageList(currentLine.mapIndexed { at, release ->
            @Composable {
                VersionRow(
                    release = release,
                    latest = release == latest,
                    installed = status.installed && release.tag == installedTag,
                    enabled = canPick,
                    onInstall = { manager.install(port, fork, release) },
                    onNotes = { notesOf = currentLine to at },
                )
            }
        })
        if (fork.formerLines.isNotEmpty()) {
            PageHeading(stringResource(R.string.versions_former_title))
            PageNote(stringResource(R.string.versions_former_note))
            val installedLine = (status as? PortStatus.SignatureChanged)?.line
                ?: (status as? PortStatus.PackageChanged)?.line
            fork.formerLines.forEach { line ->
                val lineReleases = listOfNotNull(line.release) + line.history
                if (lineReleases.isNotEmpty()) PageList(lineReleases.mapIndexed { at, release ->
                    @Composable {
                        VersionRow(
                            release = release,
                            latest = false,
                            installed = status.installed && release.tag == installedTag,
                            enabled = item.compatible && !busy,
                            onInstall = {
                                val normal = status is PortStatus.NotInstalled ||
                                    (installedLine != null && installedLine.signerSha256.equals(line.signerSha256, ignoreCase = true))
                                if (normal) manager.install(port, fork, release) else signatureTarget = release
                            },
                            onNotes = { notesOf = lineReleases to at },
                        )
                    }
                })
            }
        }
    }
    signatureTarget?.let { SignatureChangeDialog(item, fork, it) { signatureTarget = null } }
    notesOf?.let { (releases, start) ->
        PortReleaseNotesDialog(
            portId = port.id,
            portName = port.name,
            fork = fork,
            request = PortNotesRequest.Version(releases, start),
            installedTag = installedTag.takeIf { status.installed },
            // Only the current line installs from here; earlier lines go through their own checks.
            canInstall = { release -> canPick && release in currentLine },
            onInstall = { release -> manager.install(port, fork, release) },
            onDismiss = { notesOf = null },
        )
    }
}

/** A release: pressing its row installs it; its notes, when there are any, have a key of their own beside it. */
@Composable
private fun VersionRow(
    release: Release,
    latest: Boolean,
    installed: Boolean,
    enabled: Boolean,
    onInstall: () -> Unit,
    onNotes: () -> Unit,
) {
    val p = LocalPalette.current
    val about = listOfNotNull(release.publishedAt?.take(10), if (latest) stringResource(R.string.version_latest) else null)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) {
            PageRow(
                MingIcons.Branch, release.name.ifBlank { release.tag }, about.joinToString(" · ").ifEmpty { null },
                if (installed || enabled) Modifier else Modifier.semantics(mergeDescendants = true) { disabled() },
                onClick = onInstall.takeIf { enabled && !installed },
                end = {
                    if (installed) {
                        Pill(stringResource(R.string.status_installed), color = MaterialTheme.colorScheme.secondary, textColor = OnSecondary)
                    } else {
                        Text(
                            stringResource(R.string.version_install),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (enabled) p.accentText else p.muted.copy(alpha = 0.5f),
                        )
                    }
                },
            )
        }
        // Only releases the catalog has notes for: no key that opens an empty window.
        if (release.notes) {
            Box(Modifier.size(1.dp, 30.dp).background(p.raised))
            Box(
                Modifier.padding(horizontal = 4.dp).pressable(10.dp, onClick = onNotes).heightIn(min = 48.dp).padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) { Text(stringResource(R.string.version_notes), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = p.text) }
        }
    }
}

/**
 * How [fork], the picked version of the port, runs on players' devices, this device first,
 * and a button to add a report about it.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReportsSection(port: Port, fork: Fork) {
    val context = LocalContext.current
    val manager = rememberInstallManager()
    val device = remember { AndroidDevice.modelName() }
    // A catalog from before versions had their own reports only has the port's.
    val perFork = port.forks.size > 1 && port.forks.any { it.reports.isNotEmpty() }
    val rows = when {
        port.forks.size == 1 -> fork.reports.ifEmpty { port.reports }
        perFork -> fork.reports
        else -> port.reports
    }
    val reports = rows.sortedByDescending { it.device.equals(device, ignoreCase = true) }
    val feedbackUrls = LocalFeedbackUrls.current
    var reporting by rememberSaveable { mutableStateOf(false) }
    // Ten rows at a time: a port with years of reports shouldn't push the button out of reach.
    var shown by rememberSaveable(port.id, fork.repo) { mutableStateOf(10) }
    // The same view model as the catalog's, which keeps the reports the endpoint counts now.
    val catalog: CatalogViewModel = viewModel()
    LaunchedEffect(port.id) { catalog.refreshReports() }
    if (reporting && feedbackUrls.isNotEmpty()) {
        ReportDialog(
            port,
            fork,
            device,
            manager.installedTag(port, fork),
            feedbackUrls,
            onSent = { result, model, tag, game -> catalog.reportSent(port.id, fork.repo, model, result, tag, game) },
            onDismiss = { reporting = false },
        )
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (perFork) PageNote(stringResource(R.string.reports_for_fork, forkLabel(fork)))

        // A game's page also says how its game runs in the collections that have it.
        if (port.collections.isNotEmpty()) CollectionReports(port)
        if (reports.isEmpty()) PageNote(stringResource(R.string.reports_empty))
        else PageList(reports.take(shown).map { report ->
            @Composable {
                val mine = report.device.equals(device, ignoreCase = true)
                PageRow(
                    null,
                    if (mine) stringResource(R.string.reports_this_device, report.device) else report.device,
                    report.lastTag?.let { stringResource(R.string.reports_last_tag, it) },
                    titleColor = if (mine) Accent else Color.Unspecified,
                    end = {
                        FlowRow(Modifier.widthIn(max = 220.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (report.great > 0) Pill(stringResource(R.string.reports_great, report.great), color = MaterialTheme.colorScheme.secondary, textColor = OnSecondary)
                            if (report.playable > 0) Pill(stringResource(R.string.reports_playable, report.playable), color = Accent, textColor = OnAccent)
                            if (report.broken > 0) {
                                Pill(
                                    stringResource(R.string.reports_broken, report.broken),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    textColor = MaterialTheme.colorScheme.onErrorContainer,
                                )
                            }
                        }
                    },
                )
            }
        })
        val remaining = reports.size - shown
        if (remaining > 0) PageOne {
            PageRow(MingIcons.Down, pluralStringResource(R.plurals.reports_more, remaining, remaining), onClick = { shown += 10 })
        }
        PageButtons {
            PageButton(
                stringResource(R.string.reports_add),
                {
                    if (feedbackUrls.isNotEmpty()) reporting = true
                    else Toast.makeText(context, R.string.feedback_failed, Toast.LENGTH_SHORT).show()
                },
                Modifier.weight(1f), primary = true,
            )
        }
        PageNote(stringResource(R.string.reports_help_direct))
    }
}
