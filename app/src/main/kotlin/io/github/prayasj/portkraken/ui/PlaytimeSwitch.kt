package io.github.prayasj.portkraken.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.sources.PlayedTime

/** Whether a [store] is told what is played here. */
@Composable
internal fun PlaytimeSwitch(played: PlayedTime, store: String) {
    val tells by played.tells.collectAsStateWithLifecycle()
    val state = stringResource(if (tells) R.string.settings_on else R.string.settings_off)
    GroupLine(
        stringResource(R.string.store_playtime, store), stringResource(R.string.store_playtime_help, store), { LineIcon(Icons.Filled.DateRange) },
        Modifier.semantics(mergeDescendants = true) { toggleableState = ToggleableState(tells); stateDescription = state }, Role.Switch, { played.setTells(!tells) },
    ) { KrakenSwitch(tells) }
}
