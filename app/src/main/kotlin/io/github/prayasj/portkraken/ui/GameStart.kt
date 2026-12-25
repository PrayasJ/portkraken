package io.github.prayasj.portkraken.ui

import android.app.Activity
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.amphora.ui.theme.EngineLook
import com.winlator.StartScreen
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.ui.theme.LocalPalette
import io.github.prayasj.portkraken.ui.theme.PortKrakenTheme
import kotlinx.coroutines.delay

/** What covers a Windows game until its first window is there. Always dark: the game's own black follows. */
internal object GameStart : StartScreen {
    override fun create(activity: Activity, name: String, onCancel: Runnable): View = ComposeView(activity).apply {
        setContent { PortKrakenTheme { Starting(name, onCancel::run) } }
    }
}

/** The logo, name and letters for the screens around a game that runs on Wine for Android. */
internal fun lookOfSessions(name: String) {
    EngineLook.name = name
    EngineLook.font = io.github.prayasj.portkraken.ui.theme.Rubik
    EngineLook.mark = { modifier ->
        val clock = rememberClock()
        BoxWithConstraints(modifier) { Kraken(maxWidth, Color(0xFF7A55E6), Color.Black) { swimming(clock.value) } }
    }
}

@Composable
private fun Starting(name: String, onCancel: () -> Unit) {
    val p = LocalPalette.current
    var step by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        // There is nothing to measure while Windows starts, so the line goes by the time it usually takes.
        delay(9_000); step = 1
        delay(16_000); step = 2
        delay(35_000); step = 3
    }
    val line = when (step) {
        0 -> R.string.pcs_windows
        1 -> R.string.pcs_game
        2 -> R.string.pcs_almost
        else -> R.string.pcs_long
    }
    Box(Modifier.fillMaxSize().background(p.night).padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            KrakenWait(null, size = 190.dp)
            Spacer(Modifier.height(26.dp))
            if (name.isNotEmpty()) Text(name, style = MaterialTheme.typography.headlineMedium, color = p.text,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(8.dp))
            Text(stringResource(line), style = MaterialTheme.typography.bodyLarge, color = p.muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(26.dp))
            OutlinedButton(onClick = onCancel) { Text(stringResource(R.string.pcs_cancel)) }
        }
    }
}
