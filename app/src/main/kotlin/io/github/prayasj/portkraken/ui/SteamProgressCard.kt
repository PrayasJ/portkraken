package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.steam.SteamAchievement
import io.github.prayasj.portkraken.core.steam.SteamProgress
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private val IconShape = RoundedCornerShape(10.dp)

/** Playtime and achievements of a game from the player's Steam account. Nothing until Steam answered. */
@Composable
internal fun SteamProgressCard(game: PcGame) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val id = game.id.toIntOrNull() ?: return
    if (!app.windowsGames.canHaveSteam(game)) return
    val all by app.steam.progress.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    // Also on the way back from the game, once Steam had a moment to take in how it went.
    LifecycleResumeEffect(id) {
        val asking = scope.launch {
            app.steam.refreshProgress(id)
            delay(AGAIN_MS)
            app.steam.refreshProgress(id)
        }
        onPauseOrDispose { asking.cancel() }
    }
    val progress = all[id] ?: return
    if ((progress.minutes ?: 0) == 0 && progress.achievements.isEmpty()) return
    var open by remember(id) { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val any = progress.achievements.isNotEmpty()
    Column(
        Modifier.fillMaxWidth().widthIn(max = 900.dp).consoleRing(focused, p.corner).clip(CardShape).background(p.surface)
            .then(if (any) Modifier.clickable(interaction, null, onClickLabel = stringResource(R.string.pcg_achievements_all), role = Role.Button) { open = true } else Modifier)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(stringResource(R.string.pcg_progress), style = MaterialTheme.typography.titleLarge, color = p.text)
                Text(
                    listOfNotNull(
                        progress.minutes?.takeIf { it > 0 }?.let { playedText(it) },
                        if (any) stringResource(R.string.pcg_achievements_count, progress.unlocked, progress.achievements.size) else null,
                    ).joinToString(" \u2022 "),
                    style = MaterialTheme.typography.bodyMedium, color = p.muted,
                )
            }
            if (any) Chevron()
        }
        if (any) {
            Bar(progress)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                progress.shown.take(if (isPortrait()) 5 else 10).forEach { Picture(it, 48) }
            }
        }
    }
    if (open) Achievements(game.title, progress) { open = false }
}

/** How long an Epic or GOG game was played, by the store's own count. */
@Composable
internal fun StorePlayedCard(game: PcGame) {
    val p = LocalPalette.current
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val played = app.played(game.source) ?: return
    val scope = rememberCoroutineScope()
    // Also on the way back from the game: a moment later, once its end is noted.
    LifecycleResumeEffect(game.id) {
        val asking = scope.launch {
            played.refresh(game.id)
            delay(AGAIN_MS)
            played.refresh(game.id)
        }
        onPauseOrDispose { asking.cancel() }
    }
    val minutes = played.minutes.collectAsStateWithLifecycle().value[game.id]?.takeIf { it > 0 } ?: return
    Column(Modifier.fillMaxWidth().widthIn(max = 900.dp).background(p.surface, CardShape).padding(18.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(stringResource(R.string.pcg_progress), style = MaterialTheme.typography.titleLarge, color = p.text)
        Text(playedText(minutes), style = MaterialTheme.typography.bodyMedium, color = p.muted)
    }
}

@Composable
private fun playedText(minutes: Int): String =
    if (minutes < 60) stringResource(R.string.pcg_played_minutes, minutes) else stringResource(R.string.pcg_played_hours, minutes / 60f)

@Composable
private fun Bar(progress: SteamProgress) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxWidth().height(8.dp).clip(ChipShape).background(p.raised)) {
        Box(Modifier.fillMaxWidth(progress.unlocked.toFloat() / progress.achievements.size).fillMaxHeight().background(p.accent, ChipShape))
    }
}

@Composable
private fun Picture(one: SteamAchievement, size: Int) {
    FallbackImage(listOf(one.icon).filter { it.isNotEmpty() }, Modifier.size(size.dp).clip(IconShape).alpha(if (one.unlocked) 1f else 0.55f), one.title, waiting = IconShape)
}

/** All of a game's achievements: the newest first, then what is left. */
@Composable
private fun Achievements(title: String, progress: SteamProgress, onClose: () -> Unit) {
    val p = LocalPalette.current
    val day = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(p.night).windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(
                Modifier.widthIn(max = 900.dp).fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                IconButton(onClick = onClose, modifier = Modifier.focusRing()) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.back)) }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, color = p.text)
                    Text(stringResource(R.string.pcg_achievements_count, progress.unlocked, progress.achievements.size), style = MaterialTheme.typography.bodyMedium, color = p.muted)
                }
            }
            LazyColumn(
                Modifier.widthIn(max = 900.dp).fillMaxWidth().weight(1f), contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(progress.shown) { one ->
                    // Focusable, so that a controller can move through the list.
                    val interaction = remember { MutableInteractionSource() }
                    val focused by interaction.collectIsFocusedAsState()
                    Row(
                        Modifier.fillMaxWidth().consoleRing(focused, p.corner).background(p.surface, CardShape).clickable(interaction, null) {}.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Picture(one, 56)
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(one.title, style = MaterialTheme.typography.titleMedium, color = if (one.unlocked) p.text else p.muted)
                            if (one.description.isNotEmpty()) Text(one.description, style = MaterialTheme.typography.bodyMedium, color = p.muted)
                        }
                        // Without a time there is no day to show.
                        if (one.unlockedAt > 1) Text(day.format(Date(one.unlockedAt * 1000)), style = MaterialTheme.typography.labelMedium, color = p.muted)
                    }
                }
                if (progress.secrets > 0) item {
                    Text(stringResource(R.string.pcg_achievements_secret, progress.secrets), style = MaterialTheme.typography.bodyMedium, color = p.muted, modifier = Modifier.padding(6.dp))
                }
                item { Text(stringResource(R.string.pcg_achievements_help), style = MaterialTheme.typography.bodySmall, color = p.muted, modifier = Modifier.padding(6.dp)) }
            }
        }
    }
}

private const val AGAIN_MS = 15_000L
