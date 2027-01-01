package io.github.prayasj.portkraken.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R

/** Asks once whether this install may be counted; nothing is sent before an answer. Only in a build that can count. */
@Composable
fun CountMeDialog(show: Boolean) {
    val stats = (LocalContext.current.applicationContext as PortKrakenApplication).stats
    val counted by stats.counted.collectAsStateWithLifecycle()
    if (!show || !stats.there || counted != null) return
    AlertDialog(
        // Closing it is not an answer: it is asked again next time.
        onDismissRequest = {},
        title = { Text(stringResource(R.string.count_title)) },
        text = { Text(stringResource(R.string.count_text)) },
        confirmButton = { TextButton(onClick = { stats.count(true) }) { Text(stringResource(R.string.count_yes)) } },
        dismissButton = { TextButton(onClick = { stats.count(false) }) { Text(stringResource(R.string.count_no)) } },
    )
}
