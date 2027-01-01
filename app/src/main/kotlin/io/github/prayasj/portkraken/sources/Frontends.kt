package io.github.prayasj.portkraken.sources

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import io.github.prayasj.portkraken.MainActivity
import io.github.prayasj.portkraken.core.frontend.FrontendFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Adds PC games to the frontends on this device, in folders the player picked once. */
object Frontends {
    enum class Frontend { ES_DE, PEGASUS }

    enum class Result { DONE, NOT_ES_DE, FAILED }

    private const val ACCESS = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    /** The picker, opened in the folder ES-DE suggests for itself. */
    fun pickFolderIntent(frontend: Frontend): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        .addFlags(ACCESS or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        .apply {
            if (frontend == Frontend.ES_DE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:ES-DE"))
            }
        }

    private fun prefs(context: Context) = context.getSharedPreferences("frontends", Context.MODE_PRIVATE)

    /** The folder picked for [frontend], if the app can still write there. */
    fun folder(context: Context, frontend: Frontend): Uri? {
        val tree = prefs(context).getString(frontend.name, null)?.toUri() ?: return null
        return tree.takeIf { context.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isWritePermission } }
    }

    fun keep(context: Context, frontend: Frontend, tree: Uri) {
        runCatching { context.contentResolver.takePersistableUriPermission(tree, ACCESS) }
        prefs(context).edit { putString(frontend.name, tree.toString()) }
    }

    fun forget(context: Context, frontend: Frontend) = prefs(context).edit { remove(frontend.name) }

    suspend fun add(context: Context, frontend: Frontend, game: PcGame): Result = withContext(Dispatchers.IO) {
        val tree = folder(context, frontend) ?: return@withContext Result.FAILED
        runCatching {
            val files = SafWriter(context, tree)
            val component = "${context.packageName}/${MainActivity::class.java.name}"
            val link = "portkraken://pc/" + Uri.encode(game.key, ":")
            when (frontend) {
                Frontend.ES_DE -> {
                    if (!files.exists("settings/es_settings.xml")) return@runCatching Result.NOT_ES_DE
                    val games = "${FrontendFiles.SYSTEM}_games"
                    val systems = FrontendFiles.esSystems(files.text(SYSTEMS), "${path(tree)}/$games") ?: return@runCatching Result.FAILED
                    val rules = FrontendFiles.esFindRules(files.text(RULES), component) ?: return@runCatching Result.FAILED
                    files.put(SYSTEMS, systems)
                    files.put(RULES, rules)
                    files.put("$games/${files.gameFile(games, game, link)}", link)
                    Result.DONE
                }
                Frontend.PEGASUS -> {
                    val name = files.gameFile("", game, link)
                    files.put(name, link)
                    val old = files.text(FrontendFiles.PEGASUS_METADATA)
                    files.put(FrontendFiles.PEGASUS_METADATA, FrontendFiles.pegasus(old, game.title, name, component, link))
                    Result.DONE
                }
            }
        }.getOrDefault(Result.FAILED)
    }

    private const val SYSTEMS = "custom_systems/es_systems.xml"
    private const val RULES = "custom_systems/es_find_rules.xml"

    /** The file path of a picked folder, which ES-DE needs in its config. */
    private fun path(tree: Uri): String {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val volume = id.substringBefore(':')
        val root = if (volume == "primary") Environment.getExternalStorageDirectory().path else "/storage/$volume"
        return "$root/${id.substringAfter(':')}".trimEnd('/')
    }

    private fun SafWriter.text(path: String): String? = if (exists(path)) read(path).use { it.readBytes().decodeToString() } else null

    private fun SafWriter.put(path: String, text: String) {
        val bytes = text.encodeToByteArray()
        open(path).use {
            it.write(0, bytes, 0, bytes.size)
            it.truncate(bytes.size.toLong())
        }
    }

    /** The file name for [game]: its title, with the store added when another game has that name. */
    private fun SafWriter.gameFile(dir: String, game: PcGame, link: String): String {
        val name = FrontendFiles.fileName(game.title)
        val plain = name + FrontendFiles.EXTENSION
        val taken = text(if (dir.isEmpty()) plain else "$dir/$plain")
        return if (taken == null || taken == link) plain else "$name (${game.source.id})${FrontendFiles.EXTENSION}"
    }
}
