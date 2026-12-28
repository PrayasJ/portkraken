package io.github.prayasj.portkraken.sources

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import io.github.prayasj.portkraken.ui.leftText
import io.github.prayasj.portkraken.ui.speedText
import io.github.prayasj.portkraken.MainActivity
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.DownloadRules
import io.github.prayasj.portkraken.data.AppLanguage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Keeps PortKraken running while it brings game files from the player's sources: copies from
 * a local folder ([PcCopier]) and downloads from RomM, Steam and GOG ([GameDownloads]), with the progress in a
 * notification of its own (channel "copies", apart from the APK downloads') and a button to
 * cancel a copy or pause a download. It stops when none is running.
 */
class PcCopyService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var started = false

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val app = application as PortKrakenApplication
        val copier = app.pcCopier
        val downloads = app.gameDownloads
        when (intent?.action) {
            ACTION_CANCEL -> intent.getStringExtra(EXTRA_KEY)?.let { when (it) { GIVING -> app.nearby.stop(); ADDING -> app.ownGames.cancel(); else -> copier.cancel(it) } }
            ACTION_PAUSE -> intent.getStringExtra(EXTRA_KEY)?.let(downloads::pause)
        }
        startInForeground(notification(lines(copier.copies.value, downloads.items.value, app.nearby.giving.value, app.ownGames.adding.value)))
        if (!started) {
            started = true
            scope.launch {
                combine(copier.copies, downloads.items, app.nearby.giving, app.ownGames.adding, ::lines).collect { active ->
                    stayAwake(active.any { !it.waits })
                    if (active.isEmpty()) {
                        ServiceCompat.stopForeground(this@PcCopyService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                    } else {
                        notify(notification(active))
                        delay(UPDATE_INTERVAL_MS)
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private val awake by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "portkraken:downloads").apply { setReferenceCounted(false) } }
    @Suppress("DEPRECATION") // What replaces it only counts while the screen is on.
    private val wifi by lazy { applicationContext.getSystemService(WifiManager::class.java)?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "portkraken:downloads")?.apply { setReferenceCounted(false) } }

    /** With the screen off, the processor and the Wi-Fi would sleep in the middle of a download. */
    private fun stayAwake(yes: Boolean) {
        if (yes) {
            // Asked for again with every step of the progress; it ends by itself should this service not get to it.
            awake.acquire(AWAKE_MS)
            if (wifi?.isHeld == false) wifi?.acquire()
        } else {
            if (awake.isHeld) awake.release()
            if (wifi?.isHeld == true) wifi?.release()
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        (application as PortKrakenApplication).gameDownloads.backToWaiting()
        stopSelf()
    }

    override fun onDestroy() {
        stayAwake(false)
        scope.cancel()
        super.onDestroy()
    }

    private fun startInForeground(notification: Notification) {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
    }

    @SuppressLint("MissingPermission") // canNotify() checks it.
    private fun notify(notification: Notification) {
        if (!canNotify()) return
        try {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            // The permission was revoked between the check and the call.
        }
    }

    /** One running copy or download, as the notification shows it. */
    private data class Line(val key: String, val title: String, val text: String, val fraction: Float?, val rom: Boolean, val waits: Boolean = false)

    private fun lines(copies: Map<String, PcCopier.Copy>, roms: Map<String, GameDownloads.Item>, giving: Nearby.Giving?, adding: OwnLibrary.Adding?): List<Line> =
        listOfNotNull(adding?.let { a ->
            Line(ADDING, getString(R.string.own_adding, a.title), if (a.total > 0) getString(R.string.own_adding_of, Formatter.formatShortFileSize(this, a.bytes), Formatter.formatShortFileSize(this, a.total))
                else Formatter.formatShortFileSize(this, a.bytes), if (a.total > 0) a.bytes.toFloat() / a.total else null, rom = false)
        }, giving?.let { g ->
            Line(GIVING, getString(R.string.near_giving, g.title), g.question?.let { getString(R.string.near_asks, it.name) }
                ?: g.to?.let { getString(R.string.near_sent, it, Formatter.formatShortFileSize(this, g.bytes)) } ?: getString(R.string.near_nobody), null, rom = false)
        }) + copies.values.filter { it.status == PcCopier.Status.Running }.map { copy ->
            val p = copy.progress
            Line(copy.key, copy.label, getString(R.string.copy_progress, p.files, p.totalFiles,
                Formatter.formatShortFileSize(this, p.bytes), Formatter.formatShortFileSize(this, p.totalBytes)), p.fraction, rom = false)
        } + roms.values.mapNotNull { item ->
            when (val st = item.status) {
                is GameDownloads.Status.Running -> {
                    val fraction = st.total?.takeIf { it > 0 }?.let { st.bytes.toFloat() / it }
                    Line(item.key, getString(R.string.romm_dl_title, item.label), listOfNotNull(
                        fraction?.let { getString(R.string.romm_dl_percent, (it * 100).toInt()) } ?: Formatter.formatShortFileSize(this, st.bytes),
                        st.pace.network.takeIf { it > 0 }?.let { speedText(this, it) },
                        st.pace.secondsLeft?.let { leftText(this, it) },
                    ).joinToString(" · "), fraction, rom = true)
                }
                is GameDownloads.Status.Checking -> Line(item.key, getString(R.string.files_checking_title, item.label),
                    st.total?.takeIf { it > 0 }?.let { getString(R.string.romm_dl_percent, (st.bytes * 100 / it).toInt()) }
                        ?: Formatter.formatShortFileSize(this, st.bytes),
                    st.total?.takeIf { it > 0 }?.let { st.bytes.toFloat() / it }, rom = true)
                is GameDownloads.Status.Waiting -> if (st.reason != DownloadRules.Wait.NETWORK) null else Line(item.key, getString(R.string.romm_dl_title, item.label),
                    getString(R.string.wait_network), st.total?.takeIf { it > 0 }?.let { st.bytes.toFloat() / it }, rom = true, waits = true)
                GameDownloads.Status.Queued -> Line(item.key, getString(R.string.romm_dl_title, item.label),
                    getString(R.string.romm_dl_queued), null, rom = true)
                else -> null
            }
        }

    private fun notification(active: List<Line>): Notification {
        val channel = NotificationChannel(CHANNEL_ID, getString(R.string.copy_channel), NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(openApp())
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
        val line = active.firstOrNull() ?: return builder.setContentTitle(getString(R.string.copy_channel)).build()
        builder.setContentTitle(line.title).setContentText(line.text)
        if (line.fraction != null) builder.setProgress(1000, (line.fraction * 1000).toInt(), false) else builder.setProgress(0, 0, true)
        if (line.rom) builder.addAction(0, getString(R.string.romm_pause), actionIntent(ACTION_PAUSE, line.key))
        else builder.addAction(0, getString(R.string.cancel), actionIntent(ACTION_CANCEL, line.key))
        if (active.size > 1) builder.setSubText(getString(R.string.downloads_more, active.size - 1))
        return builder.build()
    }

    private fun actionIntent(action: String, key: String): PendingIntent = PendingIntent.getService(
        this,
        (action + key).hashCode(),
        Intent(this, PcCopyService::class.java).setAction(action).putExtra(EXTRA_KEY, key),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun canNotify(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    companion object {
        private const val CHANNEL_ID = "copies"
        private const val NOTIFICATION_ID = 4
        private const val AWAKE_MS = 5 * 60_000L
        private const val UPDATE_INTERVAL_MS = 500L
        private const val ACTION_CANCEL = "io.github.prayasj.portkraken.COPY_CANCEL"
        private const val ACTION_PAUSE = "io.github.prayasj.portkraken.ROMM_PAUSE"
        private const val EXTRA_KEY = "key"
        private const val GIVING = "nearby"
        private const val ADDING = "own"

        /** When a copy starts. If Android refuses (PortKraken in the background), it still runs while the app lives. */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, PcCopyService::class.java))
            } catch (e: IllegalStateException) {
                // ForegroundServiceStartNotAllowedException.
            }
        }
    }
}
