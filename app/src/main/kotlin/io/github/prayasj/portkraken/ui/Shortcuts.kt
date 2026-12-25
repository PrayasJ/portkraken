package io.github.prayasj.portkraken.ui

import android.content.Context
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Icon
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import io.github.prayasj.portkraken.PlayActivity
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Port

private fun manager(context: Context) = context.getSystemService(ShortcutManager::class.java)

/** Whether this home screen takes shortcuts. */
internal fun canPinShortcuts(context: Context): Boolean = runCatching { manager(context)?.isRequestPinShortcutSupported == true }.getOrDefault(false)

/** Asks Android to put [port] on the home screen, with its cover as the icon. */
internal suspend fun pinShortcut(context: Context, port: Port, packageName: String) {
    val icon = cover(context, port)?.let(Icon::createWithAdaptiveBitmap) ?: Icon.createWithResource(context, R.mipmap.ic_launcher)
    val info = ShortcutInfo.Builder(context, "play-${port.id}")
        .setShortLabel(port.name).setIcon(icon)
        .setIntent(PlayActivity.intent(context, port.id, packageName)).build()
    runCatching { manager(context)?.requestPinShortcut(info, null) }
}

private suspend fun cover(context: Context, port: Port): Bitmap? {
    for (url in port.art?.covers.orEmpty()) {
        val result = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).allowHardware(false).build())
        val art = (result as? SuccessResult)?.image?.toBitmap() ?: continue
        // The top square of the cover, where most have their title, filling the icon.
        val side = 432
        val part = minOf(art.width, art.height)
        val x = (art.width - part) / 2
        val y = (art.height - part) / 4
        return Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888).also {
            Canvas(it).drawBitmap(art, Rect(x, y, x + part, y + part), Rect(0, 0, side, side), Paint(Paint.FILTER_BITMAP_FLAG))
        }
    }
    return null
}
