package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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

/**
 * Playtime and achievements of a game from the player's Steam account, as the last line of the Play
 * tab's list ([divided] when there are lines over it). Nothing until Steam answered.
 */
@Composable
internal fun SteamProgressCard(game: PcGame, art: List<String>, divided: Boolean) {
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
    val any = progress.achievements.isNotEmpty()
    if (divided) RowDivider()
    PageRow(
        MingIcons.Trophy, stringResource(if (any) R.string.gp_achievements else R.string.pcg_progress),
        listOfNotNull(
            progress.minutes?.takeIf { it > 0 }?.let { playedText(it) },
            if (any) stringResource(R.string.pcg_achievements_count, progress.unlocked, progress.achievements.size) else null,
        ).joinToString(" \u2022 "),
        onClick = if (any) { { open = true } } else null,
    )
    if (open) ArtScreen(game.title, stringResource(R.string.gp_achievements), { at -> FallbackImage(art, at) }, { open = false }) { Achievements(progress) }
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
private fun Picture(one: SteamAchievement, size: Int) {
    FallbackImage(listOf(one.icon).filter { it.isNotEmpty() }, Modifier.size(size.dp).clip(IconShape), one.title, waiting = IconShape)
}

/** All of a game's achievements, the newest first and then what is left, under how far the player is. */
@Composable
private fun Achievements(progress: SteamProgress) {
    val p = LocalPalette.current
    val day = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    // A game can have hundreds: a screenful more at each press.
    var most by remember { mutableStateOf(STEP) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        progress.minutes?.takeIf { it > 0 }?.let {
            val time = if (it < 60) stringResource(R.string.pcg_time_minutes, it) else stringResource(R.string.pcg_time_hours, it / 60f)
            Figure(time, stringResource(R.string.pcg_figure_played), Modifier.weight(1f))
        }
        Figure("${progress.unlocked}/${progress.achievements.size}", stringResource(R.string.pcg_figure_achievements), Modifier.weight(1f))
    }
    PageHeading(stringResource(R.string.gp_achievements))
    PageList(progress.shown.take(most).map { one ->
        {
            // Focusable, so that a controller can move through the list.
            PageRow(
                null, one.title, one.description.ifEmpty { null }, Modifier.restable().dimmed(!one.unlocked), mark = { Picture(one, 44) },
                // Without a time there is no day to show.
                end = { if (one.unlockedAt > 1) Text(day.format(Date(one.unlockedAt * 1000)), style = MaterialTheme.typography.labelMedium, color = p.muted) },
            )
        }
    })
    if (progress.shown.size > most) PageList(listOf { PageRow(MingIcons.Down, stringResource(R.string.och_more), onClick = { most += STEP }, end = {}) })
    if (progress.secrets > 0) PageNote(stringResource(R.string.pcg_achievements_secret, progress.secrets))
    PageNote(stringResource(R.string.pcg_achievements_help))
}

/** A figure large, and what it counts under it. */
@Composable
private fun Figure(value: String, what: String, modifier: Modifier) {
    val p = LocalPalette.current
    Column(modifier.background(p.surface, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Text(value, style = MaterialTheme.typography.titleLarge, color = p.text, maxLines = 1)
        Text(what, style = MaterialTheme.typography.bodySmall, color = p.muted, maxLines = 1)
    }
}

private const val STEP = 60
private const val AGAIN_MS = 15_000L
