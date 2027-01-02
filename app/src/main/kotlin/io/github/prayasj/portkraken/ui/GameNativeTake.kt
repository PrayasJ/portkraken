package io.github.prayasj.portkraken.ui

import android.content.Context
import android.provider.DocumentsContract
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.catalog.Asset
import io.github.prayasj.portkraken.core.catalog.DeliveryMode
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.sources.CopyPlan
import io.github.prayasj.portkraken.core.sources.PcFilesPlan
import io.github.prayasj.portkraken.core.sources.PcSourceRules
import io.github.prayasj.portkraken.core.sources.PcStore
import io.github.prayasj.portkraken.core.sources.SourceMatch
import io.github.prayasj.portkraken.sources.LocalFolderSource
import io.github.prayasj.portkraken.sources.PcCopier
import io.github.prayasj.portkraken.sources.SourceChoices
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.io.File

/** Where the player is in taking a file from GameNative. */
private sealed interface GnStep {
    data object Idle : GnStep
    data object Searching : GnStep
    data object Linux : GnStep
    data object NotFound : GnStep
    data object Failed : GnStep
    data class Candidates(val matches: List<SourceMatch>) : GnStep

    /** A game folder chosen; [plan] once its files were read. */
    data class Chosen(val choice: SourceChoices.Choice, val plan: CopyPlan?) : GnStep
}

/** Whether [port]'s game is surely in the player's GameNative installs (an exact match). */
@Composable
fun inGameNative(port: Port): Boolean {
    val context = LocalContext.current
    val sources by remember(context) { (context.applicationContext as PortKrakenApplication).sourceMatches.sources }.collectAsStateWithLifecycle()
    return port.id in sources[LocalFolderSource.ID].orEmpty()
}

/** Whether the card of [asset] offers "Take from GameNative" now. */
@Composable
fun gameNativeOffered(port: Port, asset: Asset): Boolean {
    val context = LocalContext.current
    val source = remember(context) { (context.applicationContext as PortKrakenApplication).localFolder }
    val state by source.state.collectAsStateWithLifecycle()
    return state is LocalFolderSource.State.Connected && PcSourceRules.canTakeFromInstall(port, asset)
}

/**
 * The GameNative part of a file's card: finds the game among the player's GameNative installs and
 * gives its files to the port as it wants them: the folder to choose in the port (in-app picker),
 * a copy into the port's folder, or a .zip that then goes the usual way ([onZipReady]).
 */
@Composable
fun GameNativeTake(port: Port, asset: Asset, onZipReady: (File, String) -> Unit) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val source = app.localFolder
    val choices = app.sourceChoices
    val copier = app.pcCopier
    val manager = rememberInstallManager()
    val scope = rememberCoroutineScope()
    val key = "${port.id}/${asset.id}"
    var step by remember(key) { mutableStateOf(choices.get(port.id, asset.id)?.let { GnStep.Chosen(it, null) } ?: GnStep.Idle) }
    val copies by copier.copies.collectAsStateWithLifecycle()
    val copy = copies[key]
    var ids by remember(key) { mutableStateOf<Map<String, String>>(emptyMap()) }

    /** Reads the chosen folder's files and plans what the port takes from them. */
    fun choose(choice: SourceChoices.Choice) {
        choices.set(port.id, asset.id, choice)
        step = GnStep.Chosen(choice, null)
        scope.launch {
            step = try {
                val files = source.gameFiles(choice.tree.toUri(), choice.docId)
                ids = files.associate { (entry, id) -> entry.path.trim('/') to id }
                GnStep.Chosen(choice, PcFilesPlan.plan(files.map { it.first }, asset.pcFiles))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                GnStep.Failed
            }
        }
    }

    fun chooseMatch(match: SourceMatch) {
        val tree = source.treeUri() ?: return
        val store = PcStore.entries.firstOrNull { it.label == match.detail } ?: PcStore.OTHER
        choose(SourceChoices.Choice(tree.toString(), match.ref, match.title, store))
    }

    // A remembered folder: its files are read again (the game may have been updated).
    LaunchedEffect(key) { (step as? GnStep.Chosen)?.takeIf { it.plan == null }?.let { choose(it.choice) } }

    val pickByHand = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val tree = result.data?.data ?: return@rememberLauncherForActivityResult
        source.keepGameFolder(tree)
        val docId = DocumentsContract.getTreeDocumentId(tree)
        choose(SourceChoices.Choice(tree.toString(), docId, docId.substringAfterLast('/').substringAfter(':'), PcStore.OTHER))
    }
    val pickTarget = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val chosen = step as? GnStep.Chosen ?: return@rememberLauncherForActivityResult
        val plan = chosen.plan ?: return@rememberLauncherForActivityResult
        if (uri != null) copier.start(key, port.name, plan, chosen.choice.tree.toUri(), ids, PcCopier.Target.Folder(uri))
    }

    // A .zip finished: it goes on as a picked file would.
    LaunchedEffect(copy?.status) {
        val target = copy?.target as? PcCopier.Target.Zip ?: return@LaunchedEffect
        if (copy.status == PcCopier.Status.Done) {
            onZipReady(target.file, target.file.name)
            copier.clear(key)
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (val current = step) {
            GnStep.Idle -> Unit
            GnStep.Searching -> PagePanel { SearchWait(stringResource(R.string.gn_searching)) }
            GnStep.Linux -> PageWarn(stringResource(R.string.gn_linux))
            GnStep.Failed -> PageWarn(stringResource(R.string.gn_read_failed))
            GnStep.NotFound -> PageNote(stringResource(R.string.gn_not_found))
            is GnStep.Candidates -> {
                PageNote(stringResource(R.string.gn_confirm))
                PageList(buildList {
                    current.matches.forEach { match ->
                        add { PageRow(HugeIcons.FolderOpen, match.title, match.detail, onClick = { chooseMatch(match) }) }
                    }
                    add { PageRow(HugeIcons.Search, stringResource(R.string.gn_pick_by_hand), onClick = { pickByHand.launch(source.pickGameFolderIntent()) }) }
                })
            }
            is GnStep.Chosen -> Chosen(port, asset, current, copy, context,
                onOpenPort = {
                    manager.packageName(port)?.let { pkg ->
                        context.packageManager.getLaunchIntentForPackage(pkg)?.let(context::startSafely)
                    }
                },
                onCopyToFolder = { pickTarget.launch(null) },
                onMakeZip = { plan ->
                    val dir = File(app.storage.baseDir(app.prefs.storageFor(port.id)), "assets/${port.id}")
                    copier.start(key, port.name, plan, current.choice.tree.toUri(), ids,
                        PcCopier.Target.Zip(File(dir, "${asset.id}.zip")))
                },
                onCancel = { copier.cancel(key) },
                onOther = {
                    choices.set(port.id, asset.id, null)
                    copier.clear(key)
                    step = GnStep.Idle
                },
            )
        }

        if (step == GnStep.Idle || step == GnStep.NotFound || step == GnStep.Failed) {
            PageList(buildList {
                if (step == GnStep.NotFound) add {
                    PageRow(HugeIcons.Search, stringResource(R.string.gn_pick_by_hand), onClick = { pickByHand.launch(source.pickGameFolderIntent()) })
                }
                add {
                    PageRow(HugeIcons.FolderOpen, stringResource(R.string.gn_take), onClick = {
                        if (PcSourceRules.needsLinuxBuild(asset)) {
                            step = GnStep.Linux
                        } else {
                            step = GnStep.Searching
                            scope.launch {
                                val found = source.find(port, asset)
                                val exact = found.firstOrNull { it.exact }
                                when {
                                    exact != null -> chooseMatch(exact)
                                    found.isNotEmpty() -> step = GnStep.Candidates(found.take(5))
                                    else -> step = GnStep.NotFound
                                }
                            }
                        }
                    })
                }
            })
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chosen(
    port: Port,
    asset: Asset,
    chosen: GnStep.Chosen,
    copy: PcCopier.Copy?,
    context: Context,
    onOpenPort: () -> Unit,
    onCopyToFolder: () -> Unit,
    onMakeZip: (CopyPlan) -> Unit,
    onCancel: () -> Unit,
    onOther: () -> Unit,
) {
    val choice = chosen.choice
    PageNote(stringResource(R.string.gn_found, choice.title, choice.store.label))
    val plan = chosen.plan
    if (plan == null) {
        PagePanel { KrakenBusy(stringResource(R.string.gn_reading), ::reading) }
        return
    }
    if (plan.missingRequired.isNotEmpty()) PageWarn(stringResource(R.string.gn_missing, plan.missingRequired.joinToString(", ")))
    val zip = asset.pcFiles?.delivery == "zip"
    val running = copy?.status == PcCopier.Status.Running
    when {
        copy != null && running -> {
            val p = copy.progress
            PagePanel {
                Text(
                    stringResource(R.string.copy_progress, p.files, p.totalFiles,
                        Formatter.formatShortFileSize(context, p.bytes), Formatter.formatShortFileSize(context, p.totalBytes)),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (p.bytesPerSecond > 0) {
                    Text(
                        stringResource(R.string.gn_speed, Formatter.formatShortFileSize(context, p.bytesPerSecond),
                            p.secondsLeft?.let { DateUtils.formatElapsedTime(it) } ?: "–"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                LinearProgressIndicator(progress = { p.fraction }, modifier = Modifier.fillMaxWidth())
            }
            PageButtons { PageButton(stringResource(R.string.cancel), onCancel, Modifier.weight(1f)) }
            return
        }
        copy?.status is PcCopier.Status.NoSpace -> PageWarn(
            stringResource(R.string.gn_no_space, Formatter.formatShortFileSize(context, (copy.status as PcCopier.Status.NoSpace).missingBytes)),
        )
        copy?.status == PcCopier.Status.Failed -> PageWarn(stringResource(R.string.gn_copy_failed))
        copy?.status == PcCopier.Status.Cancelled -> PageNote(stringResource(R.string.gn_copy_cancelled))
        copy?.status == PcCopier.Status.Done -> ReadyBox { Text(stringResource(R.string.gn_copied), color = OkGreen) }
    }
    PageList(buildList {
        when {
            zip -> add { PageRow(MingIcons.Package, stringResource(R.string.gn_make_zip), onClick = { onMakeZip(plan) }) }
            asset.delivery.mode == DeliveryMode.SHARED_FOLDER && asset.pcFiles != null ->
                add { PageRow(MingIcons.Transfer, stringResource(R.string.gn_copy_folder), onClick = onCopyToFolder) }
            // The port reads the folder itself: say which one to choose in it.
            else -> add {
                PageRow(MingIcons.Play, stringResource(R.string.gn_open_port),
                    stringResource(R.string.gn_pick_path, folderPath(context, choice, plan.root)), onClick = onOpenPort)
            }
        }
        add { PageRow(HugeIcons.Swap, stringResource(R.string.gn_other), onClick = onOther) }
    })
}

/**
 * The chosen folder as the player sees it in a file picker: "Internal storage > GameNative > Steam >
 * steamapps > common > Fallout 2", and the game's root inside it when the catalog says one.
 */
fun folderPath(context: Context, choice: SourceChoices.Choice, root: String = ""): String {
    val docId = choice.docId
    val volume = docId.substringBefore(':', "")
    val volumeLabel = if (volume == "primary" || volume.isEmpty()) context.getString(R.string.gn_internal)
    else (context.applicationContext as PortKrakenApplication).storage.sdLabel() ?: volume
    val segments = docId.substringAfter(':', docId).split('/').filter { it.isNotEmpty() } +
        root.split('/').filter { it.isNotEmpty() }
    return (listOf(volumeLabel) + segments).joinToString(" > ")
}

private val OkGreen = Color(0xFF2E7D32)
