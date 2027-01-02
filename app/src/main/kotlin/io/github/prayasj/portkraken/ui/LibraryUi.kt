package io.github.prayasj.portkraken.ui

import io.github.prayasj.portkraken.ui.theme.OnAccent
import io.github.prayasj.portkraken.ui.theme.Ink
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.catalog.PortSort
import io.github.prayasj.portkraken.core.install.PortStatus
import io.github.prayasj.portkraken.ui.theme.Accent
import io.github.prayasj.portkraken.ui.theme.Night

/**
 * Everything a library layout shows and can do. The library keeps the state (filters, search,
 * selection) and handles the shoulder buttons; each style only lays it out.
 */
internal class LibraryUi(
    /** Which game was last played and when: a Continue pill swiped away stays away until this changes. */
    val goOnStamp: String = "",
    /** PC games without a port that belong in the list as it is filtered, by name. */
    val pc: List<io.github.prayasj.portkraken.sources.PcGame> = emptyList(),
    val pcInfos: Map<String, io.github.prayasj.portkraken.core.library.GameInfo> = emptyMap(),
    /** The keys of those that are on the device. */
    val pcWhole: Set<String> = emptySet(),
    /** Ports in the current filter, platform and search, in the order of [sort]. */
    val items: List<PortItem>,
    val catalogEmpty: Boolean,
    val selected: PortItem?,
    /** The game shown big: the selected one or, until something is, one worth showing. */
    val featured: PortItem?,
    val statuses: Map<String, PortStatus>,
    /** Ports with a signature change the player has not chosen to skip. */
    val signatureChanges: Set<String>,
    val signatureBreakCount: Int,
    val favorites: Set<String>,
    val newIds: Set<String>,
    val filter: Filter,
    /** The filters on offer: New and Dual screen are left out when no port has them (see availableFilters). */
    val filters: List<Filter>,
    val onFilter: (Filter) -> Unit,
    /** Original platforms of the current list with their counts, the most common first. */
    val platforms: List<Pair<String, Int>>,
    val platform: String?,
    val onPlatform: (String?) -> Unit,
    val sort: PortSort,
    /** The order only PC games have, over [sort] when it is not by name. */
    val pcSort: io.github.prayasj.portkraken.core.library.PcSort,
    /** For each store, the ports whose game the player owns there. */
    val owners: Map<String, Set<String>>,
    /** What the Filters panel shows and changes. */
    val panel: LibraryPanelData,
    /** Picks an order. */
    val onSort: (PortSort) -> Unit,
    val offline: Boolean,
    val updates: Int,
    val updatingAll: Boolean,
    val onUpdateAll: () -> Unit,
    val searching: Boolean,
    val query: String,
    val onSearch: () -> Unit,
    val onSettings: () -> Unit,
    val onDiagnostics: () -> Unit,
    /** Opens the port's page. */
    val onOpen: (PortItem) -> Unit,
    /** Opens the port's page from a platform's row, so it suggests that platform's version. */
    val onOpenOn: (PortItem, String?) -> Unit = { item, _ -> onOpen(item) },
    /** The gamepad moved onto this port. */
    val onSelect: (PortItem) -> Unit,
    /** Attach to the selected port's element, so focus comes back to it. */
    val focusTarget: FocusRequester,
    /** The second screen shows the selected port, so this one can leave its details out. */
    val secondShowing: Boolean,
    /** The search field while searching, nothing otherwise. */
    val searchBar: @Composable (Modifier) -> Unit,
    /** What to show when no port matches. */
    val emptyState: @Composable (Modifier) -> Unit,
    /** What was played last, ports and PC games; empty while the list is filtered. */
    val goOn: List<ShelfGame> = emptyList(),
    /** Installed ports, the last played first; empty while the list is filtered. */
    val recent: List<PortItem> = emptyList(),
    /** Games the player owns in some store and has not installed; empty while the list is filtered. */
    val owned: List<PortItem> = emptyList(),
    /** Whether to offer connecting a store, and putting that offer away. */
    val inviteAccounts: Boolean = false,
    val onHideAccounts: () -> Unit = {},
    /** The player's own collections and their games; empty while the list is filtered. */
    val collections: List<Pair<io.github.prayasj.portkraken.core.library.PlayerCollection, List<ShelfGame>>> = emptyList(),
) {
    val selectedIndex: Int get() = items.indexOfFirst { it.port.id == selected?.port?.id }

    fun isFavorite(item: PortItem) = item.port.id in favorites

    fun isInstalled(item: PortItem) = statuses[item.port.id].let { it != null && it != PortStatus.NotInstalled }
}

/** A game on a shelf: a port, or a PC game of a store or the player's own. */
internal sealed interface ShelfGame {
    data class OfPort(val item: PortItem) : ShelfGame
    data class OfPc(val game: io.github.prayasj.portkraken.sources.PcGame, val info: io.github.prayasj.portkraken.core.library.GameInfo?, val installed: Boolean) : ShelfGame
}

/** The library's warning colour for a version that needs an uninstall; readable with dark text. */
internal val SignatureWarn = Color(0xFFFFB27D)

/** A port's corner badge: Update, Installed or New, or none. */
@Composable
internal fun LibraryUi.badge(item: PortItem): Pair<String, Color>? {
    val status = statuses[item.port.id]
    return when {
        item.port.id in signatureChanges ->
            stringResource(R.string.status_signature_badge) to SignatureWarn
        status is PortStatus.UpdateAvailable -> stringResource(R.string.status_update) to Accent
        status != null && status != PortStatus.NotInstalled ->
            stringResource(R.string.status_installed) to MaterialTheme.colorScheme.secondary
        item.port.id in newIds -> stringResource(R.string.status_new) to Color.White
        else -> null
    }
}

/** Platform, type, first genre, dual screen and whether the port runs here, in one line. */
@Composable
internal fun portFacts(item: PortItem): String = listOfNotNull(
    platformLabel(item.port),
    typeName(item.port),
    item.port.genres.firstOrNull()?.let { genreName(it) },
    if (item.port.isCollection) stringResource(R.string.library_games, item.port.games.size) else null,
    if (item.port.dualScreen) stringResource(R.string.dual_screen) else null,
    when {
        item.port.recommendedFork == null -> stringResource(R.string.no_release)
        !item.compatible -> stringResource(R.string.not_compatible)
        else -> null
    },
).joinToString(" · ")

/** Players' reports added up: how many, and the share that play well or are playable. */
internal class ReportSummary(val total: Int, val great: Int, val playable: Int, val broken: Int) {
    val workingPercent: Int get() = if (total == 0) 0 else (100 * (great + playable) / total)
}

internal fun Port.reportSummary() = ReportSummary(
    total = reports.sumOf { it.total },
    great = reports.sumOf { it.great },
    playable = reports.sumOf { it.playable },
    broken = reports.sumOf { it.broken },
)

/** The port's wide art (hero, else first screenshot) over its platform colours. */
@Composable
internal fun PortHero(port: Port, modifier: Modifier = Modifier, alignment: Alignment = Alignment.TopCenter) {
    Box(modifier.background(platformBrush(port.originalPlatform))) {
        FallbackImage(port.art?.backdrops.orEmpty(), alignment = alignment, modifier = Modifier.matchParentSize(), waiting = RectangleShape)
    }
}

/** A small label in a corner of a cover or tile. */
@Composable
internal fun CornerBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = Night,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.background(color, RoundedCornerShape(3.dp)).padding(horizontal = 5.dp, vertical = 2.dp),
    )
}

/**
 * The ports whose new version needs an uninstall, as a warning icon with their count: a label
 * here pushed the header's other icons out of place, so the full text is only the description.
 */
@Composable
internal fun SignatureBreaksButton(count: Int, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.focusRing(CircleShape)) {
        Box {
            Icon(
                MingIcons.Warning,
                contentDescription = stringResource(R.string.sig_update_all_note, count),
                tint = SignatureWarn,
            )
            Text(
                "$count",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF2B1400),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 8.dp, y = (-6).dp)
                    .background(SignatureWarn, CircleShape)
                    .padding(horizontal = 4.dp),
            )
        }
    }
}

/**
 * A portrait header: the name on the left and the buttons on the right of one line, or the name
 * above the buttons when both don't fit. On narrow screens the update and uninstall counters
 * pushed the last buttons past the edge or squeezed them.
 */
@Composable
internal fun HeaderLine(modifier: Modifier, name: @Composable () -> Unit, actions: @Composable () -> Unit) {
    Layout(contents = listOf(name, { Row(verticalAlignment = Alignment.CenterVertically) { actions() } }), modifier = modifier) {
            (nameMeasurables, actionMeasurables), constraints ->
        val width = constraints.maxWidth
        val buttons = actionMeasurables.first().measure(Constraints())
        val title = nameMeasurables.first().measure(Constraints(maxWidth = width))
        if (title.width + buttons.width <= width) {
            val height = maxOf(title.height, buttons.height, constraints.minHeight)
            layout(width, height) {
                title.place(0, (height - title.height) / 2)
                buttons.place(width - buttons.width, (height - buttons.height) / 2)
            }
        } else {
            val height = maxOf(title.height + buttons.height, constraints.minHeight)
            layout(width, height) {
                title.place(0, 0)
                buttons.place(maxOf(0, width - buttons.width), title.height)
            }
        }
    }
}

/** The name of an order, as the sort button and the settings show it. */
internal val PortSort.label: Int
    get() = when (this) {
        PortSort.DEFAULT -> R.string.sort_default
        PortSort.GAME -> R.string.sort_game
        PortSort.ADDED -> R.string.sort_added
        PortSort.UPDATED -> R.string.sort_updated
        PortSort.RATING -> R.string.sort_rating
        PortSort.STARS -> R.string.sort_stars
        PortSort.DOWNLOADS -> R.string.sort_downloads
    }

/** The order after this one, as Select and the sort button cycle them. */
internal fun PortSort.next(): PortSort = PortSort.entries[(ordinal + 1) % PortSort.entries.size]

/** A gamepad button and what it does, for the hint lines at the bottom of some styles. */
@Composable
internal fun ButtonHint(button: String, label: String, color: Color = Ink) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            button,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier
                .background(color.copy(alpha = 0.18f), CircleShape)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
        Spacer(Modifier.width(5.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = color.copy(alpha = 0.85f))
    }
}
