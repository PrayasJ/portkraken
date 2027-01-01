package app.amphora.sdk

import android.content.Context

/** What the app knows about a game that the engine doesn't, said when its session fails. */
public object SessionAdvice {
    /** Set by the app in the session's process; given the game's title and program, null when there is nothing to add. */
    public var onFailure: ((context: Context, title: String, exePath: String?) -> String?)? = null
}
