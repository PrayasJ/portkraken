package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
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
 * The search pill with every way of narrowing the list behind one "Filters" key, under them the
 * stores and the ports, one press each, and then what else is picked, each to take off with a press.
 * The shoulder buttons still step through the filters.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FiltersBar(ui: LibraryUi, modifier: Modifier) {
    val p = LocalPalette.current
    var open by rememberSaveable { mutableStateOf(false) }
    val picked = pickedChips(ui)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Searching or not, the field and the key share the line.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (ui.searching) ui.searchBar(Modifier.weight(1f)) else Row(
                Modifier.weight(1f).focusRing().background(p.surface, RoundedCornerShape(p.corner)).press(ui.onSearch).heightIn(min = 48.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(HugeIcons.Search, contentDescription = null, tint = p.muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.search_games), style = MaterialTheme.typography.titleSmall, color = p.muted)
            }
            Row(Modifier.focusRing().background(p.surface, CircleShape).border(1.dp, p.line, CircleShape).press { open = true }.heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(HugeIcons.Filter, contentDescription = null, tint = p.text, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.filters_title) + if (picked.isEmpty()) "" else " · ${picked.size}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = p.text)
            }
        }
        StoreChips(ui.panel)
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

/** Every game, each connected store and the ports, with how many games each has. */
@Composable
private fun StoreChips(data: LibraryPanelData) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        data.stores.forEach { store ->
            val on = data.picks.store == store.id
            val color = if (on) p.onAccent else p.muted
            Row(
                Modifier.focusRing().background(if (on) p.accent else p.surface, CircleShape)
                    .selectable(on, role = Role.Tab) { data.change(data.picks.copy(store = store.id)) }.heightIn(min = 40.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                store.icon?.let { Icon(it, contentDescription = null, tint = color, modifier = Modifier.size(16.dp)) }
                Text(store.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = color, maxLines = 1)
                Text("${store.count}", style = MaterialTheme.typography.labelMedium, color = color.copy(alpha = 0.7f))
            }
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
    data.lists.firstOrNull { it.first == pc.list }?.let { chips += it.second to filtered(pc.copy(list = "")) }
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
