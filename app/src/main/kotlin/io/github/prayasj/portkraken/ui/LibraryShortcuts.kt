package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.library.PlayerCollection
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** Four ways to add to the library or put it in order, each a card that says what it is for. */
@Composable
internal fun ShortcutCards(onSuggest: () -> Unit) {
    var collections by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    var free by rememberSaveable { mutableStateOf(false) }
    if (free) FreeGamesScreen { free = false }
    if (collections) CollectionsScreen { collections = false }
    if (adding) AddOwnGameDialog { adding = false }
    // All four in a line where there is room; held upright they run on past the edge.
    val upright = isPortrait() && !isWide()
    Row(if (upright) Modifier.horizontalScroll(rememberScrollState()) else Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val each = if (upright) Modifier.width(116.dp) else Modifier.weight(1f)
        Shortcut(MingIcons.Grid, R.string.shortcut_collections, R.string.shortcut_collections_hint, each) { collections = true }
        Shortcut(MingIcons.Add, R.string.own_add, R.string.shortcut_add_hint, each) { adding = true }
        Shortcut(MingIcons.Gift, R.string.shortcut_free, R.string.shortcut_free_hint, each) { free = true }
        Shortcut(MingIcons.Bulb, R.string.suggest_title, R.string.shortcut_suggest_hint, each, onSuggest)
    }
    // An own game's copy is followed on the PC games screen, and here.
    AddingOwnGame()
}

@Composable
private fun Shortcut(icon: ImageVector, title: Int, hint: Int, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(p.corner)
    Column(
        modifier.focusRing(shape).background(p.surface, shape).border(1.dp, p.line, shape).clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(icon, contentDescription = null, tint = p.accentText, modifier = Modifier.padding(bottom = 6.dp).size(24.dp))
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp), color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The player's own lists, each a card of its first covers; one pressed is renamed or deleted. */
@Composable
private fun CollectionsScreen(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val all by app.collections.all.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<PlayerCollection?>(null) }
    var making by rememberSaveable { mutableStateOf(false) }
    editing?.let { EditCollectionDialog(it) { editing = null } }
    if (making) NewCollectionDialog { making = false }
    BannerScreen(stringResource(R.string.shortcut_collections), MingIcons.Layers, onDismiss) {
        val ports = LocalBannerPorts.current
        val byId = remember(ports) { ports.associateBy { it.id } }
        val across = if (isWide()) 3 else 2
        // The last place is the card that makes a new list.
        val cards: List<PlayerCollection?> = all + null
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            cards.chunked(across).forEach { line ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    line.forEach { c ->
                        if (c == null) CollectionCard(
                            stringResource(R.string.collections_new), stringResource(R.string.collections_new_hint), Modifier.weight(1f), { making = true },
                        ) { NewMark() }
                        else CollectionCard(c.name, pluralStringResource(R.plurals.shortcut_games, c.ports.size, c.ports.size), Modifier.weight(1f), { editing = c }) {
                            Covers(c.ports.mapNotNull(byId::get).take(4))
                        }
                    }
                    repeat(across - line.size) { Box(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun CollectionCard(name: String, line: String, modifier: Modifier, onClick: () -> Unit, art: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier.pressable(16.dp, onClick = onClick).background(p.surface, RoundedCornerShape(16.dp)).border(1.dp, p.line, RoundedCornerShape(16.dp)).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1f).padding(bottom = 5.dp)) { art() }
        Text(name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(line, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Four covers in a square; a place without a game stays empty. */
@Composable
private fun Covers(ports: List<Port>) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(p.night), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        repeat(2) { row ->
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                repeat(2) { column ->
                    Box(Modifier.weight(1f).fillMaxHeight().clipToBounds(), contentAlignment = Alignment.Center) {
                        ports.getOrNull(row * 2 + column)?.let { port ->
                            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                PortCover(port, Modifier.requiredSize(maxWidth, maxWidth * 1.5f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NewMark() {
    val p = LocalPalette.current
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRoundRect(
                p.accent, cornerRadius = CornerRadius(10.dp.toPx()),
                style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))),
            )
        },
        contentAlignment = Alignment.Center,
    ) { Icon(MingIcons.Add, contentDescription = null, tint = p.accentText, modifier = Modifier.size(28.dp)) }
}

/** Makes an empty list; games are put on it from their pages. */
@Composable
private fun NewCollectionDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { (context.applicationContext as PortKrakenApplication).collections }
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.collections_new)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it.take(40) }, singleLine = true, label = { Text(stringResource(R.string.collections_name)) })
                Text(stringResource(R.string.collections_new_help), style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = { if (store.create(name) != null) onDismiss() }, enabled = name.isNotBlank(), modifier = Modifier.focusRing()) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) } },
    )
}
