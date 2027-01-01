package io.github.prayasj.portkraken.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

private const val PREFS = "welcome"
private const val SEEN = "seen"

fun welcomeSeen(context: Context): Boolean =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(SEEN, false)

/** Whether the welcome dialog is due: the first launch after installing PortKraken. */
@Composable
fun rememberWelcomeDue(): Boolean {
    val context = LocalContext.current
    return remember(context) { !welcomeSeen(context) }
}

/** Explains what PortKraken does, connects the stores and asks for the one permission it needs, on first launch only. */
@Composable
fun WelcomeDialog(show: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val manager = rememberInstallManager()
    val prefs = remember { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }
    if (!show) return

    fun close() {
        prefs.edit().putBoolean(SEEN, true).apply()
        onDismiss()
    }

    FirstRun(
        canInstall = manager.canInstall(),
        askPermission = { context.startSafely(manager.unknownSourcesSettingsIntent()) },
        onClose = ::close,
    )
}
