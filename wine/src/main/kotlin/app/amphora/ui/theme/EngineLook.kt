package app.amphora.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily

/** What the app puts of its own look into the session's screens; set before a session starts. */
public object EngineLook {
    public var font: FontFamily? = null

    /** The app's name, on the starting screen. */
    public var name: String = ""

    /** The app's logo; it moves while something is going on. */
    public var mark: @Composable (Modifier) -> Unit = {}
}
