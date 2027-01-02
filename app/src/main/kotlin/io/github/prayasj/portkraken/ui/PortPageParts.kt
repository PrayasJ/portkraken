package io.github.prayasj.portkraken.ui

import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.sources.StorePlans
import io.github.prayasj.portkraken.core.sources.PcSourceRules
import io.github.prayasj.portkraken.core.sources.FileSource
import androidx.compose.runtime.LaunchedEffect
import io.github.prayasj.portkraken.ui.theme.Ink
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Fork
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.device.AbiChoice
import io.github.prayasj.portkraken.data.AndroidDevice
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** One section of a port's page: a titled block, or a tab in the styles that use tabs. */
internal class PortTab(val title: String, val group: PortGroup, val content: @Composable () -> Unit)

/** The lines of the Console page's tabs, which gather those sections. */
internal enum class PortGroup { GAMES, FILES, MODS, SAVES, CONTROLS, VERSIONS, REQUIREMENTS, REPORTS, RATING, PROBLEM, IMAGES }

/** The architectures of this device, to pick the APK of a release that publishes one per ABI. */
@Composable
internal fun deviceAbis(): List<String> {
    val context = LocalContext.current
    return remember(context) { AndroidDevice.profile(context).supportedAbis }
}

/** The sections of a port's page, in the order every style shows them. */
@Composable
internal fun portTabs(item: PortItem, galleryHeight: Dp): List<PortTab> {
    val port = item.port
    val fork = pickedFork(port)
    val screenshots = port.art?.screenshots.orEmpty()
    val manager = rememberInstallManager()
    val revision by manager.revision.collectAsStateWithLifecycle()
    val installed = remember(port, revision) { manager.installedFork(port) != null }
    return buildList {
        // A collection's games come first: each has its own files and reports.
        if (port.isCollection) add(PortTab(stringResource(R.string.section_games), PortGroup.GAMES) { CollectionGamesSection(port) })
        if (screenshots.isNotEmpty()) {
            add(PortTab(stringResource(R.string.section_gallery), PortGroup.IMAGES) { ScreenshotRow(screenshots, port.game, height = galleryHeight) })
        }
        val assets = port.assetsFor(fork)
        if (assets.isNotEmpty()) add(PortTab(stringResource(R.string.section_files), PortGroup.FILES) { AssetWizard(port, assets) })
        if (installed && !port.isEmulator) add(PortTab(stringResource(R.string.section_saves), PortGroup.SAVES) { SavesSection(port) })
        val game = !port.isEmulator && !port.isUtility && !port.isCollection
        val hasMods by (LocalContext.current.applicationContext as io.github.prayasj.portkraken.PortKrakenApplication).mods.mods.collectAsStateWithLifecycle()
        // Mods outlive the port: they stay in reach to take their files out.
        if (game && (installed || !hasMods[port.id].isNullOrEmpty())) add(PortTab(stringResource(R.string.section_mods), PortGroup.MODS) { ModsSection(port) })
        if (game) add(PortTab(stringResource(R.string.section_controls), PortGroup.CONTROLS) { ControlsSection(port) })
        add(PortTab(stringResource(R.string.section_requirements), PortGroup.REQUIREMENTS) { RequirementsSection(port, fork) })
        // The picked version's releases and reports (see PortActions).
        if (fork.release != null) add(PortTab(stringResource(R.string.section_versions), PortGroup.VERSIONS) { VersionsSection(item, fork) })
        if (port.forks.isEmpty()) {
            // Only in a collection: its reports there are the ones to show.
            if (port.collections.isNotEmpty()) add(PortTab(stringResource(R.string.section_reports), PortGroup.REPORTS) { CollectionReports(port) })
        } else {
            if (!port.own) add(PortTab(stringResource(R.string.section_rating), PortGroup.RATING) { RatingSection(item, fork) })
            // The shared reports don't know this port; its author's page does.
            else add(PortTab(stringResource(R.string.own_problem), PortGroup.PROBLEM) { ProblemSection(fork) })
            if (!port.own) add(PortTab(stringResource(R.string.section_reports), PortGroup.REPORTS) { ReportsSection(port, fork) })
        }
        if (port.forks.isNotEmpty()) add(
            PortTab(stringResource(R.string.section_forks), PortGroup.VERSIONS) {
                PageList(port.forks.map { fork -> @Composable { ForkRow(fork, recommended = fork == recommendedOnPage(port)) } })
            },
        )
    }
}

/** What the picked version asks of the device. */
@Composable
private fun RequirementsSection(port: Port, fork: Fork) {
    // With one APK per ABI, the requirements name them all, not only the port's own.
    val published = fork.release?.takeIf { it.variants.isNotEmpty() }
        ?.let(AbiChoice::supportedAbis)
    val abis = if (!published.isNullOrEmpty()) published.toList() else port.requirements.abi
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // A port builder needs the game too: say so before the technical lines.
        if (port.isPortBuilder) PageNote(stringResource(R.string.port_builder_note))
        PageList(buildList {
            if (abis.isNotEmpty()) add { PageRow(HugeIcons.Chip, stringResource(R.string.req_abi, abis.joinToString())) }
            add { PageRow(MingIcons.Layers, stringResource(R.string.req_sdk, AndroidDevice.versionName(port.requirements.minSdk))) }
            if (port.requirements.vulkan) add { PageRow(MingIcons.Box, stringResource(R.string.req_vulkan)) }
        })
        if (fork.signature?.unstable == true) PageWarn(stringResource(R.string.sig_unstable_info))
    }
}

/** For a port of the player's own: where to tell its author. */
@Composable
private fun ProblemSection(fork: Fork) {
    val context = LocalContext.current
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PageNote(stringResource(R.string.own_problem_text))
        PageOne {
            PageRow(MingIcons.Github, stringResource(R.string.own_problem_open), onClick = {
                context.startSafely(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/${fork.repo}/issues")))
            })
        }
    }
}

/** One fact for the stats rows: a big value over a small label. */
internal class PortStat(val value: String, val label: String)

/** How well the port runs for players, how many reports, the installed or latest version, the size. */
@Composable
internal fun portStats(item: PortItem): List<PortStat> {
    val port = item.port
    val manager = rememberInstallManager()
    val revision by manager.revision.collectAsStateWithLifecycle()
    val fork = pickedFork(port)
    val status = remember(port, fork, revision) { manager.status(port, fork) }
    val installedTag = remember(port, fork, revision) { manager.installedTag(port, fork) }
    val reports = port.reportSummary()
    val release = fork.release
    return buildList {
        // The stars go first: they tell at a glance how the version is liked.
        val rating = fork.rating ?: port.rating
        if (rating != null && rating.n >= 1) {
            val value = if (rating.shown) "★ " + starText(rating.avg) else "★ –"
            add(PortStat(value, pluralStringResource(R.plurals.stat_ratings, rating.n, rating.n)))
        }
        if (reports.total > 0) {
            add(PortStat("${reports.workingPercent}%", stringResource(R.string.stat_working)))
            add(PortStat(reports.total.toString(), stringResource(R.string.stat_reports)))
        }
        val tag = (if (status.installed) installedTag else null) ?: release?.tag
        tag?.let { add(PortStat(it.removePrefix("v").take(16), stringResource(R.string.stat_version))) }
        release?.let { AbiChoice.assetFor(it, deviceAbis()).size }
            ?.let { add(PortStat(sizeText(it), stringResource(R.string.stat_port_size))) }
        port.downloads?.takeIf { it > 0 }?.let { add(PortStat(countText(it), stringResource(R.string.stat_downloads))) }
    }
}

/**
 * How big the game's own files are, by the source that has them: the store's plan, or the file in the
 * player's RomM. [bytes] is null while the store is asked.
 */
internal class GameSize(val bytes: Long?, val source: FileSource)

/** The game's own size, or null when no connected source knows it. Asks the store once per game. */
@Composable
internal fun gameSize(port: Port): GameSize? {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val fork = pickedFork(port)
    val assets = remember(port, fork) { if (port.isCollection) emptyList() else port.assetsFor(fork).filterNot { it.optional } }
    val sources = sourcesWith(port) intersect connectedSources()
    val store = listOf(FileSource.STEAM, FileSource.GOG, FileSource.EPIC).firstOrNull { it in sources }
    val taken = assets.filter { PcSourceRules.canTakeFromInstall(port, it) }
    val plans by app.storePlans.states.collectAsStateWithLifecycle()
    LaunchedEffect(store, port.id, taken.map { it.id }) { if (store != null) taken.forEach { app.storePlans.request(store, port, it) } }
    if (store != null && taken.isNotEmpty()) {
        val states = taken.map { plans[app.storePlans.key(store, port, it)] }
        if (states.any { it is StorePlans.State.Error }) return null
        if (states.any { it !is StorePlans.State.Ready }) return GameSize(null, store)
        // Several entries of a port can be the same install: the biggest is the game.
        return states.maxOf { (it as StorePlans.State.Ready).planned.plan.totalBytes ?: 0 }.takeIf { it > 0 }?.let { GameSize(it, store) }
    }
    val choices by app.rommChoices.choices.collectAsStateWithLifecycle()
    val romm = assets.mapNotNull { choices["${port.id}/${it.id}"] }.sumOf { it.sizeBytes }
    return if (romm > 0) GameSize(romm, FileSource.ROMM) else null
}

/** [portStats] as a row of small boxes. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PortStats(
    item: PortItem,
    box: Color = Ink.copy(alpha = 0.08f),
    valueStyle: TextStyle = MaterialTheme.typography.titleLarge,
    labelColor: Color = Ink.copy(alpha = 0.7f),
) {
    val shape = RoundedCornerShape(LocalPalette.current.corner)
    // Wraps onto a second line when the screen is narrow, as in portrait.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        portStats(item).forEach { stat ->
            Column(Modifier.background(box, shape).padding(horizontal = 12.dp, vertical = 8.dp)) {
                Text(stat.value, style = valueStyle, maxLines = 1)
                Text(stat.label, style = MaterialTheme.typography.labelMedium, color = labelColor)
            }
        }
    }
}

/** [bytes] as MB, or KB when small; GB from 1 GB on. */
internal fun sizeText(bytes: Long): String = when {
    // In thousands, as Android and the downloads count them.
    bytes >= 10_000_000_000 -> "${(bytes + 500_000_000) / 1_000_000_000} GB"
    bytes >= 1_000_000_000 -> String.format(java.util.Locale.US, "%.1f GB", bytes / 1_000_000_000.0)
    bytes >= 1_000_000 -> "${(bytes + 500_000) / 1_000_000} MB"
    else -> "${((bytes + 500) / 1000).coerceAtLeast(1)} KB"
}

/** A count with the locale's thousands separator (1.234 in Spanish). */
internal fun countText(count: Long): String = java.text.NumberFormat.getIntegerInstance().format(count)
