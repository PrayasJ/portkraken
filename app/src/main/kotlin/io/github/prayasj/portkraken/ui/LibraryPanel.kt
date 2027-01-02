package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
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

private enum class PanelTab(val title: Int, val icon: () -> ImageVector) {
    SHOW(R.string.filters_show, { HugeIcons.Filter }),
    SORT(R.string.panel_sort, { MingIcons.Sort }),
    GAME(R.string.panel_game, { HugeIcons.Joystick }),
    PORTS(R.string.panel_ports, { HugeIcons.Box }),
}

private val PORT_TYPES = listOf("recomp", "decomp", "source-port", "emulator")
private const val TAGS_SHOWN = 24
private const val PLATFORMS_SHOWN = 10

/**
 * Every way of narrowing and ordering the library, in one panel with four tabs: from the bottom on
 * a screen held upright, from the side on a wide one.
 */
@Composable
internal fun LibraryPanel(ui: LibraryUi, onClose: () -> Unit) {
    val p = LocalPalette.current
    val data = ui.panel
    val picks = data.picks
    val portrait = isPortrait()
    var tab by rememberSaveable { mutableStateOf(PanelTab.SHOW) }
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    LaunchedEffect(data.games.size) { if (data.games.isNotEmpty()) app.gameInfos.refresh(data.games) }
    val on = mapOf(
        PanelTab.SHOW to picks.only.size + (if (picks.store.isNotEmpty()) 1 else 0) + (if (picks.pc.family != null) 1 else 0) + (if (picks.pc.list.isNotEmpty()) 1 else 0),
        PanelTab.SORT to if (picks.pc.sort != PcSort.NAME || ui.sort != PortSort.DEFAULT) 1 else 0,
        PanelTab.GAME to picks.pc.let { it.with.size + it.without.size + it.sizes.size + it.modes.size + it.ages.size + (if (it.controller) 1 else 0) + (if (it.score > 0) 1 else 0) },
        PanelTab.PORTS to picks.types.size + picks.platforms.size,
    )
    val any = on.values.sum()
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        BoxWithConstraints(
            Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onClose),
            contentAlignment = if (portrait) Alignment.BottomCenter else Alignment.CenterEnd,
        ) {
            val shape = if (portrait) RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp) else RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
            // No wider or taller than the prototype draws it, on a tablet too.
            val size = if (portrait) Modifier.widthIn(max = 560.dp).fillMaxWidth().height(minOf(680.dp, maxHeight * 0.86f)) else Modifier.width(minOf(620.dp, maxWidth * 0.72f)).fillMaxHeight()
            Column(
                size.background(p.rail, shape).border(1.dp, p.accent, shape).clickable(remember { MutableInteractionSource() }, null) {}
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(if (portrait) WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal else WindowInsetsSides.Vertical + WindowInsetsSides.End)),
            ) {
                Row(Modifier.padding(start = 18.dp, end = 8.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.filters_title), style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp, lineHeight = 24.sp), color = p.text)
                    Text(if (any > 0) stringResource(R.string.panel_on, any) else "", Modifier.weight(1f).padding(start = 10.dp), style = MaterialTheme.typography.bodySmall, color = p.muted)
                    IconButton(onClick = onClose, modifier = Modifier.focusRing()) { Icon(HugeIcons.Close, contentDescription = stringResource(R.string.pc_close)) }
                }
                val body: @Composable (Modifier) -> Unit = { modifier ->
                    // Each tab keeps its own place.
                    val scroll = remember(tab) { androidx.compose.foundation.ScrollState(0) }
                    Column(modifier.verticalScroll(scroll).padding(horizontal = 18.dp).padding(bottom = 16.dp)) {
                        when (tab) {
                            PanelTab.SHOW -> ShowTab(ui)
                            PanelTab.SORT -> SortTab(ui)
                            PanelTab.GAME -> GameTab(data)
                            PanelTab.PORTS -> PortsTab(data)
                        }
                    }
                }
                val tabs: @Composable (Modifier) -> Unit = { modifier ->
                    PanelTab.entries.forEach { t -> TabKey(stringResource(t.title), t.icon(), t == tab, on.getValue(t), modifier) { tab = t } }
                }
                if (portrait) {
                    Row(Modifier.padding(horizontal = 12.dp).background(p.night, RoundedCornerShape(16.dp)).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { tabs(Modifier.weight(1f)) }
                    body(Modifier.weight(1f).fillMaxWidth())
                } else Row(Modifier.weight(1f)) {
                    Column(Modifier.width(104.dp).padding(start = 12.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) { tabs(Modifier.fillMaxWidth()) }
                    body(Modifier.weight(1f).fillMaxHeight())
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
                Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { data.change(LibraryPicks()); ui.onSort(PortSort.DEFAULT) },
                        enabled = any > 0, modifier = Modifier.weight(1f).focusRing(),
                    ) { Text(stringResource(R.string.pcf_clear), maxLines = 1) }
                    Button(onClick = onClose, modifier = Modifier.weight(2f).focusRing()) { Text(pluralStringResource(R.plurals.pcf_show, data.shown, data.shown), maxLines = 1) }
                }
            }
        }
    }
}

@Composable
private fun TabKey(title: String, icon: ImageVector, here: Boolean, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val color = if (here) p.onAccent else p.muted
    Box(
        modifier.focusRing().background(if (here) p.accent else Color.Transparent, RoundedCornerShape(12.dp))
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = color, maxLines = 1)
        }
        if (count > 0) Text(
            "$count", Modifier.align(Alignment.TopEnd).padding(end = 10.dp).background(p.text, CircleShape).padding(horizontal = 5.dp),
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp), color = p.night,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.Group(title: String, help: String? = null, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Row(Modifier.padding(top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp), color = p.muted)
        if (help != null) Text(help, style = MaterialTheme.typography.labelSmall, color = p.muted, maxLines = 2)
    }
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
}

/** A pill: outlined until picked, struck through when left out. */
@Composable
private fun Choice(label: String, picked: Boolean, out: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Text(
        label,
        style = MaterialTheme.typography.titleSmall,
        color = if (picked) p.onAccent else if (out) p.alert else p.muted,
        textDecoration = if (out) TextDecoration.LineThrough else null, maxLines = 1,
        modifier = Modifier.focusRing().background(if (picked) p.accent else Color.Transparent, CircleShape)
            .border(1.dp, if (picked) p.accentText else if (out) p.alert else p.line, CircleShape)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClick).padding(horizontal = 14.dp, vertical = 9.dp),
    )
}

@Composable
private fun ColumnScope.ShowTab(ui: LibraryUi) {
    val p = LocalPalette.current
    val data = ui.panel
    val picks = data.picks
    val shape = RoundedCornerShape(16.dp)
    Text(
        stringResource(R.string.panel_store).uppercase(), Modifier.padding(top = 14.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp), color = p.muted,
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        data.stores.forEach { store ->
            val here = picks.store == store.id
            Column(
                Modifier.weight(1f).focusRing().background(if (here) p.accent else Color.Transparent, shape).border(1.dp, if (here) p.accentText else p.line, shape)
                    .clickable(remember { MutableInteractionSource() }, null) { data.change(picks.copy(store = store.id)) }.padding(horizontal = 2.dp, vertical = 9.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                store.icon?.let { Icon(it, contentDescription = null, tint = if (here) p.onAccent else p.text, modifier = Modifier.size(22.dp)) }
                Text(store.name, style = MaterialTheme.typography.titleSmall, color = if (here) p.onAccent else p.text, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                Text("%,d".format(store.count), style = MaterialTheme.typography.labelSmall, color = if (here) p.onAccent else p.muted, maxLines = 1)
            }
        }
    }
    Group(stringResource(R.string.panel_only)) {
        ui.filters.filter { it != Filter.ALL }.forEach { f ->
            Choice(stringResource(f.label), f in picks.only) { data.change(picks.copy(only = picks.only.flip(f))) }
        }
        val ports = picks.store == LibraryPicks.PORTS
        Choice(stringResource(R.string.panel_native), ports) { data.change(picks.copy(store = if (ports) "" else LibraryPicks.PORTS)) }
    }
    if (data.family || picks.pc.family != null) Group(stringResource(R.string.panel_library)) {
        listOf(false to R.string.pcf_yours, true to R.string.pcf_family).forEach { (of, name) ->
            Choice(stringResource(name), picks.pc.family == of) { data.change(picks.copy(pc = picks.pc.copy(family = of.takeIf { picks.pc.family != of }))) }
        }
    }
    if (data.lists.isNotEmpty()) Group(stringResource(R.string.panel_lists)) {
        data.lists.forEach { (id, name) ->
            Choice(name, picks.pc.list == id) { data.change(picks.copy(pc = picks.pc.copy(list = if (picks.pc.list == id) "" else id))) }
        }
    }
}

@Composable
private fun ColumnScope.SortTab(ui: LibraryUi) {
    val data = ui.panel
    val picks = data.picks
    val byPc = picks.pc.sort != PcSort.NAME
    Spacer(Modifier.height(8.dp))
    PortSort.entries.forEach { sort ->
        // The default order is by name, and covers PC games too.
        SortRow(stringResource(if (sort == PortSort.DEFAULT) R.string.pcf_by_name else sort.label), !byPc && ui.sort == sort) {
            ui.onSort(sort)
            data.change(picks.copy(pc = picks.pc.copy(sort = PcSort.NAME)))
        }
    }
    PcSort.entries.filter { it != PcSort.NAME }.forEach { sort ->
        SortRow(stringResource(sortName(sort)), picks.pc.sort == sort) {
            ui.onSort(PortSort.DEFAULT)
            data.change(picks.copy(pc = picks.pc.copy(sort = sort)))
        }
    }
}

@Composable
private fun SortRow(label: String, here: Boolean, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().focusRing().clickable(remember { MutableInteractionSource() }, null, onClick = onClick).heightIn(min = 44.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, color = if (here) p.text else p.muted)
        Box(Modifier.size(18.dp).border(2.dp, if (here) p.accent else p.muted, CircleShape), contentAlignment = Alignment.Center) {
            if (here) Box(Modifier.size(8.dp).background(p.accent, CircleShape))
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(p.line))
}

@Composable
private fun ColumnScope.GameTab(data: LibraryPanelData) {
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
    var all by rememberSaveable { mutableStateOf(false) }
    Group(stringResource(R.string.pcf_genre), stringResource(R.string.pcf_turn_help)) {
        data.genres.forEach { name -> Choice(name, name in pc.with, name in pc.without) { turn(name) } }
    }
    Group(stringResource(R.string.pcf_size)) {
        PcSize.entries.forEach { s -> Choice(stringResource(sizeName(s)), s in pc.sizes) { data.change(picks.sized(s)) } }
    }
    Group(stringResource(R.string.pcf_players)) {
        data.modes.forEach { name -> Choice(name, name in pc.modes) { set(pc.copy(modes = pc.modes.flip(name))) } }
        Choice(stringResource(R.string.pcf_controller), pc.controller) { set(pc.copy(controller = !pc.controller)) }
    }
    Group(stringResource(R.string.pcf_score)) {
        listOf(70, 80, 90, 95).forEach { n -> Choice(stringResource(R.string.pcf_at_least, n), pc.score == n) { set(pc.copy(score = if (pc.score == n) 0 else n)) } }
    }
    Group(stringResource(R.string.pcf_year)) {
        PcAge.entries.reversed().forEach { a -> Choice(ageName(a), a in pc.ages) { set(pc.copy(ages = pc.ages.flip(a))) } }
    }
    if (data.tags.isNotEmpty()) Group(stringResource(R.string.pcf_tags)) {
        androidx.compose.material3.OutlinedTextField(
            find, { find = it }, Modifier.fillMaxWidth(), singleLine = true, shape = CircleShape,
            placeholder = { Text(stringResource(R.string.pcf_find_tag)) },
        )
        val found = if (find.isBlank()) data.tags else data.tags.filter { it.contains(find.trim(), ignoreCase = true) }
        val some = if (all) found else found.take(TAGS_SHOWN)
        // A tag asked for or left out stays, to be undone.
        (some + (pc.with + pc.without).filter { it in data.tags && it !in some }).forEach { name -> Choice(name, name in pc.with, name in pc.without) { turn(name) } }
        if (some.size < found.size) TextButton(onClick = { all = true }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.pcf_all_tags, found.size)) }
    }
}

@Composable
private fun ColumnScope.PortsTab(data: LibraryPanelData) {
    val picks = data.picks
    var all by rememberSaveable { mutableStateOf(false) }
    Group(stringResource(R.string.panel_type)) {
        PORT_TYPES.forEach { type -> Choice(typeName(type), type in picks.types) { data.change(picks.copy(types = picks.types.flip(type))) } }
    }
    Group(stringResource(R.string.filters_platform)) {
        val some = if (all) data.platforms else data.platforms.take(PLATFORMS_SHOWN)
        (some + picks.platforms.filter { it !in some }).forEach { code ->
            Choice(platformName(code), code in picks.platforms) { data.change(picks.copy(platforms = picks.platforms.flip(code))) }
        }
        if (data.platforms.size > PLATFORMS_SHOWN) TextButton(onClick = { all = !all }, modifier = Modifier.focusRing()) {
            Text(if (all) stringResource(R.string.panel_fewer) else stringResource(R.string.panel_all_platforms, data.platforms.size))
        }
    }
}
