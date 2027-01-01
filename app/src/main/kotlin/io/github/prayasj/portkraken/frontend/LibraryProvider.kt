package io.github.prayasj.portkraken.frontend

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.MainActivity
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.library.SavedInfos
import io.github.prayasj.portkraken.ui.coversOf
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * The installed PC games, for frontends to show and start (docs/FRONTENDS.md). Read only, and only for an app the player
 * allowed: the manifest guards it with a permission Android asks them about. Nothing of an account is given.
 */
class LibraryProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        if (uri.pathSegments != listOf("games")) return null
        val app = context?.applicationContext as? PortKrakenApplication ?: return null
        val columns = projection?.filter { it in COLUMNS }?.toTypedArray() ?: COLUMNS
        val out = MatrixCursor(columns)
        val games = runBlocking { app.pcLibrary.kept() }.filter { app.windowsGames.whole(it.key) }
        val infos = runCatching { File(app.noBackupFilesDir, "game_infos.json").readText() }.getOrNull()?.let(SavedInfos::decode)?.infos.orEmpty()
        val played = app.playLog.last.value
        for (game in games) {
            val info = infos[game.key]
            val row = mapOf<String, Any?>(
                "key" to game.key,
                "title" to game.title,
                "store" to game.source.id,
                "link" to "portkraken://pc/" + Uri.encode(game.key, ":"),
                "component" to "${BuildConfig.APPLICATION_ID}/${MainActivity::class.java.name}",
                "cover" to coversOf(game, info).firstOrNull(),
                "hero" to info?.hero?.ifEmpty { null },
                "screenshots" to info?.shots?.joinToString("\n")?.ifEmpty { null },
                "description" to info?.about?.ifEmpty { null },
                "genres" to info?.genres?.joinToString("\n")?.ifEmpty { null },
                "developer" to info?.developer?.ifEmpty { null },
                "publisher" to info?.publisher?.ifEmpty { null },
                "released" to info?.released?.takeIf { it > 0 },
                "controller" to info?.controller,
                "last_played" to played[game.key],
            )
            out.addRow(columns.map(row::get))
        }
        context?.contentResolver?.let { out.setNotificationUri(it, uri) }
        return out
    }

    override fun getType(uri: Uri) = "vnd.android.cursor.dir/vnd.portkraken.game"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    private companion object {
        val COLUMNS = arrayOf(
            "key", "title", "store", "link", "component", "cover", "hero", "screenshots", "description", "genres",
            "developer", "publisher", "released", "controller", "last_played",
        )
    }
}
