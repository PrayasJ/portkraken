package io.github.prayasj.portkraken.ui

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.core.store.Giveaway
import io.github.prayasj.portkraken.core.store.Giveaways
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** A game given away now, and whether the player has it already. */
internal data class FreeGame(val game: Giveaway, val owned: Boolean)

/** The games to show: given away now and not put away; those the player has already come last. */
@Composable
internal fun rememberFreeGames(): List<FreeGame> {
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    val now by app.freeGames.now.collectAsStateWithLifecycle()
    val hidden by app.freeGames.hidden.collectAsStateWithLifecycle()
    // Asked for again when these change: they decide what is owned.
    val epic by app.epic.library.collectAsStateWithLifecycle()
    val gog by app.gog.library.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { app.freeGames.look() }
    LifecycleResumeEffect(Unit) { app.freeGames.back(); onPauseOrDispose {} }
    val time = System.currentTimeMillis()
    return androidx.compose.runtime.remember(now, hidden, epic, gog) {
        now.filter { it.key !in hidden && it.until > time }.map { FreeGame(it, app.freeGames.owned(it)) }.sortedBy { it.owned }
    }
}

@Composable
internal fun FreeGamesRow(all: List<FreeGame>) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = context.applicationContext as PortKrakenApplication
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.free_title), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleLarge, color = p.text)
        Text(stringResource(R.string.free_help), style = MaterialTheme.typography.bodyMedium, color = p.muted)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            all.forEach { (one, owned) ->
                val store = if (one.store == Giveaways.EPIC) FileSource.EPIC else FileSource.GOG
                Row(Modifier.width(400.dp).background(p.surface, CardShape).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(84.dp).aspectRatio(2f / 3f).clip(CoverShape).background(p.raised)) {
                        if (one.cover.isNotEmpty()) FallbackImage(listOf(one.cover), Modifier.matchParentSize(), contentDescription = null, waiting = CoverShape)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(one.title, style = MaterialTheme.typography.titleMedium, color = p.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.free_until, storeName(store), DateUtils.formatDateTime(context, one.until, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)),
                            style = MaterialTheme.typography.bodySmall, color = p.muted)
                        if (owned) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(MingIcons.Check, contentDescription = null, Modifier.size(20.dp), tint = p.installed)
                            Text(stringResource(R.string.free_owned), style = MaterialTheme.typography.labelLarge, color = p.installed)
                        } else Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            app.freeGames.opened(one)
                            context.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(one.claim)))
                        }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.free_add), maxLines = 1) }
                        TextButton(onClick = { app.freeGames.hide(one) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.free_hide), maxLines = 1) }
                        }
                    }
                }
            }
        }
    }
}

/**
 * What is given away now and not yet the player's, as small cards to swipe through on the library
 * page. A press on a card opens the whole list, where one can also be put away.
 */
@Composable
internal fun FreeStrip(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = context.applicationContext as PortKrakenApplication
    val all = rememberFreeGames().filter { !it.owned }
    var list by rememberSaveable { mutableStateOf(false) }
    if (list) FreeGamesScreen { list = false }
    if (all.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // One game takes the line; with more, the next one shows that there is more.
        val wide = if (all.size == 1) maxWidth else minOf(maxWidth * 0.82f, 320.dp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            all.forEach { (one, _) ->
                val store = if (one.store == Giveaways.EPIC) FileSource.EPIC else FileSource.GOG
                val until = DateUtils.formatDateTime(context, one.until, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_ALL)
                val shape = RoundedCornerShape(18.dp)
                Row(
                    Modifier.width(wide).focusRing(shape).background(p.surface, shape).border(1.dp, p.line, shape).clip(shape)
                        .clickable(role = Role.Button) { list = true }.padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(Modifier.size(42.dp, 56.dp).clip(RoundedCornerShape(10.dp)).background(p.raised)) {
                        if (one.cover.isNotEmpty()) FallbackImage(listOf(one.cover), Modifier.matchParentSize(), contentDescription = null)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(one.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold), color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.free_until, storeName(store), until), style = MaterialTheme.typography.labelSmall, color = p.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Box(
                        Modifier.focusRing(CircleShape).clip(CircleShape).background(p.sweep())
                            .clickable(role = Role.Button) {
                                app.freeGames.opened(one)
                                context.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(one.claim)))
                            }.heightIn(min = 44.dp).widthIn(min = 60.dp).padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) { Text(stringResource(R.string.free_get), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold), color = Color.White, maxLines = 1) }
                }
            }
        }
    }
}

/** What is given away now, each with its way to the store's page. */
@Composable
internal fun FreeGamesScreen(onDismiss: () -> Unit) {
    val all = rememberFreeGames()
    val context = LocalContext.current
    val app = context.applicationContext as PortKrakenApplication
    BannerScreen(stringResource(R.string.shortcut_free), MingIcons.Gift, onDismiss) {
        val p = LocalPalette.current
        PageNote(stringResource(if (all.isEmpty()) R.string.free_none else R.string.free_help))
        val across = if (isWide()) 3 else 2
        all.chunked(across).forEach { line ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                line.forEach { (one, owned) ->
                    val store = if (one.store == Giveaways.EPIC) FileSource.EPIC else FileSource.GOG
                    val until = DateUtils.formatDateTime(context, one.until, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_ALL)
                    val shape = RoundedCornerShape(16.dp)
                    Column(Modifier.weight(1f).background(p.surface, shape).border(1.dp, p.accent, shape).padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(3f / 4f).clip(CoverShape).background(p.raised)) {
                            if (one.cover.isNotEmpty()) FallbackImage(listOf(one.cover), Modifier.matchParentSize(), contentDescription = null, waiting = CoverShape)
                        }
                        Text(one.title, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.titleSmall, color = p.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(stringResource(R.string.free_until, storeName(store), until), style = MaterialTheme.typography.bodySmall, color = p.muted, minLines = 2, maxLines = 2)
                        if (owned) Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(MingIcons.Check, contentDescription = null, Modifier.size(20.dp), tint = p.installed)
                            Text(stringResource(R.string.free_owned), style = MaterialTheme.typography.labelLarge, color = p.installed, maxLines = 2)
                        } else {
                            PageButton(stringResource(R.string.free_add), {
                                app.freeGames.opened(one)
                                context.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse(one.claim)))
                            }, Modifier.fillMaxWidth(), primary = true)
                            TextButton(onClick = { app.freeGames.hide(one) }, modifier = Modifier.align(Alignment.CenterHorizontally).focusRing()) {
                                Text(stringResource(R.string.free_hide), maxLines = 1)
                            }
                        }
                    }
                }
                repeat(across - line.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}
