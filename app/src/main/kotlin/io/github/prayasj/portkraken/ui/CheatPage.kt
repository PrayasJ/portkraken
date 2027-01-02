package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.cheats.CheatSession
import io.github.prayasj.portkraken.cheats.CheatSession.Spot
import io.github.prayasj.portkraken.core.cheats.CheatTable
import io.github.prayasj.portkraken.core.cheats.ValueFinder.Next
import io.github.prayasj.portkraken.core.cheats.ValueKind
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import io.github.prayasj.portkraken.ui.theme.PortKrakenTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The player's own table and the value finder, in the menu over the game. */
@Composable
internal fun CheatPage(session: CheatSession) {
    session.wand?.Content()
    // The menu has no surface that would say what color text is.
    PortKrakenTheme { CompositionLocalProvider(LocalContentColor provides LocalPalette.current.text) {
        Column(Modifier.padding(top = if (session.wand != null) 8.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (session.finds) Finder(session)
            session.table?.let { Table(session, it) }
        }
    } }
}

@Composable
private fun Table(session: CheatSession, table: CheatTable) {
    var asked by remember { mutableStateOf("") }
    var most by remember { mutableStateOf(STEP) }
    PageHeading(stringResource(R.string.och_table))
    // Not a PageField: that one asks about the second screen, which the game's process has nothing to do with.
    if (table.entries.size > STEP) OutlinedTextField(asked, { asked = it; most = STEP }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.och_search)) })
    // Headings only while nothing is searched for.
    val lines = remember(asked) { table.entries.indices.filter { i -> table.entries[i].let { e -> if (asked.isBlank()) !e.script else e.kind != null && e.name.contains(asked.trim(), true) } } }
    fun inset(depth: Int) = Modifier.padding(start = (depth.coerceAtMost(4) * 10).dp)
    val shown = lines.take(most)
    var at = 0
    while (at < shown.size) {
        val first = table.entries[shown[at]]
        if (first.kind == null) {
            Box(inset(first.depth)) { PageHeading(first.name) }
            at++
        } else {
            // Values that follow each other share one panel; a heading starts the next.
            val together = shown.subList(at, shown.size).takeWhile { table.entries[it].kind != null }
            PageList(together.map<Int, @Composable () -> Unit> { i ->
                {
                    val entry = table.entries[i]
                    val kind = entry.kind!!
                    Value(session, Spot.Line(i, kind), entry.name.ifEmpty { kind.label }, inset(entry.depth))
                }
            })
            at += together.size
        }
    }
    if (lines.size > most) PageList(listOf { PageRow(MingIcons.Down, stringResource(R.string.och_more), onClick = { most += STEP }, end = {}) })
    if (table.scripts > 0) PageNote(pluralStringResource(R.plurals.och_scripts, table.scripts, table.scripts))
}

/** One value: what it is now and holding it there, and under that setting it. */
@Composable
private fun Value(session: CheatSession, spot: Spot, name: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val scope = rememberCoroutineScope()
    val kept by session.kept.collectAsStateWithLifecycle()
    var now by remember(spot) { mutableStateOf<String?>(null) }
    var typed by remember(spot) { mutableStateOf("") }
    var refused by remember(spot) { mutableStateOf(false) }
    LaunchedEffect(spot) { while (true) { now = session.now(spot); delay(700) } }
    val on = spot in kept
    val good = typed.isNotBlank() && spot.kind.write(typed) != null
    Column(modifier.fillMaxWidth()) {
        PageSwitchRow(MingIcons.Pin, name, stringResource(R.string.och_hold) + " \u2022 " + (now ?: stringResource(R.string.och_not_there)), on) { hold ->
            session.hold(spot, if (!hold) null else typed.takeIf { good } ?: now)
        }
        Row(
            Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            NumberField(typed, { typed = it; refused = false }, Modifier.weight(1f), typed.isNotBlank() && !good)
            PageButton(stringResource(R.string.wand_run_set), { scope.launch { refused = !session.set(spot, typed); now = session.now(spot) } }, Modifier.width(96.dp), enabled = good)
        }
        if (refused) Text(stringResource(R.string.wand_run_refused), Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp), style = MaterialTheme.typography.bodySmall, color = p.alert)
    }
}

@Composable
private fun NumberField(text: String, onChange: (String) -> Unit, modifier: Modifier, wrong: Boolean, label: String? = null) = OutlinedTextField(
    text, { onChange(it.take(24)) }, modifier, singleLine = true, isError = wrong, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
    label = label?.let { { Text(it) } },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Finder(session: CheatSession) {
    val p = LocalPalette.current
    val search by session.search.collectAsStateWithLifecycle()
    var kind by remember { mutableStateOf(search.kind) }
    var typed by remember { mutableStateOf("") }
    val good = typed.isNotBlank() && kind.write(typed) != null
    PageHeading(stringResource(R.string.och_finder))
    if (search.busy) {
        ShortWait(stringResource(R.string.och_looking, (search.done * 100).toInt()))
        return
    }
    if (search.failed) PageWarn(stringResource(R.string.och_failed))
    if (!search.started) {
        PageNote(stringResource(R.string.och_finder_first))
        NumberField(typed, { typed = it }, Modifier.fillMaxWidth(), typed.isNotBlank() && !good, stringResource(R.string.cur_cheats_number))
        // Chips and not a pick row: this is drawn over the running game, where a dialog is best left alone.
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ValueKind.entries.forEach { k -> PickChip(k.label, k == kind, reveal = false) { kind = k } }
        }
        PageButtons { PageButton(stringResource(R.string.och_find), { session.first(kind, typed) }, Modifier.weight(1f), primary = true, enabled = good) }
        return
    }
    Text(pluralStringResource(R.plurals.och_places, search.count, search.count) + if (search.cut) " " + stringResource(R.string.och_cut) else "", style = MaterialTheme.typography.bodyMedium, color = p.text)
    if (search.count > 0) {
        PageNote(stringResource(R.string.och_finder_next))
        NumberField(typed, { typed = it }, Modifier.fillMaxWidth(), typed.isNotBlank() && !good, stringResource(R.string.cur_cheats_number))
        PageList(buildList {
            add { PageRow(MingIcons.Check, stringResource(R.string.och_is_now), onClick = { session.next(Next.EXACT, typed) }, enabled = good, end = {}) }
            listOf(
                Triple(Next.MORE, R.string.och_grew, MingIcons.Up), Triple(Next.LESS, R.string.och_shrank, MingIcons.Down),
                Triple(Next.CHANGED, R.string.och_changed, HugeIcons.Swap), Triple(Next.SAME, R.string.och_same, MingIcons.Pause),
            ).forEach { (how, name, icon) -> add { PageRow(icon, stringResource(name), onClick = { session.next(how) }, end = {}) } }
        })
    }
    PageButtons { PageButton(stringResource(R.string.och_again), { session.again() }, Modifier.weight(1f)) }
    if (search.count in 1..CheatSession.SHOWN && search.found.isNotEmpty()) {
        PageHeading(stringResource(R.string.cur_cheats_found))
        PageList(search.found.map<Long, @Composable () -> Unit> { at -> { Value(session, Spot.Found(at, search.kind), at.toString(16).uppercase()) } })
    }
}

private const val STEP = 40
