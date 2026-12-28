package io.github.prayasj.portkraken.steam

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.util.Log
import androidx.core.content.edit
import io.github.prayasj.portkraken.PortKrakenApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Tells Steam that the player's own game is being played, so its playtime counts and friends see it.
 * The game's process holds on to this service while the game is on the screen. Android lets go of it when
 * the player leaves the game or its process ends, however it ends, and Steam is told then.
 */
class SteamPlaying : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var telling: Job? = null

    override fun onBind(intent: Intent): IBinder {
        start()
        return Binder()
    }

    override fun onRebind(intent: Intent) = start()

    override fun onUnbind(intent: Intent): Boolean {
        telling?.cancel()
        telling = null
        return true
    }

    // The last message goes out on its own: [scope] isn't cancelled, only what it repeats.
    override fun onDestroy() {
        telling?.cancel()
        super.onDestroy()
    }

    private fun start() {
        val app = application as PortKrakenApplication
        val game = marks(this).getInt(GAME, 0)
        if (game <= 0 || telling?.isActive == true) return
        telling = scope.launch {
            while (currentCoroutineContext().isActive) {
                try {
                    app.steam.withSession { session ->
                        try {
                            session.playing(game, app.steam.installRecord(game)?.buildId?.toIntOrNull() ?: 0)
                            while (session.isConnected) delay(LOOK_MS)
                            // Has the account open a new connection instead of handing out this one again.
                            throw SteamException(SteamException.Reason.UNREACHABLE)
                        } finally {
                            withContext(NonCancellable) { runCatching { session.playing(null) } }
                        }
                    }
                } catch (e: SteamException) {
                    currentCoroutineContext().ensureActive()
                    if (e.reason == SteamException.Reason.SIGNED_OUT) return@launch
                    Log.i(TAG, "Steam wasn't told: ${e.reason}")
                } catch (e: IOException) {
                    Log.i(TAG, "Steam wasn't told: ${e.javaClass.simpleName}")
                }
                delay(AGAIN_MS)
            }
        }
    }

    companion object {
        private const val TAG = "SteamPlaying"
        private const val GAME = "game"
        private const val LOOK_MS = 5_000L
        private const val AGAIN_MS = 60_000L

        private fun marks(context: Context) = context.getSharedPreferences("steam_playing", Context.MODE_PRIVATE)

        /** The game that is about to start, or null when Steam isn't to be told about it. */
        fun next(context: Context, appId: Int?) = marks(context).edit(commit = true) { putInt(GAME, appId ?: 0) }
    }
}
