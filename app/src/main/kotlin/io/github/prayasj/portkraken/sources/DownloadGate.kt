package io.github.prayasj.portkraken.sources

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.os.BatteryManager
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.DownloadRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** The player's rules for big downloads, and whether the device meets them now. */
class DownloadGate(private val context: Context) {
    private val prefs = context.getSharedPreferences("download_rules", Context.MODE_PRIVATE)
    private val _rules = MutableStateFlow(DownloadRules(prefs.getBoolean(WIFI, false), prefs.getBoolean(CHARGING, false), prefs.getBoolean(NIGHT, false)))
    val rules: StateFlow<DownloadRules> = _rules.asStateFlow()
    private var looked = 0L
    private var last: DownloadRules.Wait? = null

    fun set(rules: DownloadRules) {
        prefs.edit { putBoolean(WIFI, rules.wifiOnly).putBoolean(CHARGING, rules.charging).putBoolean(NIGHT, rules.overnight) }
        _rules.value = rules
        synchronized(this) { looked = 0 }
    }

    /** What a download has to wait for now. Asked all the time while one runs, so it looks every two seconds. */
    fun waitsFor(): DownloadRules.Wait? = synchronized(this) {
        val rules = _rules.value
        if (rules == DownloadRules()) return null
        val now = android.os.SystemClock.elapsedRealtime()
        if (looked != 0L && now - looked < 2_000) return last
        looked = now
        val network = context.getSystemService(ConnectivityManager::class.java)
        val battery = context.registerReceiver(null as BroadcastReceiver?, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        last = rules.waitsFor(DownloadRules.Now(
            unmetered = network?.isActiveNetworkMetered == false,
            charging = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
            time = LocalDateTime.now(),
        ))
        last
    }

    private companion object {
        const val WIFI = "wifi"
        const val CHARGING = "charging"
        const val NIGHT = "night"
    }
}

/** Wakes up when the rules are met and goes on with the downloads that wait for them. */
class WaitingDownloadsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val downloads = (applicationContext as PortKrakenApplication).gameDownloads
        // Those under way too: without its notification, Android lets PortKraken work only while this runs.
        if (!downloads.resumeWaiting() && !downloads.busy()) return Result.success()
        return try {
            downloads.items.first { all -> all.isEmpty() || !downloads.busy() && all.values.none { (it.status as? GameDownloads.Status.Waiting)?.reason == DownloadRules.Wait.NETWORK } }
            // The rules may have stopped them again: then the next worker is already in the queue.
            Result.success()
        } catch (e: CancellationException) {
            // Android gives a worker some minutes at a time: what is left goes on in the next.
            downloads.backToWaiting()
            throw e
        }
    }

    companion object {
        private const val NAME = "waiting-downloads"

        fun schedule(context: Context, rules: DownloadRules) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (rules.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresCharging(rules.charging).build()
            val request = OneTimeWorkRequestBuilder<WaitingDownloadsWorker>().setConstraints(constraints)
                .setInitialDelay(rules.untilNight(LocalDateTime.now()).toMinutes(), TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
