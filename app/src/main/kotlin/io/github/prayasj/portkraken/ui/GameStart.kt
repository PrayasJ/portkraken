package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import app.amphora.ui.theme.EngineLook
import io.github.prayasj.portkraken.ui.theme.Rubik

/** The logo, name and letters for the screens around a game that runs on Wine for Android. */
internal fun lookOfSessions(name: String) {
    EngineLook.name = name
    EngineLook.font = Rubik
    EngineLook.mark = { modifier ->
        val clock = rememberClock()
        BoxWithConstraints(modifier) { Kraken(maxWidth, Color(0xFF7A55E6), Color.Black) { swimming(clock.value) } }
    }
}
