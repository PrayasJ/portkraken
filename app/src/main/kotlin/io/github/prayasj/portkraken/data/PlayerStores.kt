package io.github.prayasj.portkraken.data

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.catalog.PortSort
import io.github.prayasj.portkraken.core.library.AppBackup
import io.github.prayasj.portkraken.core.library.ControlLayout
import io.github.prayasj.portkraken.core.library.ControlLayouts
import io.github.prayasj.portkraken.core.library.DownloadRules
import io.github.prayasj.portkraken.core.library.InstalledPort
import io.github.prayasj.portkraken.core.library.PlayerCollection
import io.github.prayasj.portkraken.core.library.PlayerCollections
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.util.UUID

/** The player's own groups of games. */
class CollectionStore(context: Context) {
    private val prefs = context.getSharedPreferences("collections", Context.MODE_PRIVATE)
    private val _all = MutableStateFlow(runCatching { PlayerCollections.decode(prefs.getString(ALL, null)!!) }.getOrDefault(emptyList()))
    val all: StateFlow<List<PlayerCollection>> = _all.asStateFlow()

    /** Makes a collection, or null when the name is empty or taken. */
    fun create(name: String, port: String? = null): PlayerCollection? = synchronized(this) {
        val clean = PlayerCollections.cleanName(name, _all.value) ?: return null
        PlayerCollection(UUID.randomUUID().toString().take(8), clean, listOfNotNull(port)).also { set(_all.value + it) }
    }

    fun rename(id: String, name: String): Boolean = synchronized(this) {
        val clean = PlayerCollections.cleanName(name, _all.value, id) ?: return false
        set(_all.value.map { if (it.id == id) it.copy(name = clean) else it })
        true
    }

    fun delete(id: String) = synchronized(this) { set(_all.value.filter { it.id != id }) }

    fun toggle(id: String, port: String) = synchronized(this) { set(PlayerCollections.toggle(_all.value, id, port)) }

    fun set(all: List<PlayerCollection>) {
        prefs.edit { putString(ALL, PlayerCollections.encode(all)) }
        _all.value = all
    }

    private companion object { const val ALL = "all" }
}

/** What the buttons do in each game: the player's own layouts, and the ones shared in this app's repository. */
class ControlStore(context: Context) {
    private val prefs = context.getSharedPreferences("controls", Context.MODE_PRIVATE)
    private val file = File(context.filesDir, "controls.json")
    private val _mine = MutableStateFlow(prefs.all.mapNotNull { (k, v) -> runCatching { k to ControlLayouts.decode(v as String) }.getOrNull() }.toMap())
    val mine: StateFlow<Map<String, ControlLayout>> = _mine.asStateFlow()
    private val _shared = MutableStateFlow<Map<String, ControlLayout>>(emptyMap())
    val shared: StateFlow<Map<String, ControlLayout>> = _shared.asStateFlow()

    fun set(layout: ControlLayout) {
        val clean = ControlLayouts.clean(layout)
        val empty = clean.actions.isEmpty() && clean.notes.isEmpty()
        prefs.edit { if (empty) remove(clean.port) else putString(clean.port, ControlLayouts.encode(clean)) }
        _mine.value = if (empty) _mine.value - clean.port else _mine.value + (clean.port to clean)
    }

    /** The shared layouts: the copy on the device, asked for again once a day. */
    suspend fun refresh() = withContext(Dispatchers.IO) {
        fun show(text: String) = runCatching { _shared.value = ControlLayouts.decodeAll(text).associateBy { it.port } }.isSuccess
        if (_shared.value.isEmpty() && file.exists()) show(file.readText())
        if (System.currentTimeMillis() - file.lastModified() < DAY) return@withContext
        runCatching {
            Http.client.newCall(Request.Builder().url(URL).build()).execute().use { r ->
                val text = r.takeIf { it.isSuccessful }?.body?.string() ?: return@use
                if (text.length < MAX && show(text)) file.writeText(text)
            }
        }
        Unit
    }

    private companion object {
        const val URL = "https://raw.githubusercontent.com/PrayasJ/portkraken/portkraken/controls.json"
        const val DAY = 24 * 60 * 60_000L
        const val MAX = 4 shl 20
    }
}

/** Writes and reads the app's own backup file (see [AppBackup] for what is in it, and what is not). */
class AppBackups(private val app: PortKrakenApplication) {
    suspend fun save(to: Uri, ports: List<Port>): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val installed = ports.mapNotNull { p -> app.installManager.installedFork(p)?.let { InstalledPort(p.id, it.repo) } }
            val text = AppBackup.encode(AppBackup(
                favorites = app.prefs.favorites.value, played = app.playLog.last.value, collections = app.collections.all.value,
                controls = app.controls.mine.value.values.toList(), installed = installed, settings = settings(),
            ))
            (app.contentResolver.openOutputStream(to, "wt") ?: return@withContext false).use { it.write(text.toByteArray()) }
        }.isSuccess
    }

    /** The backup in [from], or null when the file isn't one. */
    suspend fun read(from: Uri): AppBackup? = withContext(Dispatchers.IO) {
        runCatching {
            app.contentResolver.openInputStream(from)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > AppBackup.MAX_BYTES) return@use null
                }
                AppBackup.decode(out.toString("UTF-8"))
            }
        }.getOrNull()
    }

    /** Adds what [backup] has to what is here: nothing the player has now is lost, except the settings it names. */
    fun apply(backup: AppBackup) {
        app.prefs.addFavorites(backup.favorites)
        app.playLog.add(backup.played)
        app.collections.set(AppBackup.merge(app.collections.all.value, backup.collections))
        backup.controls.filter { it.port !in app.controls.mine.value }.forEach(app.controls::set)
        val s = backup.settings
        s["style"]?.let { id -> AppStyle.entries.firstOrNull { it.id == id }?.let(app.prefs::setStyle) }
        s["theme"]?.let { id -> ThemeChoice.entries.firstOrNull { it.id == id }?.let(app.prefs::setTheme) }
        s["sort"]?.let { id -> PortSort.entries.firstOrNull { it.id == id }?.let(app.prefs::setSort) }
        s["start"]?.takeIf { it == "hub" || it == "ports" }?.let(app.prefs::setStartScreen)
        s["notify"]?.toBooleanStrictOrNull()?.let(app.prefs::setUpdateNotifications)
        s["notify_new"]?.toBooleanStrictOrNull()?.let(app.prefs::setNewPortsNotifications)
        val old = app.downloadGate.rules.value
        app.downloadGate.set(DownloadRules(
            s["wifi_only"]?.toBooleanStrictOrNull() ?: old.wifiOnly, s["charging"]?.toBooleanStrictOrNull() ?: old.charging, s["overnight"]?.toBooleanStrictOrNull() ?: old.overnight,
        ))
    }

    private fun settings(): Map<String, String> {
        val p = app.prefs
        val rules = app.downloadGate.rules.value
        return mapOf(
            "style" to p.style.value.id, "theme" to p.theme.value.id, "sort" to p.sort.value.id, "start" to p.startScreen.value,
            "notify" to "${p.updateNotifications.value}", "notify_new" to "${p.newPortsNotifications.value}",
            "wifi_only" to "${rules.wifiOnly}", "charging" to "${rules.charging}", "overnight" to "${rules.overnight}",
        )
    }
}
