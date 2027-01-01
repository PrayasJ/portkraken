package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Star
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
import androidx.compose.ui.unit.dp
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
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Shortcut(ShelfIcon, R.string.shortcut_collections, R.string.shortcut_collections_hint, Modifier.weight(1f)) { collections = true }
            Shortcut(Icons.Filled.Add, R.string.own_add, R.string.shortcut_add_hint, Modifier.weight(1f)) { adding = true }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Shortcut(Icons.Filled.Star, R.string.shortcut_free, R.string.shortcut_free_hint, Modifier.weight(1f), openPc)
            Shortcut(PcIcon, R.string.suggest_title, R.string.shortcut_suggest_hint, Modifier.weight(1f), onSuggest)
        }
    }
    // An own game's copy is followed on the PC games screen, and here.
    AddingOwnGame()
}

@Composable
private fun Shortcut(icon: ImageVector, title: Int, hint: Int, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier.focusRing(CardShape).background(p.surface, CardShape).clickable(role = Role.Button, onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, tint = p.accentText)
        Text(stringResource(title), style = MaterialTheme.typography.titleSmall, color = p.text, maxLines = 1)
        Text(stringResource(hint), style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1)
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
    BannerScreen(stringResource(R.string.shortcut_collections), ShelfIcon, onDismiss) {
        if (all.isEmpty()) Text(stringResource(R.string.shortcut_collections_none), color = LocalPalette.current.muted)
        else LineGroup {
            all.forEach { c ->
                GroupLine(c.name, pluralStringResource(R.plurals.shortcut_games, c.ports.size, c.ports.size), { LineIcon(ShelfIcon) }, onClick = { editing = c })
            }
        }
    }
}
