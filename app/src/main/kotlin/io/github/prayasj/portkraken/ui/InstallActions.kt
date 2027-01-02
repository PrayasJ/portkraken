package io.github.prayasj.portkraken.ui

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.heightIn
import kotlinx.coroutines.launch
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.sources.OneTapSetup
import io.github.prayasj.portkraken.sources.StorePlans
import io.github.prayasj.portkraken.core.sources.PcSourceRules
import io.github.prayasj.portkraken.core.sources.FileSource
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.install.ApkCheck
import io.github.prayasj.portkraken.core.catalog.Fork
import io.github.prayasj.portkraken.core.catalog.Release
import io.github.prayasj.portkraken.core.device.AbiChoice
import io.github.prayasj.portkraken.core.install.ApkCheckResult
import io.github.prayasj.portkraken.core.install.PortStatus
import io.github.prayasj.portkraken.data.UserPrefs
import io.github.prayasj.portkraken.display.SecondScreen
import io.github.prayasj.portkraken.install.InstallError
import io.github.prayasj.portkraken.data.DownloadStorage
import io.github.prayasj.portkraken.data.StorageChoice
import io.github.prayasj.portkraken.install.InstallManager
import io.github.prayasj.portkraken.install.InstallPhase
import io.github.prayasj.portkraken.install.LinkCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun rememberInstallManager(): InstallManager {
    val context = LocalContext.current
    return remember { (context.applicationContext as PortKrakenApplication).installManager }
}

@Composable
fun rememberUserPrefs(): UserPrefs {
    val context = LocalContext.current
    return remember { (context.applicationContext as PortKrakenApplication).prefs }
}

@Composable
fun rememberDownloadStorage(): DownloadStorage {
    val context = LocalContext.current
    return remember { (context.applicationContext as PortKrakenApplication).storage }
}

/** The name of a storage on screen; the SD card goes by the name Android gives it when it has one. */
@Composable
internal fun storageLabel(choice: StorageChoice, sdLabel: String?): String = when (choice) {
    StorageChoice.INTERNAL -> stringResource(R.string.storage_internal)
    StorageChoice.SD -> sdLabel ?: stringResource(R.string.storage_sd)
}

@Composable
fun rememberSecondScreen(): SecondScreen {
    val context = LocalContext.current
    return remember { (context.applicationContext as PortKrakenApplication).secondScreen }
}

/**
 * Install, update, open and uninstall buttons for [fork], the version of the port the player
 * picked, with progress and errors. With [bar], the keys that go beside the main one, it is the
 * game page's: the other actions are left to its tabs (see [installRows]).
 */
@Composable
internal fun InstallActions(item: PortItem, fork: Fork, manager: InstallManager = rememberInstallManager(), bar: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    val port = item.port
    val phases by manager.phases.collectAsStateWithLifecycle()
    val revision by manager.revision.collectAsStateWithLifecycle()
    LifecycleResumeEffect(manager) {
        manager.refresh()
        manager.resumeReinstall(port)
        onPauseOrDispose { }
    }
    val status = remember(port, fork, revision) { manager.status(port, fork) }
    val phase = phases[port.id] ?: InstallPhase.Idle
    val linked = remember(port, fork, revision) { manager.isLinked(port, fork) }
    var picking by remember { mutableStateOf(false) }
    var confirmAnyway by remember { mutableStateOf(false) }
    var confirmReinstall by remember { mutableStateOf(false) }
    var signatureTarget by remember { mutableStateOf<Release?>(null) }
    var whatsComing by remember { mutableStateOf<List<Release>?>(null) }
    val pending = remember(port.id, revision) { manager.pendingReinstall(port) }
    val prefs = rememberUserPrefs()
    val storage = rememberDownloadStorage()
    val downloadStorage by prefs.downloadStorage.collectAsStateWithLifecycle()
    val portStorage by prefs.portStorage.collectAsStateWithLifecycle()
    // Checked again when the screen comes back, as the card may have been put in or taken out.
    val hasSd = remember(revision) { storage.hasSdCard() }
    val sdLabel = remember(hasSd) { storage.sdLabel() }

    // The user came back from uninstalling a build Android would not update: install the new one.
    LaunchedEffect(status) {
        if (status == PortStatus.NotInstalled) manager.resumeReinstall(port)
    }
    if (confirmAnyway) {
        ConfirmDialog(
            title = stringResource(R.string.install_anyway_title),
            text = stringResource(R.string.install_anyway_text),
            confirm = stringResource(R.string.action_install_anyway),
            onConfirm = {
                confirmAnyway = false
                manager.installAnyway(port.id)
            },
            onDismiss = { confirmAnyway = false },
        )
    }
    if (confirmReinstall) {
        ConfirmDialog(
            title = stringResource(R.string.reinstall_title),
            text = stringResource(R.string.reinstall_text),
            confirm = stringResource(R.string.action_reinstall),
            onConfirm = {
                confirmReinstall = false
                manager.uninstallToReinstall(port)?.let(context::startSafely)
            },
            onDismiss = { confirmReinstall = false },
        )
    }

    LinkDialogs(manager, port, fork, picking) { picking = false }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (phase) {
            is InstallPhase.Downloading -> {
                Text(stringResource(R.string.phase_downloading))
                val progress = phase.progress
                if (progress != null) {
                    LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                TextButton(onClick = { manager.pause(port.id) }, modifier = Modifier.focusRing()) {
                    Text(stringResource(R.string.action_pause))
                }
            }
            is InstallPhase.Paused -> {
                Text(stringResource(R.string.phase_paused))
                LinearProgressIndicator(progress = { phase.progress ?: 0f }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { manager.resume(port.id) }, modifier = Modifier.focusRing()) {
                        Text(stringResource(R.string.action_resume))
                    }
                    TextButton(onClick = { manager.cancelDownload(port.id) }, modifier = Modifier.focusRing()) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            }
            InstallPhase.Verifying -> Busy(stringResource(R.string.phase_verifying))
            InstallPhase.Installing -> Busy(stringResource(R.string.phase_installing))
            InstallPhase.AwaitingUser -> Busy(stringResource(R.string.phase_awaiting_user))
            InstallPhase.NeedsPermission -> {
                Text(stringResource(R.string.needs_permission))
                Button(modifier = Modifier.focusRing(), onClick = {
                    context.startSafely(manager.unknownSourcesSettingsIntent())
                    manager.dismiss(port.id)
                }) { Text(stringResource(R.string.open_settings)) }
            }
            is InstallPhase.Failed -> {
                val error = phase.error
                val conflict = error is InstallError.Check &&
                    error.result is ApkCheckResult.ConflictsWithInstalled
                Text(errorText(error), color = MaterialTheme.colorScheme.error)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when {
                        error.canInstallAnyway() -> TextButton(onClick = { confirmAnyway = true }, modifier = Modifier.focusRing()) {
                            Text(stringResource(R.string.action_install_anyway))
                        }
                        conflict && status != PortStatus.NotInstalled -> TextButton(
                            onClick = {
                                signatureTarget = manager.failedRelease(port.id) ?: fork.release
                            },
                            modifier = Modifier.focusRing(),
                        ) { Text(stringResource(R.string.sig_action_install)) }
                        error == InstallError.Downgrade && status != PortStatus.NotInstalled -> TextButton(
                            onClick = { confirmReinstall = true },
                            modifier = Modifier.focusRing(),
                        ) { Text(stringResource(R.string.action_reinstall)) }
                    }
                    if (error == InstallError.Downgrade) {
                        fork.release?.let { release ->
                            TextButton(
                                onClick = {
                                    context.startSafely(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(fork.notesUrl(release))),
                                    )
                                },
                                modifier = Modifier.focusRing(),
                            ) { Text(stringResource(R.string.sig_action_notes_version, release.tag)) }
                        }
                    }
                    TextButton(onClick = { manager.dismiss(port.id) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.dismiss)) }
                }
            }
            InstallPhase.Idle -> Unit
            is InstallPhase.ReadyToReplace -> Unit
        }

        if (status == PortStatus.NotInstalled && pending != null) {
            Text(stringResource(R.string.sig_resume_banner, port.name), style = MaterialTheme.typography.bodySmall)
            Button(onClick = { manager.resumeReinstall(port) }, modifier = Modifier.focusRing()) {
                Text(stringResource(R.string.sig_resume_action))
            }
        }
        val sigStatus = status
        if (sigStatus is PortStatus.SignatureChanged || sigStatus is PortStatus.PackageChanged) {
            fork.release?.let { target ->
                SignatureChangeCard(item, fork, sigStatus, manager, target) { signatureTarget = target }
            }
        }
        signatureTarget?.let { target ->
            SignatureChangeDialog(item, fork, target) { signatureTarget = null }
        }

        val busy = phase !is InstallPhase.Idle && phase !is InstallPhase.Failed && phase != InstallPhase.NeedsPermission
        val canInstall = fork.release != null && item.compatible && !busy
        val setup = if (status == PortStatus.NotInstalled && canInstall) setupFrom(port, fork) else null
        if (setup != null) SetupButton(port, fork, setup)
        SetupProgress(port)
        val tall = if (bar != null) Modifier.heightIn(min = 50.dp) else Modifier
        val update: @Composable (Modifier) -> Unit = { modifier ->
            if (status is PortStatus.UpdateAvailable) Button(onClick = { manager.install(port, fork) }, enabled = canInstall, modifier = modifier.then(tall).focusRing()) {
                Text(stringResource(R.string.action_update, status.tag))
            }
        }
        // Beside favourite and share there is no room for two: updating goes over them.
        if (bar != null) update(Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            when (status) {
                PortStatus.NotInstalled -> if (setup != null) OutlinedButton(
                    onClick = { manager.install(port, fork) },
                    enabled = canInstall,
                    modifier = Modifier.weight(1f).then(tall).focusRing(),
                ) { Text(stringResource(R.string.setup_only_port)) } else Button(
                    onClick = { manager.install(port, fork) },
                    enabled = canInstall,
                    modifier = Modifier.weight(1f).then(tall).focusRing(),
                ) {
                    val size = fork.release?.let { AbiChoice.assetFor(it, deviceAbis()) }?.size
                    // The bar's page says the size on a chip.
                    if (bar != null) KeyLabel(MingIcons.Download, stringResource(R.string.action_install))
                    else Text(if (size != null) stringResource(R.string.action_install_size, sizeText(size)) else stringResource(R.string.action_install))
                }
                is PortStatus.UpdateAvailable -> {
                    if (bar == null) update(Modifier.weight(1f))
                    OpenButton(manager, item, fork, Modifier.weight(1f).then(tall), game = bar != null)
                }
                PortStatus.UpToDate, PortStatus.UnknownSigner,
                is PortStatus.SignatureChanged, is PortStatus.PackageChanged -> OpenButton(manager, item, fork, Modifier.weight(1f).then(tall), game = bar != null)
                // The package is taken by another version: it has to go first.
                is PortStatus.OtherFork -> OutlinedButton(
                    onClick = { manager.uninstallIntent(port, status.fork)?.let(context::startSafely) },
                    modifier = Modifier.weight(1f).then(tall).focusRing(),
                ) { Text(stringResource(R.string.action_uninstall_other, forkLabel(status.fork))) }
            }
            bar?.invoke()
        }
        // What the update brings: the notes of every release after the installed one.
        if (status is PortStatus.UpdateAvailable) {
            val installedTag = remember(port, fork, revision) { manager.installedTag(port, fork) }
            val coming = remember(fork, installedTag) { fork.releasesSince(installedTag) }
            if (coming.any { it.notes }) {
                TextButton(onClick = { whatsComing = coming }, modifier = Modifier.focusRing()) {
                    Text(stringResource(R.string.notes_whats_coming))
                }
            }
        }
        whatsComing?.let { releases ->
            PortReleaseNotesDialog(
                portId = port.id,
                portName = port.name,
                fork = fork,
                request = PortNotesRequest.Update(releases),
                installedTag = manager.installedTag(port, fork),
                canInstall = { false },
                onInstall = {},
                onDismiss = { whatsComing = null },
            )
        }
        // With an SD card in, the port's page can send this port's download there or back.
        val offersUpdate = status == PortStatus.NotInstalled || status is PortStatus.UpdateAvailable
        if (bar == null && hasSd && offersUpdate && !busy && fork.release != null) {
            val choice = portStorage[port.id] ?: downloadStorage
            val other = if (choice == StorageChoice.SD) StorageChoice.INTERNAL else StorageChoice.SD
            TextButton(onClick = { prefs.setPortStorage(port.id, other) }, modifier = Modifier.focusRing()) {
                Text(stringResource(R.string.download_to, storageLabel(choice, sdLabel)))
            }
        }
        when (status) {
            PortStatus.UnknownSigner ->
                Note(stringResource(if (linked) R.string.status_linked_mismatch else R.string.status_unknown_signer))
            is PortStatus.OtherFork -> Note(stringResource(R.string.status_other_fork, forkLabel(status.fork)))
            is PortStatus.UpdateAvailable -> if (manager.isHeld(port, fork)) {
                Note(stringResource(R.string.status_held, manager.installedTag(port, fork).orEmpty()))
            }
            else -> Unit
        }
        if (status.installed) {
            val installedTag = manager.installedTag(port, fork)
            fork.blockedReason(installedTag)?.let { blocked ->
                Text(
                    blocked.reason?.let { stringResource(R.string.status_blocked_reason, installedTag.orEmpty(), it) }
                        ?: stringResource(R.string.status_blocked, installedTag.orEmpty()),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        if (bar == null && status == PortStatus.NotInstalled && !busy) {
            TextButton(onClick = { picking = true }, modifier = Modifier.focusRing(), contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                Text(stringResource(R.string.action_link))
            }
        }
        if (bar == null && status.installed) {
            val installedSize by produceState<Long?>(null, port, fork, revision) {
                value = withContext(Dispatchers.IO) { manager.installedSize(port, fork) }
            }
            installedSize?.let { Note(stringResource(R.string.installed_size, sizeText(it))) }
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { manager.uninstallIntent(port, fork)?.let(context::startSafely) }, modifier = Modifier.focusRing()) {
                    Text(stringResource(R.string.action_uninstall))
                }
                OutlinedButton(onClick = { manager.appInfoIntent(port, fork)?.let(context::startSafely) }, modifier = Modifier.focusRing()) {
                    Text(stringResource(R.string.action_app_info))
                }
                if (remember { canPinShortcuts(context) }) {
                    val scope = androidx.compose.runtime.rememberCoroutineScope()
                    OutlinedButton(onClick = { manager.packageName(port, fork)?.let { pkg -> scope.launch { pinShortcut(context, port, pkg) } } }, modifier = Modifier.focusRing()) {
                        Text(stringResource(R.string.action_shortcut))
                    }
                }
                if (linked) {
                    OutlinedButton(onClick = { manager.unlink(port, fork) }, modifier = Modifier.focusRing()) {
                        Text(stringResource(R.string.action_unlink))
                    }
                }
            }
        }
    }
}

/** Picking an app the player installed themselves, to link it to this port. */
@Composable
private fun LinkDialogs(manager: InstallManager, port: Port, fork: Fork, picking: Boolean, onClose: () -> Unit) {
    var mismatch by remember { mutableStateOf<LinkCandidate?>(null) }
    if (picking) {
        LinkPickerDialog(
            manager = manager,
            onPick = { app ->
                onClose()
                // A build of another version is linked as that one.
                val match = manager.matchingFork(port, app.packageName)
                if (match != null) manager.link(port, match, app.packageName) else mismatch = app
            },
            onDismiss = onClose,
        )
    }
    mismatch?.let { app ->
        LinkMismatchDialog(
            app = app,
            portName = port.name,
            onLinkAnyway = {
                manager.link(port, fork, app.packageName)
                mismatch = null
            },
            onDismiss = { mismatch = null },
        )
    }
}

/** What [InstallActions] leaves to the game page's tabs: lines of the Game tab, of the More tab, and Uninstall, which goes last. */
internal class InstallRows(val game: List<ListLine>, val own: List<ListLine>, val uninstall: ListLine?)

@Composable
internal fun installRows(item: PortItem, fork: Fork, manager: InstallManager): InstallRows {
    val context = LocalContext.current
    val port = item.port
    val phases by manager.phases.collectAsStateWithLifecycle()
    val revision by manager.revision.collectAsStateWithLifecycle()
    val status = remember(port, fork, revision) { manager.status(port, fork) }
    val phase = phases[port.id] ?: InstallPhase.Idle
    val busy = phase !is InstallPhase.Idle && phase !is InstallPhase.Failed && phase != InstallPhase.NeedsPermission
    val linked = remember(port, fork, revision) { manager.isLinked(port, fork) }
    var picking by remember { mutableStateOf(false) }
    LinkDialogs(manager, port, fork, picking) { picking = false }
    val prefs = rememberUserPrefs()
    val storage = rememberDownloadStorage()
    val downloadStorage by prefs.downloadStorage.collectAsStateWithLifecycle()
    val portStorage by prefs.portStorage.collectAsStateWithLifecycle()
    val hasSd = remember(revision) { storage.hasSdCard() }
    val sdLabel = remember(hasSd) { storage.sdLabel() }
    val scope = rememberCoroutineScope()
    val pins = remember { canPinShortcuts(context) }

    val offersUpdate = status == PortStatus.NotInstalled || status is PortStatus.UpdateAvailable
    val choice = portStorage[port.id] ?: downloadStorage
    val game = listOfNotNull(
        if (!hasSd || !offersUpdate || busy || fork.release == null) null
        else ListLine(MingIcons.Transfer, stringResource(R.string.download_to, storageLabel(choice, sdLabel))) {
            prefs.setPortStorage(port.id, if (choice == StorageChoice.SD) StorageChoice.INTERNAL else StorageChoice.SD)
        },
        if (status != PortStatus.NotInstalled || busy) null
        else ListLine(MingIcons.LinkChain, stringResource(R.string.gp_link), stringResource(R.string.action_link)) { picking = true },
    )
    if (!status.installed) return InstallRows(game, emptyList(), null)
    val own = listOfNotNull(
        if (!pins) null else ListLine(MingIcons.Pin, stringResource(R.string.action_shortcut)) {
            manager.packageName(port, fork)?.let { pkg -> scope.launch { pinShortcut(context, port, pkg) } }
        },
        ListLine(MingIcons.Info, stringResource(R.string.action_app_info)) { manager.appInfoIntent(port, fork)?.let(context::startSafely) },
        if (!linked) null else ListLine(MingIcons.Unlink, stringResource(R.string.action_unlink)) { manager.unlink(port, fork) },
    )
    val uninstall = ListLine(MingIcons.Trash, stringResource(R.string.action_uninstall)) { manager.uninstallIntent(port, fork)?.let(context::startSafely) }
    return InstallRows(game, own, uninstall)
}

private fun InstallError.canInstallAnyway() = this is InstallError.Check && ApkCheck.canOverride(result)

/** Android only installs the new build after the current one is removed. */
private fun InstallError.needsUninstall() = this == InstallError.Downgrade || this is InstallError.Conflict ||
    this is InstallError.Check && result is ApkCheckResult.ConflictsWithInstalled

@Composable
internal fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, keep: String = stringResource(R.string.cancel), logo: Boolean = false) {
    ArtDialog(
        onDismiss, title, text,
        keep = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(keep) } },
        go = { TextButton(onClick = onConfirm, modifier = Modifier.focusRing()) { Text(confirm) } },
        logo = logo,
    )
}

/** Runs what it is given once there is a games folder, asking for it first. */
@Composable
internal fun rememberGamesFolderAsk(): (() -> Unit) -> Unit {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    var then by remember { mutableStateOf<(() -> Unit)?>(null) }
    var asking by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val tree = result.data?.data ?: return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }.onSuccess {
            app.prefs.setGamesFolder(tree.toString())
            then?.invoke()
        }
    }
    if (asking) AlertDialog(
        onDismissRequest = { asking = false },
        title = { Text(stringResource(R.string.games_folder_title)) },
        text = { Text(stringResource(R.string.games_folder_help)) },
        confirmButton = {
            TextButton(onClick = {
                asking = false
                runCatching { pick.launch(gamesFolderPicker()) }
            }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.games_folder_pick)) }
        },
        dismissButton = { TextButton(onClick = { asking = false }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
    return { next ->
        then = next
        asking = true
    }
}

/** The one file a port needs, and the store the player can get it from. */
internal class SetupSource(val asset: io.github.prayasj.portkraken.core.catalog.Asset, val source: FileSource)

/** Where [port]'s files can come from without asking anything more; null when it takes more than one step. */
@Composable
private fun setupFrom(port: Port, fork: Fork): SetupSource? {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    return setupFrom(app, port, fork, sourcesWith(port), connectedSources(), downloads.keys)
}

internal fun setupFrom(app: PortKrakenApplication, port: Port, fork: Fork, have: Set<FileSource>, connected: Set<FileSource>, downloads: Set<String>): SetupSource? {
    val asset = port.assetsFor(fork).singleOrNull() ?: return null
    if (port.isCollection || "${port.id}/${asset.id}" in downloads || !PcSourceRules.canTakeFromInstall(port, asset)) return null
    // The port's own folder is only there once the port has run.
    if (app.storePlans.where(port, asset, "") == StorePlans.Where.NeedPortFolder) return null
    return listOf(FileSource.STEAM, FileSource.GOG, FileSource.EPIC).firstOrNull { it in have && it in connected }?.let { SetupSource(asset, it) }
}

/** "Install with your Epic Games files": the port and its files in one go, after choosing the games folder once. */
@Composable
private fun SetupButton(port: Port, fork: Fork, from: SetupSource) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val ask = rememberGamesFolderAsk()
    fun go() = app.oneTapSetup.start(port, fork, from.source, from.asset)
    Button(
        onClick = { if (app.storePlans.where(port, from.asset, "") == StorePlans.Where.NeedGamesFolder) ask { go() } else go() },
        modifier = Modifier.fillMaxWidth().focusRing(),
    ) { Text(stringResource(R.string.setup_all, storeName(from.source))) }
}

/** The files' side of the one-tap setup: the port's own progress shows by itself. */
@Composable
private fun SetupProgress(port: Port) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val steps by app.oneTapSetup.steps.collectAsStateWithLifecycle()
    val downloads by app.gameDownloads.items.collectAsStateWithLifecycle()
    when (val step = steps[port.id]) {
        OneTapSetup.Step.Planning -> SearchWait(stringResource(R.string.setup_planning))
        is OneTapSetup.Step.Failed -> Text(stringResource(step.message), color = MaterialTheme.colorScheme.error)
        OneTapSetup.Step.NeedsFolder -> Text(stringResource(R.string.setup_in_files), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OneTapSetup.Step.Downloading -> {
            val item = downloads.values.firstOrNull { it.key.substringBefore('/') == port.id } ?: return
            val running = item.status as? GameDownloads.Status.Running
            val fraction = running?.total?.takeIf { it > 0 }?.let { running.bytes.toFloat() / it }
            when {
                item.status == GameDownloads.Status.Done -> Text(stringResource(R.string.setup_files_done))
                fraction != null -> {
                    Text(stringResource(R.string.setup_files))
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                }
                else -> Text(stringResource(R.string.setup_in_files), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        null -> Unit
    }
}

@Composable
private fun OpenButton(manager: InstallManager, item: PortItem, fork: Fork, modifier: Modifier, game: Boolean) {
    // On the game's page it is the main key; a tool or an emulator is opened, not played.
    if (game) Button(onClick = { manager.play(item.port, fork) }, modifier = modifier.focusRing()) {
        KeyLabel(MingIcons.PlayLine, stringResource(if (item.port.isUtility || item.port.isEmulator) R.string.action_open else R.string.pc_play))
    } else OutlinedButton(onClick = { manager.play(item.port, fork) }, modifier = modifier.focusRing()) {
        Text(stringResource(R.string.action_open))
    }
}

@Composable
private fun Busy(label: String) {
    ShortWait(label)
    if (isConsole) LinearProgressIndicator({ 1f }, Modifier.fillMaxWidth())
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** Android's own words on why it refused, which help when PortKraken's guess is not the cause. */
private fun String.withSystemMessage(message: String?): String =
    if (message.isNullOrBlank()) this else "$this\n($message)"

@Composable
internal fun errorText(error: InstallError): String = when (error) {
    InstallError.Network -> stringResource(R.string.error_download)
    InstallError.GitHub -> stringResource(R.string.error_download_github)
    InstallError.InvalidApk -> stringResource(R.string.error_invalid_apk)
    is InstallError.Aborted -> stringResource(R.string.error_aborted).withSystemMessage(error.message)
    InstallError.Storage -> stringResource(R.string.error_storage)
    is InstallError.NoSpace -> stringResource(
        if (error.onSdCard) R.string.error_no_space_sd else R.string.error_no_space,
        sizeText(error.needed),
        sizeText(error.available),
    )
    InstallError.Downgrade -> stringResource(R.string.error_downgrade)
    is InstallError.Blocked -> stringResource(R.string.error_blocked).withSystemMessage(error.message)
    is InstallError.Conflict -> stringResource(R.string.error_conflict).withSystemMessage(error.message)
    is InstallError.Incompatible -> stringResource(R.string.error_incompatible).withSystemMessage(error.message)
    is InstallError.Other -> stringResource(R.string.error_other, error.message.orEmpty())
    is InstallError.Check -> when (val result = error.result) {
        ApkCheckResult.HashUnavailable -> stringResource(R.string.error_hash_unavailable)
        is ApkCheckResult.HashMismatch -> stringResource(R.string.error_hash_mismatch)
        is ApkCheckResult.WrongPackage -> stringResource(R.string.error_wrong_package, result.actual)
        is ApkCheckResult.WrongSigner -> stringResource(R.string.error_wrong_signer)
        is ApkCheckResult.ConflictsWithInstalled -> stringResource(R.string.error_conflict)
        ApkCheckResult.Ok -> ""
    }
}

internal fun Context.startSafely(intent: Intent) {
    try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: ActivityNotFoundException) {
        // Nothing to open: the button simply does nothing on this device.
    }
}

/** How a version is called on screen: its own name, else its repository. */
internal fun forkLabel(fork: Fork): String = fork.name ?: fork.repo
