package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.library.PcHelp
import io.github.prayasj.portkraken.core.library.PcStep
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.ui.theme.LocalPalette

/** What the helper's keys do. [ready] says that a game can be started now. */
internal class HelperActions(
    val ready: Boolean,
    val attempt: (PcStep) -> Unit,
    val skip: (PcStep) -> Unit,
    val keep: () -> Unit,
    val stop: () -> Unit,
    val again: () -> Unit,
    val undo: () -> Unit,
)

@Composable
private fun stepName(step: PcStep): String = when (step.change) {
    PcStep.Change.CPU -> stringResource(R.string.help_cpu)
    PcStep.Change.CRASH_FIX -> stringResource(if (step.value.toBoolean()) R.string.help_crash_on else R.string.help_crash_off)
    PcStep.Change.D3D -> stringResource(if (step.value.toBoolean()) R.string.help_d3d_wine else R.string.help_d3d_dxvk)
    PcStep.Change.SIZE -> stringResource(R.string.help_size, step.value.replace("x", " \u00d7 "))
    PcStep.Change.GENERATE -> stringResource(R.string.help_generate)
    PcStep.Change.CHEATS -> stringResource(R.string.help_cheats)
    PcStep.Change.ARGS -> stringResource(R.string.help_args)
    PcStep.Change.FIX -> stringResource(if (step.value.toBoolean()) R.string.help_fix_on else R.string.help_fix_off)
    PcStep.Change.STEAM -> stringResource(R.string.help_steam)
    PcStep.Change.PROGRAM -> stringResource(R.string.help_program, step.value.replace('\\', '/').substringAfterLast('/'))
}

/** After a start with a change: whether it worked. With [failed] the game is already known not to have. */
@Composable
internal fun HelperAnswer(help: PcHelp, steps: List<PcStep>, failed: Boolean, actions: HelperActions) {
    val step = help.trying ?: return
    val next = help.next(steps)
    PagePanel {
        Text(stringResource(if (failed) R.string.help_failed else R.string.help_asked), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.help_tried, stepName(step)), style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.muted)
        if (next == null) Text(stringResource(R.string.help_done), style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.muted)
        PageButtons {
            val onward = next?.let { stringResource(R.string.help_try_next, stepName(it)) }
            if (failed && next != null) PageButton(onward!!, { actions.attempt(next) }, Modifier.weight(1f), primary = true, enabled = actions.ready)
            PageButton(stringResource(if (failed) R.string.help_keep_anyway else R.string.help_keep), actions.keep, Modifier.weight(1f), primary = !failed)
            if (!failed && next != null) PageButton(onward!!, { actions.attempt(next) }, Modifier.weight(1f), enabled = actions.ready)
            PageButton(stringResource(R.string.help_stop), actions.stop, Modifier.weight(1f))
        }
    }
}

/** The helper's own screen. Until [known] says what can be changed, it only shows what was kept. */
@Composable
internal fun HelperScreen(game: PcGame, help: PcHelp, steps: List<PcStep>, failed: Boolean, actions: HelperActions, known: Boolean, onClose: () -> Unit) {
    val app = LocalContext.current.applicationContext as PortKrakenApplication
    val infos by app.gameInfos.infos.collectAsStateWithLifecycle()
    ArtScreen(game.title, stringResource(R.string.help_open), { at -> FallbackImage(heroArt(game, infos[game.key]), at) }, onClose) {
        PageNote(stringResource(R.string.help_about))
        val next = help.next(steps)
        when {
            help.trying != null -> HelperAnswer(help, steps, failed, actions)
            !known -> ShortWait(stringResource(R.string.one_moment))
            next != null -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PageOne { PageRow(HugeIcons.Stethoscope, stepName(next), stringResource(R.string.help_next)) }
                PageButtons {
                    PageButton(stringResource(R.string.help_try), { actions.attempt(next) }, Modifier.weight(1f), primary = true, enabled = actions.ready)
                    PageButton(stringResource(R.string.help_skip), { actions.skip(next) }, Modifier.weight(1f))
                }
            }
            else -> PagePanel {
                Text(stringResource(R.string.help_done), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(R.string.help_done_text), style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.muted)
                if (help.tried.isNotEmpty()) PageButton(stringResource(R.string.help_over), actions.again, Modifier.fillMaxWidth())
            }
        }
        if (help.kept.isNotEmpty()) PagePanel {
            val names = help.kept.map { stepName(it.step) }.joinToString(", ")
            Text(stringResource(R.string.help_kept, names), style = MaterialTheme.typography.bodyMedium)
            PageButton(stringResource(R.string.help_undo), actions.undo, Modifier.fillMaxWidth())
        }
    }
}
