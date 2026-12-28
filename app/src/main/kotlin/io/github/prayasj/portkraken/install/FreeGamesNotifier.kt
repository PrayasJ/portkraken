package io.github.prayasj.portkraken.install

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.prayasj.portkraken.MainActivity
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.data.AppLanguage

/** Tells once of each game that a store the player uses gives away. Off with Settings > "Free game alerts". */
object FreeGamesNotifier {
    private const val CHANNEL_ID = "free-games"
    private const val NOTIFICATION_ID = 5

    @SuppressLint("MissingPermission") // Checked right here.
    suspend fun check(app: PortKrakenApplication) {
        if (!app.prefs.freeGameNotifications.value) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val news = app.freeGames.news()
        if (news.isEmpty()) return
        val texts = AppLanguage.wrap(app)
        app.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL_ID, texts.getString(R.string.free_channel), NotificationManager.IMPORTANCE_LOW))
        val names = news.joinToString(", ") { it.title }
        val notification = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(texts.resources.getQuantityString(R.plurals.free_notification, news.size, news.size))
            .setContentText(names).setStyle(NotificationCompat.BigTextStyle().bigText(names))
            .setContentIntent(PendingIntent.getActivity(app, NOTIFICATION_ID, Intent(Intent.ACTION_VIEW, android.net.Uri.parse("portkraken://pc/free"), app, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .setAutoCancel(true).build()
        try {
            NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, notification)
            app.freeGames.told(news)
        } catch (e: SecurityException) {
            // The permission was taken back just now.
        }
    }
}
