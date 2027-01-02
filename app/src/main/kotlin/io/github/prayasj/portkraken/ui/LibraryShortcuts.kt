package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.Modifier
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
import io.github.prayasj.portkraken.core.library.PlayerCollection
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** Four ways to add to the library or put it in order, each a card that says what it is for. */
@Composable
internal fun ShortcutCards(onSuggest: () -> Unit) {
    var collections by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    if (collections) CollectionsScreen { collections = false }
    if (adding) AddOwnGameDialog { adding = false }
    val openPc = LocalOpenPc.current
    // All four in a line where there is room; held upright they run on past the edge.
    val upright = hasBottomBar()
    Row(if (upright) Modifier.horizontalScroll(rememberScrollState()) else Modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val each = if (upright) Modifier.width(116.dp) else Modifier.weight(1f)
        Shortcut(MingIcons.Grid, R.string.shortcut_collections, R.string.shortcut_collections_hint, each) { collections = true }
        Shortcut(MingIcons.Add, R.string.own_add, R.string.shortcut_add_hint, each) { adding = true }
        Shortcut(MingIcons.Gift, R.string.shortcut_free, R.string.shortcut_free_hint, each, openPc)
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

/** The player's own lists; one pressed is renamed or deleted. */
@Composable
private fun CollectionsScreen(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val all by app.collections.all.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<PlayerCollection?>(null) }
    editing?.let { EditCollectionDialog(it) { editing = null } }
    BannerScreen(stringResource(R.string.shortcut_collections), MingIcons.Layers, onDismiss) {
        if (all.isEmpty()) Text(stringResource(R.string.shortcut_collections_none), color = LocalPalette.current.muted)
        else LineGroup {
            all.forEach { c ->
                GroupLine(c.name, pluralStringResource(R.plurals.shortcut_games, c.ports.size, c.ports.size), { LineIcon(MingIcons.Layers) }, onClick = { editing = c })
            }
        }
    }
}
