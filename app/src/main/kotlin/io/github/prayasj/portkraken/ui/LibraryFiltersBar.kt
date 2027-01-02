package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.PortSort
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/**
 * The search pill with every way of narrowing the list behind one "Filters" key, and under them what
 * is picked, each to take off with a press. The shoulder buttons still step through the filters.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun FiltersBar(ui: LibraryUi, modifier: Modifier) {
    val p = LocalPalette.current
    var open by rememberSaveable { mutableStateOf(false) }
    val picked = buildList {
        if (ui.filter != Filter.ALL) add(stringResource(ui.filter.label) to { ui.onFilter(Filter.ALL) })
        ui.platform?.let { add(platformName(it) to { ui.onPlatform(null) }) }
        ui.genre?.let { add(genreName(it) to { ui.onGenre(null) }) }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Searching or not, the field and the key share the line.
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (ui.searching) ui.searchBar(Modifier.weight(1f)) else Row(
                Modifier.weight(1f).focusRing().background(p.surface, RoundedCornerShape(p.corner)).press(ui.onSearch).heightIn(min = 48.dp).padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(HugeIcons.Search, contentDescription = null, tint = p.muted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.search), style = MaterialTheme.typography.titleSmall, color = p.muted)
            }
            Row(Modifier.focusRing().background(p.surface, CircleShape).border(1.dp, p.line, CircleShape).press { open = true }.heightIn(min = 48.dp).padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(HugeIcons.Filter, contentDescription = null, tint = p.text, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.filters_title) + if (picked.isEmpty()) "" else " · ${picked.size}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = p.text)
            }
        }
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
    if (open) ModalBottomSheet(onDismissRequest = { open = false }, containerColor = p.surface) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 24.dp).navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            @Composable
            fun part(title: Int, chips: List<Triple<String, Boolean, () -> Unit>>) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = p.muted, modifier = Modifier.padding(top = 8.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    chips.forEach { (label, on, pick) -> PickChip(label, on, reveal = false, onClick = pick) }
                }
            }
            part(R.string.filters_show, ui.filters.map { f -> Triple(stringResource(f.label), f == ui.filter) { ui.onFilter(f) } })
            part(R.string.filters_platform, (listOf<String?>(null) + ui.platforms.map { it.first }).map { code ->
                Triple(code?.let { platformName(it) } ?: stringResource(R.string.list_all_platforms), code == ui.platform) { ui.onPlatform(code) }
            })
            if (ui.genres.isNotEmpty() || ui.genre != null) part(R.string.genre_title, (listOf<String?>(null) + ui.genres.map { it.first }).map { genre ->
                Triple(genre?.let { genreName(it) } ?: stringResource(R.string.genre_all), genre == ui.genre) { ui.onGenre(genre) }
            })
            part(R.string.sort_title, PortSort.entries.map { sort -> Triple(stringResource(sort.label), sort == ui.sort) { ui.onSort(sort) } })
        }
    }
}

@Composable
private fun Modifier.press(onClick: () -> Unit): Modifier = clickable(remember { MutableInteractionSource() }, null, onClick = onClick)
