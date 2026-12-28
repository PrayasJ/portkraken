package app.amphora.sdk.session

import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.StateFlow

/**
 * A page of the app's own in the menu over a running game. It is made in the game's process, by its class name and with
 * a Context, so it has to have such a constructor.
 */
public interface SessionPage {
    /** The name of its tab; null while it has nothing to show. */
    public val title: StateFlow<String?>

    /** Before Windows starts. [note] writes a line to the session's log. */
    public fun begin(note: (String) -> Unit)

    /** The player ends the game. It is closed right after, so this mustn't take long. */
    public fun end()

    @Composable
    public fun Content()
}
