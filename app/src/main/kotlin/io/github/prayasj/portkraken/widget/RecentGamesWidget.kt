package io.github.prayasj.portkraken.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.prayasj.portkraken.MainActivity
import io.github.prayasj.portkraken.PlayActivity
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.ui.coversOf
import io.github.prayasj.portkraken.core.library.Shelves
import io.github.prayasj.portkraken.sources.cachedCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The last games played, on the home screen: a press goes on with one. */
class RecentGamesWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = refresh(context)

    companion object {
        private fun ids(context: Context): IntArray =
            runCatching { AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, RecentGamesWidget::class.java)) }.getOrNull() ?: IntArray(0)

        /** Draws it again, when there is one. */
        fun refresh(context: Context) {
            if (ids(context).isEmpty()) return
            WorkManager.getInstance(context).enqueueUniqueWork("recent-widget", ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<Draw>().build())
        }
    }

    /** Reading the catalog and the covers takes longer than a broadcast may. */
    class Draw(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
            val app = applicationContext as PortKrakenApplication
            val views = draw(app)
            ids(app).forEach { AppWidgetManager.getInstance(app).updateAppWidget(it, views) }
            Result.success()
        }
    }
}

private val SLOTS = listOf(R.id.widget_game_1, R.id.widget_game_2, R.id.widget_game_3, R.id.widget_game_4)

internal suspend fun draw(app: PortKrakenApplication): RemoteViews {
    val played = app.playLog.last.value
    val ports = cachedCatalog(app)?.ports.orEmpty().filter { it.id in played }.associateBy { it.id }
    val installed = ports.values.mapNotNull { p -> app.installManager.installedFork(p)?.let { app.installManager.packageName(p, it) }?.let { p.id to it } }.toMap()
    val pc = app.pcLibrary.kept().filter { it.key in played && app.windowsGames.whole(it.key) }.associateBy { it.key }
    val shown = Shelves.recent(played, installed.keys + pc.keys, SLOTS.size)
    val views = RemoteViews(app.packageName, R.layout.widget_recent)
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    views.setOnClickPendingIntent(R.id.widget_root, PendingIntent.getActivity(app, 0, Intent(app, MainActivity::class.java), flags))
    views.setViewVisibility(R.id.widget_empty, if (shown.isEmpty()) View.VISIBLE else View.GONE)
    SLOTS.forEachIndexed { i, slot ->
        val key = shown.getOrNull(i)
        views.setViewVisibility(slot, if (key == null) View.GONE else View.VISIBLE)
        if (key == null) return@forEachIndexed
        val port = ports[key]
        val game = pc[key]
        val art = cover(app, port?.art?.covers ?: game?.let { coversOf(it, app.gameInfos.infos.value[key]) }.orEmpty())
        if (art != null) views.setImageViewBitmap(slot, art) else views.setImageViewResource(slot, R.mipmap.ic_launcher)
        views.setContentDescription(slot, port?.name ?: game?.title.orEmpty())
        views.setOnClickPendingIntent(slot, PendingIntent.getActivity(app, i + 1, if (port != null) PlayActivity.intent(app, key, installed.getValue(key)) else PlayActivity.pcIntent(app, key), flags))
    }
    return views
}

/** A small copy of the cover: what a widget may hold is limited. */
private suspend fun cover(context: Context, covers: List<String>): Bitmap? = covers.firstNotNullOfOrNull { url ->
    val result = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(300, 450).allowHardware(false).build())
    (result as? SuccessResult)?.image?.toBitmap()?.let { art ->
        val scale = minOf(300f / art.width, 450f / art.height, 1f)
        if (scale == 1f) art else Bitmap.createScaledBitmap(art, (art.width * scale).toInt().coerceAtLeast(1), (art.height * scale).toInt().coerceAtLeast(1), true)
    }
}
