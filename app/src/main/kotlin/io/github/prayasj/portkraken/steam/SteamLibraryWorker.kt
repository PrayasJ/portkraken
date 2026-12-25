package io.github.prayasj.portkraken.steam

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.prayasj.portkraken.PortKrakenApplication
import java.util.concurrent.TimeUnit

/** Once a day, with a network: the games of the player's Steam account, looked up again. */
class SteamLibraryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val account = (applicationContext as PortKrakenApplication).steam
        if (account.login.value == null || account.login.value?.expired == true) return Result.success()
        return runCatching {
            account.refreshLibrary()
            (applicationContext as PortKrakenApplication).updateChecker.checkSteam()
        }.fold({ Result.success() }, { e ->
            if (e is SteamException && e.reason == SteamException.Reason.UNREACHABLE) Result.retry() else Result.success()
        })
    }

    companion object {
        private const val NAME = "steam-library"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<SteamLibraryWorker>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            // UPDATE keeps the timing and replaces the stored class name, which changed after 1.0.0.
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
        }

        fun cancel(context: Context) = WorkManager.getInstance(context).cancelUniqueWork(NAME)
    }
}
