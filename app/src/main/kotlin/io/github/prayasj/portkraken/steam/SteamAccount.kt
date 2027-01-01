package io.github.prayasj.portkraken.steam

import android.content.Context
import android.os.Build
import androidx.core.content.edit
import io.github.prayasj.portkraken.core.library.SteamCore
import io.github.prayasj.portkraken.core.sources.GameUpdates
import io.github.prayasj.portkraken.core.steam.SteamLibrary
import io.github.prayasj.portkraken.core.steam.SteamProgress
import io.github.prayasj.portkraken.data.SecureStore
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/** The Steam account PortKraken signed in to: its name, and whether Steam still takes its token. */
data class SteamLogin(val accountName: String, val expired: Boolean = false)

/**
 * The player's Steam account in PortKraken: its refresh token (in [SecureStore] "steam", with the
 * account name, the steamid and Steam Guard's data; never the password), the games it owns (kept
 * on the device), and one [SteamSession] opened when needed and closed after a minute idle.
 * Nothing here is logged or sent to PortKraken's servers.
 */
class SteamAccount(val context: Context) {
    private val store = SecureStore.file(context, SOURCE)
    private val prefs = context.getSharedPreferences("steam_library", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private var session: SteamSession? = null
    private var closer: Job? = null
    private var users = 0
    private val lock = Any()

    private val _login = MutableStateFlow(store.read()?.get("account")?.let { SteamLogin(it, prefs.getBoolean(EXPIRED, false)) })
    val login: StateFlow<SteamLogin?> = _login.asStateFlow()

    private val _library = MutableStateFlow(prefs.getString(APPS, null).orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet())

    /** The app ids the account owns or its Steam family shares with it, as of [libraryCheckedAt]. */
    val library: StateFlow<Set<Int>> = _library.asStateFlow()
    /** Those of [library] the family shares and the account doesn't own itself. */
    private val _family = MutableStateFlow(prefs.getString(FAMILY_ONLY, null).orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet())
    val family: StateFlow<Set<Int>> = _family.asStateFlow()
    val libraryCheckedAt: Long get() = prefs.getLong(CHECKED, 0)

    val deviceName: String get() = "PortKraken (${Build.MODEL})"

    /** Saves a new sign-in (from QR or name and password). */
    fun save(accountName: String, refreshToken: String, steamId: Long, guardData: String?) {
        store.write(buildMap {
            put("account", accountName)
            put("refresh", refreshToken)
            put("steamid", steamId.toString())
            guardData?.let { put("guard", it) }
        })
        prefs.edit { putBoolean(EXPIRED, false) }
        _login.value = SteamLogin(accountName)
    }

    /** For Steam's own files, which sign in by themselves for a game that needs Steam beside it. Null when signed out. */
    fun forGames(): SteamCore.SignIn? {
        if (_login.value?.expired != false) return null
        val secrets = store.read() ?: return null
        return SteamCore.SignIn(secrets["account"] ?: return null, secrets["refresh"] ?: return null, secrets["steamid"]?.toLongOrNull() ?: return null)
    }

    /** Where Steam's own files are, with what they keep of the sign-in: never in a backup. */
    val coreDir: File get() = File(context.noBackupFilesDir, "pc-steam")

    fun guardData(): String? = store.read()?.get("guard")

    /**
     * Runs [block] on a signed-in session, opening one when there is none. It closes a minute after
     * the last use. A token Steam no longer takes marks the account [SteamLogin.expired].
     */
    suspend fun <T> withSession(block: suspend (SteamSession) -> T): T = withContext(Dispatchers.IO) {
        // Off the main thread: over TCP every call to Steam writes to the socket right away.
        val s = try {
            acquire()
        } catch (e: SteamException) {
            // Only what Steam says to the sign-in itself counts.
            if (e.reason == SteamException.Reason.SIGNED_OUT) markExpired()
            throw e
        }
        try {
            block(s)
        } catch (e: SteamException) {
            if (e.reason == SteamException.Reason.UNREACHABLE) dropSession(s)
            throw e
        } catch (e: java.io.IOException) {
            throw e
        } catch (e: Exception) {
            // Steam's answers end like this when the connection to it is gone.
            currentCoroutineContext().ensureActive()
            dropSession(s)
            throw SteamException(SteamException.Reason.UNREACHABLE, e.javaClass.simpleName)
        } finally {
            release()
        }
    }

    private suspend fun acquire(): SteamSession = mutex.withLock {
        synchronized(lock) {
            closer?.cancel()
            users++
        }
        session ?: try {
            open().also { session = it }
        } catch (e: Exception) {
            synchronized(lock) { users-- }
            throw e
        }
    }

    /** One user less; the last one leaves the session to close after a minute idle. */
    private fun release() {
        synchronized(lock) {
            users--
            if (users > 0) return
            closer = scope.launch {
                delay(IDLE_MS)
                mutex.withLock {
                    val idle = synchronized(lock) { users == 0 }
                    if (idle) { session?.close(); session = null }
                }
            }
        }
    }

    private suspend fun open(): SteamSession {
        val secrets = store.read() ?: throw SteamException(SteamException.Reason.SIGNED_OUT)
        val s = SteamSession()
        try {
            s.connect()
            s.logOn(secrets["account"] ?: "", secrets["refresh"] ?: throw SteamException(SteamException.Reason.SIGNED_OUT))
            return s
        } catch (e: Exception) {
            s.close()
            throw e
        }
    }

    private suspend fun dropSession(s: SteamSession) = mutex.withLock {
        if (session === s) {
            session = null
            // Others may be in the middle of something with it.
            scope.launch { delay(IDLE_MS); s.close() }
        }
    }

    private fun markExpired() {
        prefs.edit { putBoolean(EXPIRED, true) }
        _login.value = _login.value?.copy(expired = true)
    }

    private val _progress = MutableStateFlow<Map<Int, SteamProgress>>(emptyMap())

    /** Playtime and achievements by app id, for the games looked at since the app started. */
    val progress: StateFlow<Map<Int, SteamProgress>> = _progress.asStateFlow()

    /** Asks Steam how far the player is in [appId]. What was known before stays when it can't say. */
    suspend fun refreshProgress(appId: Int) {
        if (_login.value?.expired != false) return
        try {
            val now = withSession { it.progress(appId) }
            _progress.update { it + (appId to now) }
        } catch (_: SteamException) {
        } catch (_: java.io.IOException) {
        }
    }

    private val _tellsPlaying = MutableStateFlow(prefs.getBoolean(TELLS, true))

    /** Whether Steam is told what is played, so that its playtime counts. */
    val tellsPlaying: StateFlow<Boolean> = _tellsPlaying.asStateFlow()

    fun setTellsPlaying(on: Boolean) {
        prefs.edit { putBoolean(TELLS, on) }
        _tellsPlaying.value = on
    }

    /** Looks at the account's licenses and its family's library again. Returns how many games. */
    suspend fun refreshLibrary(): Int = withSession { s ->
        val licenses = s.licenses()
        val apps = s.appsOfPackages(licenses.map { it.packageId }.distinct())
        val own = SteamLibrary.ownedApps(licenses, s.accountId.toInt(), apps)
        // A family library that can't be read leaves the one last seen.
        val shared = runCatching { withTimeout(FAMILY_MS) { s.familyApps() } }
            .getOrElse { prefs.getString(SHARED, null).orEmpty().split(',').mapNotNull { it.toIntOrNull() }.toSet() }
        val owned = (own + shared).toSortedSet()
        prefs.edit {
            putString(SHARED, shared.joinToString(","))
            putString(FAMILY_ONLY, (shared - own).joinToString(","))
            putString(APPS, owned.joinToString(","))
            putLong(CHECKED, System.currentTimeMillis())
        }
        _library.value = owned
        _family.value = shared - own
        owned.size
    }

    /** Signs out here: forgets the token and the library. (The device can also be removed in Steam > Security.) */
    suspend fun signOut() = withContext(Dispatchers.IO) {
        mutex.withLock {
            session?.close()
            session = null
        }
        SecureStore.forget(context, SOURCE)
        coreDir.deleteRecursively()
        prefs.edit { clear() }
        _login.value = null
        _library.value = emptySet()
        _family.value = emptySet()
        _progress.value = emptyMap()
        _tellsPlaying.value = true
    }

    /** What was downloaded of each game: its manifests and build, to tell an update later. */
    fun recordInstall(appId: Int, buildId: Long?, manifests: Map<Int, Long>) = prefs.edit {
        putString("install_$appId", GameUpdates.SteamRecord(buildId?.toString(), manifests).encode())
    }

    /** What was downloaded of [appId], or null. */
    fun installRecord(appId: Int): GameUpdates.SteamRecord? = GameUpdates.SteamRecord.decode(prefs.getString("install_$appId", null))

    private companion object {
        const val SOURCE = "steam"
        const val APPS = "apps"
        const val SHARED = "family_apps"
        const val FAMILY_ONLY = "family_only_apps"
        const val FAMILY_MS = 20_000L
        const val CHECKED = "checked_at"
        const val EXPIRED = "expired"
        const val TELLS = "tells_playing"
        const val IDLE_MS = 60_000L
    }
}
