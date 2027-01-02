package io.github.prayasj.portkraken.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.sources.PlayedTime

/** The row that says whether a [store] is told what is played here. */
@Composable
internal fun playtimeRow(played: PlayedTime, store: String): @Composable () -> Unit {
    val tells by played.tells.collectAsStateWithLifecycle()
    val title = stringResource(R.string.store_playtime, store)
    val help = stringResource(R.string.store_playtime_help, store)
    return { PageSwitchRow(HugeIcons.Gift, title, help, tells) { played.setTells(it) } }
}
