package io.github.prayasj.portkraken.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.library.PcAge
import io.github.prayasj.portkraken.core.library.PcEntry
import io.github.prayasj.portkraken.core.library.PcFilter
import io.github.prayasj.portkraken.core.library.PcSize
import io.github.prayasj.portkraken.core.library.PcSort
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.ui.theme.LocalPalette

private const val TAGS_SHOWN = 36

/** Sorting and every filter for the PC games, over their list. The numbers say how many games would be left. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PcFilterPanel(filter: PcFilter, games: List<PcEntry>, stores: List<FileSource>, onChange: (PcFilter) -> Unit, onClose: () -> Unit) {
    val p = LocalPalette.current
    val left = remember(filter, games) { games.filter(filter::accepts) }
    val genres = remember(left, games, filter) { withPicked(PcFilter.genres(left), PcFilter.genres(games), filter) }
    val tags = remember(left, games, filter) { withPicked(PcFilter.tags(left), PcFilter.tags(games), filter) }
    val modes = remember(left, filter) { PcFilter.modes(left).toMap().let { n -> (n.keys + filter.modes).map { it to (n[it] ?: 0) } } }
    var find by remember { mutableStateOf("") }
    var all by remember { mutableStateOf(false) }
    // Tap to ask for it, again to leave it out, again to forget it.
    fun turn(name: String) = onChange(
        when (name) {
            in filter.with -> filter.copy(with = filter.with - name, without = filter.without + name)
            in filter.without -> filter.copy(without = filter.without - name)
            else -> filter.copy(with = filter.with + name)
        },
    )
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().background(p.scrim).clickable(remember { MutableInteractionSource() }, null, onClick = onClose), contentAlignment = Alignment.CenterEnd) {
        Column(
            Modifier.then(if (isPortrait()) Modifier.fillMaxWidth() else Modifier.widthIn(max = 640.dp)).fillMaxHeight().background(p.surface)
                .clickable(remember { MutableInteractionSource() }, null) {}.windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            Row(Modifier.padding(start = 24.dp, end = 16.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.pcf_title), style = MaterialTheme.typography.headlineSmall, color = p.text, modifier = Modifier.weight(1f))
                if (filter.count > 0) TextButton(onClick = { onChange(PcFilter(sort = filter.sort)) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pcf_clear)) }
                IconButton(onClick = onClose, modifier = Modifier.focusRing()) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.pc_close)) }
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(22.dp)) {
                Group(R.string.pcf_sort) {
                    PcSort.entries.forEach { s -> PickChip(stringResource(sortName(s)), filter.sort == s, reveal = false) { onChange(filter.copy(sort = s)) } }
                }
                Group(R.string.pcf_where) {
                    PickChip(stringResource(R.string.pcf_installed), filter.installed, reveal = false) { onChange(filter.copy(installed = !filter.installed)) }
                    // Only where a family shares something.
                    if (filter.family != null || games.any { it.family }) listOf(false to R.string.pcf_yours, true to R.string.pcf_family).forEach { (of, name) ->
                        PickChip("${stringResource(name)}  ${games.count { it.family == of }}", filter.family == of, reveal = false) { onChange(filter.copy(family = of.takeIf { filter.family != of })) }
                    }
                    if (stores.size > 1) stores.forEach { s -> PickChip(storeName(s), s.id in filter.stores, reveal = false) { onChange(filter.copy(stores = filter.stores.flip(s.id))) } }
                }
                if (genres.isNotEmpty()) Group(R.string.pcf_genre, R.string.pcf_turn_help) {
                    genres.forEach { (name, n) -> TurnChip(name, n, filter) { turn(name) } }
                }
                if (tags.isNotEmpty()) Group(R.string.pcf_tags) {
                    androidx.compose.material3.OutlinedTextField(
                        find, { find = it }, Modifier.fillMaxWidth(), singleLine = true, shape = ChipShape,
                        placeholder = { Text(stringResource(R.string.pcf_find_tag)) },
                    )
                    val shown = if (find.isBlank()) tags else tags.filter { it.first.contains(find.trim(), ignoreCase = true) }
                    val some = if (all) shown else shown.take(TAGS_SHOWN)
                    some.forEach { (name, n) -> TurnChip(name, n, filter) { turn(name) } }
                    if (some.size < shown.size) TextButton(onClick = { all = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pcf_all_tags, shown.size)) }
                }
                Group(R.string.pcf_players) {
                    modes.forEach { (name, n) -> PickChip("$name  $n", name in filter.modes, reveal = false) { onChange(filter.copy(modes = filter.modes.flip(name))) } }
                    PickChip(stringResource(R.string.pcf_controller), filter.controller, reveal = false) { onChange(filter.copy(controller = !filter.controller)) }
                }
                Group(R.string.pcf_size) {
                    PcSize.entries.forEach { s -> PickChip(stringResource(sizeName(s)), s in filter.sizes, reveal = false) { onChange(filter.copy(sizes = filter.sizes.flip(s))) } }
                }
                Group(R.string.pcf_score) {
                    listOf(0, 70, 80, 90, 95).forEach { n ->
                        PickChip(if (n == 0) stringResource(R.string.pcf_any) else stringResource(R.string.pcf_at_least, n), filter.score == n, reveal = false) { onChange(filter.copy(score = n)) }
                    }
                }
                Group(R.string.pcf_year) {
                    PcAge.entries.reversed().forEach { a -> PickChip(ageName(a), a in filter.ages, reveal = false) { onChange(filter.copy(ages = filter.ages.flip(a))) } }
                }
            }
            Button(onClick = onClose, modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp).fillMaxWidth().focusRing()) {
                Text(pluralStringResource(R.plurals.pcf_show, left.size, left.size))
            }
        }
    }
}

/** What is left, and also what was picked or left out, which must stay to be undone. */
private fun withPicked(left: List<Pair<String, Int>>, every: List<Pair<String, Int>>, filter: PcFilter): List<Pair<String, Int>> {
    val names = left.mapTo(HashSet()) { it.first }
    return every.filter { (it.first in filter.with || it.first in filter.without) && it.first !in names }.map { it.first to 0 } + left
}

private fun <T> Set<T>.flip(item: T) = if (item in this) this - item else this + item

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Group(title: Int, help: Int? = null, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium, color = p.text)
        if (help != null) Text(stringResource(help), style = MaterialTheme.typography.bodySmall, color = p.muted)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
    }
}

@Composable
private fun TurnChip(name: String, count: Int, filter: PcFilter, onClick: () -> Unit) {
    val p = LocalPalette.current
    val out = name in filter.without
    val picked = name in filter.with
    Text(
        if (out) name else "$name  $count",
        style = MaterialTheme.typography.titleSmall,
        color = if (picked) p.night else if (out) p.alert else p.text,
        textDecoration = if (out) TextDecoration.LineThrough else null, maxLines = 1,
        modifier = Modifier.focusRing().background(if (picked) p.ink else if (out) Color.Transparent else p.raised, ChipShape)
            .then(if (out) Modifier.border(2.dp, p.alert, ChipShape) else Modifier)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(horizontal = 16.dp, vertical = 11.dp),
    )
}

internal fun sortName(sort: PcSort) = when (sort) {
    PcSort.NAME -> R.string.pcf_by_name
    PcSort.SCORE -> R.string.pcf_by_score
    PcSort.POPULAR -> R.string.pcf_by_popular
    PcSort.NEWEST -> R.string.pcf_by_newest
    PcSort.OLDEST -> R.string.pcf_by_oldest
    PcSort.SMALLEST -> R.string.pcf_by_smallest
    PcSort.BIGGEST -> R.string.pcf_by_biggest
}

private fun sizeName(size: PcSize) = when (size) {
    PcSize.TINY -> R.string.pcf_size_tiny
    PcSize.SMALL -> R.string.pcf_size_small
    PcSize.MEDIUM -> R.string.pcf_size_medium
    PcSize.BIG -> R.string.pcf_size_big
    PcSize.HUGE -> R.string.pcf_size_huge
}

@Composable
private fun ageName(age: PcAge) = when (age) {
    PcAge.OLD -> stringResource(R.string.pcf_before_2000)
    PcAge.Y2020 -> stringResource(R.string.pcf_since_2020)
    else -> "${age.from}\u2013${age.until - 1}"
}
