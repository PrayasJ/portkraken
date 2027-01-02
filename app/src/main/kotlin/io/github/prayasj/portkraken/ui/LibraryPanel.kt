package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.PortSort
import io.github.prayasj.portkraken.core.library.PcAge
import io.github.prayasj.portkraken.core.library.PcFilter
import io.github.prayasj.portkraken.core.library.PcSize
import io.github.prayasj.portkraken.core.library.PcSort
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** A store as a card of the panel: "" is every game, [LibraryPicks.PORTS] the ports. */
internal class PanelStore(val id: String, val name: String, val icon: ImageVector?, val count: Int)

/** What the Filters panel shows and changes. */
internal class LibraryPanelData(
    val picks: LibraryPicks,
    val change: (LibraryPicks) -> Unit,
    val stores: List<PanelStore>,
    /** Whether a Steam family shares something. */
    val family: Boolean,
    /** The player's collections, by id and name. */
    val lists: List<Pair<String, String>>,
    /** How many games each collection holds, by its id. */
    val listSizes: Map<String, Int>,
    val genres: List<String>,
    val tags: List<String>,
    val modes: List<String>,
    /** Original platforms of the catalog, the most common first. */
    val platforms: List<String>,
    /** How many games are left. */
    val shown: Int,
    /** The PC games, to ask their stores about when the panel opens. */
    val games: List<PcGame>,
)

private val PORT_TYPES = listOf("recomp", "decomp", "source-port", "emulator")
private const val TAGS_SHOWN = 24
private const val PLATFORMS_SHOWN = 10

/** A row of the panel, one open at a time. */
private enum class PanelPart(val title: Int) {
    SORT(R.string.pcf_sort), LISTS(R.string.panel_lists), GENRE(R.string.pcf_genre), SIZE(R.string.pcf_size), PLAYERS(R.string.pcf_players),
    SCORE(R.string.pcf_score), YEAR(R.string.pcf_year), TAGS(R.string.pcf_tags), TYPE(R.string.panel_type), PLATFORM(R.string.filters_platform),
}

/**
 * Every way of narrowing and ordering the library, as one list: the quick picks on top, then a row
 * for each kind saying what is set, which opens in place. The stores have their own keys on the
 * library page. From the bottom on a screen held upright, from the side on a wide one.
 */
@Composable
internal fun LibraryPanel(ui: LibraryUi, onClose: () -> Unit) {
    val p = LocalPalette.current
    val data = ui.panel
    val picks = data.picks
    val pc = picks.pc
    val portrait = isPortrait()
    var open by rememberSaveable { mutableStateOf<PanelPart?>(null) }
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    LaunchedEffect(data.games.size) { if (data.games.isNotEmpty()) app.gameInfos.refresh(data.games) }
    val sorted = pc.sort != PcSort.NAME || ui.sort != PortSort.DEFAULT
    // The store stays as picked on the page: it is neither counted nor cleared here.
    val any = picks != LibraryPicks(picks.store) || ui.sort != PortSort.DEFAULT
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onClose)) {
            // Beside the list, under the key that opened it; only a phone held upright has no room for that.
            val side = !portrait || maxWidth >= 600.dp
            val shape = if (side) RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp) else RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
            val size = if (side) Modifier.align(Alignment.CenterEnd).width(minOf(420.dp, maxWidth * 0.72f)).fillMaxHeight()
            else Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(maxHeight * 0.88f)
            Column(
                size.background(p.rail, shape).border(1.dp, p.line, shape).clickable(remember { MutableInteractionSource() }, null) {}
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(if (side) WindowInsetsSides.Vertical + WindowInsetsSides.End else WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)),
            ) {
                Row(Modifier.padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.filters_title), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 24.sp), color = p.text)
                    IconButton(onClick = onClose, modifier = Modifier.focusRing()) { Icon(HugeIcons.Close, contentDescription = stringResource(R.string.pc_close)) }
                }
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
                    QuickPicks(ui)
                    PanelPart.entries.forEach { part ->
                        if (part == PanelPart.LISTS && data.lists.isEmpty() || part == PanelPart.TAGS && data.tags.isEmpty()) return@forEach
                        val set = when (part) {
                            PanelPart.SORT -> if (sorted) listOf(sortLabel(ui)) else emptyList()
                            PanelPart.LISTS -> data.lists.filter { it.first == pc.list }.map { it.second }
                            PanelPart.GENRE -> pc.with.filter { it in data.genres } + pc.without.filter { it in data.genres }.map { stringResource(R.string.panel_not, it) }
                            PanelPart.SIZE -> pc.sizes.map { stringResource(sizeName(it)) }
                            PanelPart.PLAYERS -> pc.modes.toList() + if (pc.controller) listOf(stringResource(R.string.pcf_controller)) else emptyList()
                            PanelPart.SCORE -> if (pc.score > 0) listOf(stringResource(R.string.pcf_at_least, pc.score)) else emptyList()
                            PanelPart.YEAR -> pc.ages.map { ageName(it) }
                            PanelPart.TAGS -> pc.with.filter { it in data.tags && it !in data.genres } + pc.without.filter { it in data.tags && it !in data.genres }.map { stringResource(R.string.panel_not, it) }
                            PanelPart.TYPE -> picks.types.map { typeName(it) }
                            PanelPart.PLATFORM -> picks.platforms.map { platformName(it) }
                        }
                        val value = if (set.isNotEmpty()) set.joinToString(", ") else if (part == PanelPart.SORT) sortLabel(ui) else stringResource(R.string.pcf_any)
                        PartRow(stringResource(part.title), value, set.isNotEmpty(), open == part) { open = part.takeIf { open != part } }
                        if (open == part) Column(Modifier.padding(top = 4.dp, bottom = 10.dp)) { PartChoices(part, ui) }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FootKey(stringResource(R.string.pcf_clear), p.surface, if (any) p.text else p.muted, Modifier.weight(1f)) {
                        data.change(LibraryPicks(picks.store))
                        ui.onSort(PortSort.DEFAULT)
                    }
                    FootKey(pluralStringResource(R.plurals.pcf_show, data.shown, data.shown), p.accent, p.onAccent, Modifier.weight(2f), onClose)
                }
            }
        }
    }
}

@Composable
private fun FootKey(label: String, face: Color, text: Color, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.focusRing().background(face, RoundedCornerShape(14.dp)).clickable(remember { MutableInteractionSource() }, null, onClick = onClick).heightIn(min = 48.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = text, maxLines = 1) }
}

@Composable
private fun PartRow(title: String, value: String, set: Boolean, open: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().focusRing().clickable(remember { MutableInteractionSource() }, null, onClick = onClick).heightIn(min = 52.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = p.text)
        Text(value, Modifier.widthIn(max = 200.dp), style = MaterialTheme.typography.bodySmall, color = if (set) p.accentText else p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(MingIcons.Down, contentDescription = null, tint = p.muted, modifier = Modifier.size(18.dp).rotate(if (open) 180f else 0f))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
}

/** The order in use: the ports' own, or one only PC games have. */
@Composable
private fun sortLabel(ui: LibraryUi): String {
    val pc = ui.panel.picks.pc.sort
    return stringResource(if (pc != PcSort.NAME) sortName(pc) else if (ui.sort == PortSort.DEFAULT) R.string.pcf_by_name else ui.sort.label)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(content: @Composable () -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

/** A pill: filled when picked, struck through when left out. */
@Composable
private fun Choice(label: String, picked: Boolean, out: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        label,
        style = MaterialTheme.typography.titleSmall,
        color = if (picked) p.onAccent else if (out) p.alert else p.muted,
        textDecoration = if (out) TextDecoration.LineThrough else null, maxLines = 1,
        modifier = Modifier.focusRing().background(if (picked) p.accent else p.surface, CircleShape)
            .border(1.dp, if (picked) p.accent else if (out) p.alert else p.raisedEdge, CircleShape)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

/** One of several: a line with a dot. */
@Composable
private fun OneOf(label: String, here: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().focusRing().background(if (here) p.surface else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).heightIn(min = 48.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(20.dp).border(2.dp, if (here) p.accent else p.muted, CircleShape), contentAlignment = Alignment.Center) {
            if (here) Box(Modifier.size(10.dp).background(p.accent, CircleShape))
        }
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = p.text)
    }
}

/** What is asked for most, without opening anything. */
@Composable
private fun QuickPicks(ui: LibraryUi) {
    val data = ui.panel
    val picks = data.picks
    Box(Modifier.padding(top = 4.dp, bottom = 10.dp)) {
        Chips {
            ui.filters.filter { it != Filter.ALL }.forEach { f ->
                Choice(stringResource(f.label), f in picks.only) { data.change(picks.copy(only = picks.only.flip(f))) }
            }
            if (data.family || picks.pc.family != null) listOf(false to R.string.pcf_yours, true to R.string.pcf_family).forEach { (of, name) ->
                Choice(stringResource(name), picks.pc.family == of) { data.change(picks.copy(pc = picks.pc.copy(family = of.takeIf { picks.pc.family != of }))) }
            }
        }
    }
}

@Composable
private fun PartChoices(part: PanelPart, ui: LibraryUi) {
    val data = ui.panel
    val picks = data.picks
    val pc = picks.pc
    fun set(next: PcFilter) = data.change(picks.copy(pc = next))
    // Tap to ask for it, again to leave it out, again to forget it.
    fun turn(name: String) = set(
        when (name) {
            in pc.with -> pc.copy(with = pc.with - name, without = pc.without + name)
            in pc.without -> pc.copy(without = pc.without - name)
            else -> pc.copy(with = pc.with + name)
        },
    )
    var find by rememberSaveable { mutableStateOf("") }
    var all by rememberSaveable(part) { mutableStateOf(false) }
    when (part) {
        PanelPart.SORT -> {
            val byPc = pc.sort != PcSort.NAME
            PortSort.entries.forEach { sort ->
                // The default order is by name, and covers PC games too.
                OneOf(stringResource(if (sort == PortSort.DEFAULT) R.string.pcf_by_name else sort.label), !byPc && ui.sort == sort) {
                    ui.onSort(sort)
                    set(pc.copy(sort = PcSort.NAME))
                }
            }
            PcSort.entries.filter { it != PcSort.NAME }.forEach { sort ->
                OneOf(stringResource(sortName(sort)), pc.sort == sort) {
                    ui.onSort(PortSort.DEFAULT)
                    set(pc.copy(sort = sort))
                }
            }
        }
        PanelPart.LISTS -> {
            OneOf(stringResource(R.string.pcf_any), pc.list.isEmpty()) { set(pc.copy(list = "")) }
            data.lists.forEach { (id, name) -> OneOf(name, pc.list == id) { set(pc.copy(list = id)) } }
        }
        PanelPart.GENRE -> {
            PartHelp(stringResource(R.string.pcf_turn_help))
            Chips { data.genres.forEach { name -> Choice(name, name in pc.with, name in pc.without) { turn(name) } } }
        }
        PanelPart.SIZE -> Chips { PcSize.entries.forEach { s -> Choice(stringResource(sizeName(s)), s in pc.sizes) { data.change(picks.sized(s)) } } }
        PanelPart.PLAYERS -> Chips {
            data.modes.forEach { name -> Choice(name, name in pc.modes) { set(pc.copy(modes = pc.modes.flip(name))) } }
            Choice(stringResource(R.string.pcf_controller), pc.controller) { set(pc.copy(controller = !pc.controller)) }
        }
        PanelPart.SCORE -> {
            OneOf(stringResource(R.string.pcf_any), pc.score == 0) { set(pc.copy(score = 0)) }
            listOf(70, 80, 90, 95).forEach { n -> OneOf(stringResource(R.string.pcf_at_least, n), pc.score == n) { set(pc.copy(score = n)) } }
        }
        PanelPart.YEAR -> Chips { PcAge.entries.reversed().forEach { a -> Choice(ageName(a), a in pc.ages) { set(pc.copy(ages = pc.ages.flip(a))) } } }
        PanelPart.TAGS -> {
            PartHelp(stringResource(R.string.pcf_turn_help))
            androidx.compose.material3.OutlinedTextField(
                find, { find = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), singleLine = true, shape = CircleShape,
                placeholder = { Text(stringResource(R.string.pcf_find_tag)) },
            )
            val found = if (find.isBlank()) data.tags else data.tags.filter { it.contains(find.trim(), ignoreCase = true) }
            val some = if (all) found else found.take(TAGS_SHOWN)
            Chips {
                // A tag asked for or left out stays, to be undone.
                (some + (pc.with + pc.without).filter { it in data.tags && it !in some }).forEach { name -> Choice(name, name in pc.with, name in pc.without) { turn(name) } }
                if (some.size < found.size) TextButton(onClick = { all = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pcf_all_tags, found.size)) }
            }
        }
        PanelPart.TYPE -> Chips { PORT_TYPES.forEach { type -> Choice(typeName(type), type in picks.types) { data.change(picks.copy(types = picks.types.flip(type))) } } }
        PanelPart.PLATFORM -> Chips {
            val some = if (all) data.platforms else data.platforms.take(PLATFORMS_SHOWN)
            (some + picks.platforms.filter { it !in some }).forEach { code ->
                Choice(platformName(code), code in picks.platforms) { data.change(picks.copy(platforms = picks.platforms.flip(code))) }
            }
            if (data.platforms.size > PLATFORMS_SHOWN) TextButton(onClick = { all = !all }, modifier = Modifier.focusRing()) {
                Text(if (all) stringResource(R.string.panel_fewer) else stringResource(R.string.panel_all_platforms, data.platforms.size))
            }
        }
    }
}

@Composable
private fun PartHelp(text: String) =
    Text(text, Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.labelSmall, color = LocalPalette.current.muted)
