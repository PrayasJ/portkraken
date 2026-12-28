package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
        Column(Modifier.padding(top = if (session.wand != null) 16.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (session.finds) Finder(session)
            session.table?.let { Table(session, it) }
        }
    } }
}

@Composable
private fun Table(session: CheatSession, table: CheatTable) {
    val p = LocalPalette.current
    var asked by remember { mutableStateOf("") }
    var most by remember { mutableStateOf(STEP) }
    Text(stringResource(R.string.och_table), style = MaterialTheme.typography.titleSmall, color = p.accent)
    if (table.entries.size > STEP) OutlinedTextField(asked, { asked = it; most = STEP }, Modifier.fillMaxWidth(), singleLine = true, label = { Text(stringResource(R.string.och_search)) })
    // Headings only while nothing is searched for.
    val lines = remember(asked) { table.entries.indices.filter { i -> table.entries[i].let { e -> if (asked.isBlank()) !e.script else e.kind != null && e.name.contains(asked.trim(), true) } } }
    lines.take(most).forEach { i ->
        val entry = table.entries[i]
        val kind = entry.kind
        val inset = Modifier.padding(start = (entry.depth.coerceAtMost(4) * 10).dp)
        if (kind == null) Text(entry.name, inset, style = MaterialTheme.typography.titleSmall, color = p.muted)
        else Value(session, Spot.Line(i, kind), entry.name.ifEmpty { kind.label }, inset)
    }
    if (lines.size > most) OutlinedButton(onClick = { most += STEP }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.och_more)) }
    if (table.scripts > 0) Text(pluralStringResource(R.plurals.och_scripts, table.scripts, table.scripts), style = MaterialTheme.typography.bodySmall, color = p.muted)
}

/** One value: what it is now, setting it, and holding it there. */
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
    Column(modifier.fillMaxWidth().background(p.surface, CardShape).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall, color = p.text)
                Text(now ?: stringResource(R.string.och_not_there), style = MaterialTheme.typography.bodySmall, color = p.muted)
            }
            Text(stringResource(R.string.och_hold), style = MaterialTheme.typography.labelMedium, color = p.muted)
            Switch(on, onCheckedChange = { hold -> session.hold(spot, if (!hold) null else typed.takeIf { good } ?: now) }, modifier = Modifier.focusRing())
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            NumberField(typed, { typed = it; refused = false }, Modifier.weight(1f), typed.isNotBlank() && !good)
            OutlinedButton(onClick = { scope.launch { refused = !session.set(spot, typed); now = session.now(spot) } }, enabled = good, modifier = Modifier.focusRing()) { Text(stringResource(R.string.wand_run_set)) }
        }
        if (refused) Text(stringResource(R.string.wand_run_refused), style = MaterialTheme.typography.bodySmall, color = p.alert)
    }
}

@Composable
private fun NumberField(text: String, onChange: (String) -> Unit, modifier: Modifier, wrong: Boolean) = OutlinedTextField(
    text, { onChange(it.take(24)) }, modifier, singleLine = true, isError = wrong, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Finder(session: CheatSession) {
    val p = LocalPalette.current
    val search by session.search.collectAsStateWithLifecycle()
    var kind by remember { mutableStateOf(search.kind) }
    var typed by remember { mutableStateOf("") }
    val good = typed.isNotBlank() && kind.write(typed) != null
    val chips = Arrangement.spacedBy(8.dp)
    Text(stringResource(R.string.och_finder), style = MaterialTheme.typography.titleSmall, color = p.accent)
    if (search.busy) {
        ShortWait(stringResource(R.string.och_looking, (search.done * 100).toInt()))
        return
    }
    if (search.failed) Text(stringResource(R.string.och_failed), style = MaterialTheme.typography.bodyMedium, color = p.alert)
    if (!search.started) {
        Text(stringResource(R.string.och_finder_first), style = MaterialTheme.typography.bodySmall, color = p.muted)
        FlowRow(horizontalArrangement = chips, verticalArrangement = chips) {
            ValueKind.entries.forEach { k -> PickChip(k.label, k == kind, reveal = false) { kind = k } }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = chips) {
            NumberField(typed, { typed = it }, Modifier.weight(1f), typed.isNotBlank() && !good)
            OutlinedButton(onClick = { session.first(kind, typed) }, enabled = good, modifier = Modifier.focusRing()) { Text(stringResource(R.string.och_find)) }
        }
        return
    }
    Text(pluralStringResource(R.plurals.och_places, search.count, search.count) + if (search.cut) " " + stringResource(R.string.och_cut) else "", style = MaterialTheme.typography.bodyMedium, color = p.text)
    if (search.count > 0) {
        Text(stringResource(R.string.och_finder_next), style = MaterialTheme.typography.bodySmall, color = p.muted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = chips) {
            NumberField(typed, { typed = it }, Modifier.weight(1f), typed.isNotBlank() && !good)
            OutlinedButton(onClick = { session.next(Next.EXACT, typed) }, enabled = good, modifier = Modifier.focusRing()) { Text(stringResource(R.string.och_is_now)) }
        }
        FlowRow(horizontalArrangement = chips, verticalArrangement = chips) {
            listOf(Next.MORE to R.string.och_grew, Next.LESS to R.string.och_shrank, Next.CHANGED to R.string.och_changed, Next.SAME to R.string.och_same)
                .forEach { (how, name) -> PickChip(stringResource(name), false, reveal = false) { session.next(how) } }
        }
    }
    OutlinedButton(onClick = { session.again() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.och_again)) }
    if (search.count in 1..CheatSession.SHOWN) search.found.forEach { at -> Value(session, Spot.Found(at, search.kind), at.toString(16).uppercase()) }
}

private const val STEP = 40
