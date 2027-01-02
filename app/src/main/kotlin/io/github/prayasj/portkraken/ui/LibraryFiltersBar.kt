package io.github.prayasj.portkraken.ui

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.combinedClickable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.PortSort
import io.github.prayasj.portkraken.core.library.PcSort
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/**
 * The top of the library: the name with search, filters and the view as round keys, under them the
 * stores and the ports as large words, one press each, and then what else is picked, each to take off
 * with a press. The shoulder buttons still step through the filters.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryHeader(ui: LibraryUi, rows: Boolean, onRows: (Boolean) -> Unit, modifier: Modifier) {
    val p = LocalPalette.current
    var open by rememberSaveable { mutableStateOf(false) }
    val picked = pickedChips(ui)
    val upright = isPortrait()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            KrakenTile()
            Text(
                buildAnnotatedString {
                    val name = stringResource(R.string.app_name)
                    // The second half of the name takes the accent.
                    val second = name.indexOfLast { it.isUpperCase() }.takeIf { it > 0 } ?: name.length
                    append(name.substring(0, second))
                    withStyle(SpanStyle(color = p.accentText)) { append(name.substring(second)) }
                },
                if (upright) Modifier.weight(1f) else Modifier, style = MaterialTheme.typography.titleLarge.copy(fontSize = 18.sp, lineHeight = 22.sp), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (!upright) StoreTabs(ui.panel, Modifier.weight(1f))
            if (ui.offline) Tag(stringResource(R.string.offline_badge), color = p.alert, textColor = p.onAlert)
            DownloadKey()
            if (!ui.searching) HeaderKey(HugeIcons.Search, stringResource(R.string.search_games), onClick = ui.onSearch)
            HeaderKey(HugeIcons.Filter, stringResource(R.string.filters_title), picked.size) { open = true }
            HeaderKey(if (rows) MingIcons.Grid else MingIcons.Rows, stringResource(if (rows) R.string.library_grid else R.string.library_rows)) { onRows(!rows) }
        }
        if (ui.searching) ui.searchBar(Modifier.fillMaxWidth())
        if (upright) StoreTabs(ui.panel, Modifier.fillMaxWidth())
        if (picked.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            picked.forEach { (label, drop) ->
                Row(Modifier.focusRing().background(p.ink, ChipShape).press(drop).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = MaterialTheme.typography.titleSmall, color = p.night)
                    Spacer(Modifier.width(6.dp))
                    Icon(HugeIcons.Close, contentDescription = stringResource(R.string.filters_remove), tint = p.night, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
    if (open) LibraryPanel(ui) { open = false }
}

/** A round key of the header, with how many things it has picked. */
@Composable
private fun HeaderKey(icon: ImageVector, label: String, count: Int = 0, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box {
        Box(
            Modifier.focusRing(CircleShape).size(44.dp).background(p.surface, CircleShape).border(1.dp, p.line, CircleShape).clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, contentDescription = label, tint = p.text, modifier = Modifier.size(20.dp)) }
        if (count > 0) Text("$count", Modifier.align(Alignment.TopEnd).background(p.accent, CircleShape).padding(horizontal = 5.dp), style = MaterialTheme.typography.labelSmall, color = p.onAccent)
    }
}

/**
 * Every game, each connected store, the ports and then the player's collections, as round keys, with
 * one at the end to make a collection. The one shown opens out over the room the others leave, with
 * its name and how many games it has; with many of them the row scrolls.
 */
@Composable
private fun StoreTabs(data: LibraryPanelData, modifier: Modifier) {
    val p = LocalPalette.current
    val picks = data.picks
    val list = data.lists.firstOrNull { it.first == picks.pc.list }?.first
    var making by rememberSaveable { mutableStateOf(false) }
    if (making) NewCollectionDialog { making = false }
    val context = LocalContext.current
    val collections by (context.applicationContext as PortKrakenApplication).collections.all.collectAsStateWithLifecycle()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    collections.firstOrNull { it.id == editing }?.let { EditCollectionDialog(it) { editing = null } }
    BoxWithConstraints(modifier) {
        val keys = data.stores.size + data.lists.size + 1
        val open = (maxWidth - (TAB + TAB_GAP) * (keys - 1)).coerceIn(132.dp, 220.dp)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(TAB_GAP, Alignment.CenterHorizontally)) {
            data.stores.forEach { store ->
                // A store stands for its games only while no collection is shown.
                StoreTab(store.name, store.count, store.icon, list == null && picks.store == store.id, open) {
                    data.change(picks.copy(store = store.id, pc = picks.pc.copy(list = "")))
                }
            }
            data.lists.forEach { (id, name) ->
                StoreTab(name, data.listSizes[id] ?: 0, null, list == id, open, ringed = true, onLong = { editing = id }) {
                    data.change(picks.copy(store = "", pc = picks.pc.copy(list = id)))
                }
            }
            Box(
                Modifier.focusRing(CircleShape).size(TAB).clip(CircleShape).border(1.dp, p.line, CircleShape).clickable(role = Role.Button) { making = true },
                contentAlignment = Alignment.Center,
            ) { Icon(MingIcons.Add, contentDescription = stringResource(R.string.collections_new), tint = p.accentText, modifier = Modifier.size(22.dp)) }
        }
    }
}

private val TAB = 48.dp
private val TAB_GAP = 8.dp

/** One key of the row: its icon, or for a collection its first letter, and opened its name and count. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun StoreTab(name: String, count: Int, icon: ImageVector?, on: Boolean, open: Dp, ringed: Boolean = false, onLong: (() -> Unit)? = null, onPick: () -> Unit) {
    val p = LocalPalette.current
    val width by animateDpAsState(if (on) open else TAB, tween(300, easing = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)), label = "tab width")
    val back by animateColorAsState(if (on) p.accent else p.surface, tween(220), label = "tab colour")
    val mark by animateColorAsState(if (on) p.onAccent else p.muted, tween(220), label = "tab mark")
    val words by animateFloatAsState(if (on) 1f else 0f, tween(220), label = "tab name")
    Row(
        Modifier.keepInView(on).focusRing(CircleShape).size(width, TAB).clip(CircleShape).background(back)
            // What the player made is ringed, to tell it from the stores.
            .then(if (ringed && !on) Modifier.border(1.dp, p.secondary, CircleShape) else Modifier)
            .combinedClickable(role = Role.Tab, onLongClick = onLong, onClick = onPick)
            // Closed, only the icon or a letter says which this is.
            .semantics { contentDescription = name; selected = on },
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = mark, modifier = Modifier.size(20.dp))
        else Text(name.take(1).uppercase(), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold), color = mark)
        if (words > 0f) Row(
            // Cut by the tab's edge while it opens, not wrapped.
            Modifier.weight(1f, fill = false).wrapContentWidth(Alignment.Start, unbounded = true).padding(start = 8.dp).graphicsLayer { alpha = words },
        ) {
            Text(name, Modifier.alignByBaseline().widthIn(max = 150.dp), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold), color = mark, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            Text("$count", Modifier.alignByBaseline().padding(start = 5.dp), style = MaterialTheme.typography.labelMedium, color = mark.copy(alpha = 0.8f), maxLines = 1, softWrap = false)
        }
    }
}

/** What else is picked, each by its name and how to take it off. */
@Composable
private fun pickedChips(ui: LibraryUi): List<Pair<String, () -> Unit>> {
    val data = ui.panel
    val picks = data.picks
    val pc = picks.pc
    fun to(next: LibraryPicks): () -> Unit = { data.change(next) }
    fun filtered(next: io.github.prayasj.portkraken.core.library.PcFilter) = to(picks.copy(pc = next))
    val chips = mutableListOf<Pair<String, () -> Unit>>()
    picks.only.forEach { chips += stringResource(it.label) to to(picks.copy(only = picks.only - it)) }
    picks.types.forEach { chips += typeName(it) to to(picks.copy(types = picks.types - it)) }
    picks.platforms.forEach { chips += platformName(it) to to(picks.copy(platforms = picks.platforms - it)) }
    pc.family?.let { chips += stringResource(if (it) R.string.pcf_family else R.string.pcf_yours) to filtered(pc.copy(family = null)) }
    pc.with.forEach { chips += it to filtered(pc.copy(with = pc.with - it)) }
    pc.without.forEach { chips += stringResource(R.string.panel_not, it) to filtered(pc.copy(without = pc.without - it)) }
    pc.sizes.forEach { chips += stringResource(sizeName(it)) to to(picks.sized(it)) }
    pc.modes.forEach { chips += it to filtered(pc.copy(modes = pc.modes - it)) }
    if (pc.controller) chips += stringResource(R.string.pcf_controller) to filtered(pc.copy(controller = false))
    if (pc.score > 0) chips += stringResource(R.string.pcf_at_least, pc.score) to filtered(pc.copy(score = 0))
    pc.ages.forEach { chips += ageName(it) to filtered(pc.copy(ages = pc.ages - it)) }
    if (pc.sort != PcSort.NAME) chips += stringResource(sortName(pc.sort)) to filtered(pc.copy(sort = PcSort.NAME))
    else if (ui.sort != PortSort.DEFAULT) chips += stringResource(ui.sort.label) to { ui.onSort(PortSort.DEFAULT) }
    return chips
}

@Composable
private fun Modifier.press(onClick: () -> Unit): Modifier = clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
