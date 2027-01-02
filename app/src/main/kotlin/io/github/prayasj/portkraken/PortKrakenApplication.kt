package io.github.prayasj.portkraken

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import io.github.prayasj.portkraken.core.library.Helpers
import io.github.prayasj.portkraken.data.DownloadStorage
import io.github.prayasj.portkraken.data.UserPrefs
import io.github.prayasj.portkraken.data.VoteStore
import io.github.prayasj.portkraken.display.SecondScreen
import io.github.prayasj.portkraken.install.InstallManager
import io.github.prayasj.portkraken.install.UpdateCheckWorker
import io.github.prayasj.portkraken.sources.LocalFolderSource
import io.github.prayasj.portkraken.sources.PcCopier
import io.github.prayasj.portkraken.sources.SourceChoices
import io.github.prayasj.portkraken.sources.SourceMatchStore
import io.github.prayasj.portkraken.sources.RommConnect
import io.github.prayasj.portkraken.sources.RommChoices
import io.github.prayasj.portkraken.sources.RommDownloads
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.steam.SteamAccount
import io.github.prayasj.portkraken.epic.EpicAccount
import io.github.prayasj.portkraken.epic.EpicDownloads
import io.github.prayasj.portkraken.gog.GogAccount
import io.github.prayasj.portkraken.gog.GogDownloads
import io.github.prayasj.portkraken.wand.WandAccount
import io.github.prayasj.portkraken.wand.WandTrainers
import io.github.prayasj.portkraken.steam.SteamConnect
import io.github.prayasj.portkraken.steam.SteamDownloads
import io.github.prayasj.portkraken.sources.RommSource
import io.github.prayasj.portkraken.sources.RommSuggester
import io.github.prayasj.portkraken.data.RommAccount
import io.github.prayasj.portkraken.data.RommHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

open class PortKrakenApplication : Application(), SingletonImageLoader.Factory {
    val installManager: InstallManager by lazy { InstallManager(this, storage, prefs::storageFor) }
    val storage: DownloadStorage by lazy { DownloadStorage(this) }
    val prefs: UserPrefs by lazy { UserPrefs(this) }
    val votes: VoteStore by lazy { VoteStore(this) }
    val secondScreen: SecondScreen by lazy { SecondScreen(this, prefs) }
    val localFolder: LocalFolderSource by lazy { LocalFolderSource(this, prefs) }
    val pcCopier: PcCopier by lazy { PcCopier(this) }
    val sourceChoices: SourceChoices by lazy { SourceChoices(this) }
    val sourceMatches: SourceMatchStore by lazy { SourceMatchStore(this) }
    val romm: RommAccount by lazy { RommAccount(this) }
    val rommSource: RommSource by lazy { RommSource(romm, RommHttp.api) }
    val rommChoices: RommChoices by lazy { RommChoices(this) }
    val steam: SteamAccount by lazy { SteamAccount(this) }
    val steamDownloads: SteamDownloads by lazy { SteamDownloads(steam) }
    val steamConnect: SteamConnect by lazy { SteamConnect(steam, CoroutineScope(SupervisorJob() + Dispatchers.Main)) }
    val gog: GogAccount by lazy { GogAccount(this) }
    val amazon by lazy { io.github.prayasj.portkraken.amazon.AmazonAccount(this) }
    val amazonDownloads by lazy { io.github.prayasj.portkraken.amazon.AmazonDownloads(amazon) }
    val wand: WandAccount by lazy { WandAccount(this) }
    val cloudSaves: io.github.prayasj.portkraken.sources.CloudSaves by lazy { io.github.prayasj.portkraken.sources.CloudSaves(this) }
    val wandTrainers: WandTrainers by lazy { WandTrainers(this) }
    val gogDownloads: GogDownloads by lazy { GogDownloads(gog) }
    val epic: EpicAccount by lazy { EpicAccount(this) }
    val epicPlayed by lazy { io.github.prayasj.portkraken.sources.PlayedTime(this, "epic", io.github.prayasj.portkraken.sources.EpicPlayed(epic)) }
    val gogPlayed by lazy { io.github.prayasj.portkraken.sources.PlayedTime(this, "gog", io.github.prayasj.portkraken.sources.GogPlayed(gog)) }

    /** The count of a store that isn't Steam, which counts by itself. */
    fun played(source: io.github.prayasj.portkraken.core.sources.FileSource) = when (source) {
        io.github.prayasj.portkraken.core.sources.FileSource.EPIC -> epicPlayed
        io.github.prayasj.portkraken.core.sources.FileSource.GOG -> gogPlayed
        else -> null
    }
    val epicDownloads: EpicDownloads by lazy { EpicDownloads(epic) }
    val gameDownloads: GameDownloads by lazy {
        GameDownloads(this, downloadGate, nearer = { plan, source -> nearby.source(plan, source) }, sources = { source ->
            when (source) {
                io.github.prayasj.portkraken.core.gog.GogContent.SOURCE ->
                    gog.login.value?.takeIf { !it.expired }?.let { gogDownloads.byteSource }
                io.github.prayasj.portkraken.core.epic.EpicContent.SOURCE ->
                    epic.login.value?.takeIf { !it.expired }?.let { epicDownloads.byteSource }
                io.github.prayasj.portkraken.core.steam.SteamPlanner.SOURCE ->
                    steam.login.value?.takeIf { !it.expired }?.let { steamDownloads.byteSource }
                io.github.prayasj.portkraken.core.amazon.AmazonManifest.SOURCE ->
                    amazon.login.value?.takeIf { !it.expired }?.let { amazonDownloads.byteSource }
                RommSource.ID -> romm.connection.value?.let { c ->
                    io.github.prayasj.portkraken.core.download.HttpByteSource(RommHttp.downloadClient, mapOf("Authorization" to "Bearer ${c.token}"))
                }
                else -> null
            }
        })
    }
    val nearby by lazy { io.github.prayasj.portkraken.sources.Nearby(this) }
    val rommDownloads: RommDownloads by lazy { RommDownloads(romm, gameDownloads) }
    val rommSuggester: RommSuggester by lazy { RommSuggester(this, romm, rommSource, rommChoices, sourceMatches) }
    val portFolders by lazy { io.github.prayasj.portkraken.sources.PortFolders(this) }
    val filesReady by lazy { io.github.prayasj.portkraken.sources.FilesReadyMarks(this) }
    val storeOffers by lazy { io.github.prayasj.portkraken.sources.StoreOffers(this) }
    val updateFlags by lazy { io.github.prayasj.portkraken.sources.UpdateFlags(this) }
    /** What "Continue playing" remembers. */
    val playLog by lazy { io.github.prayasj.portkraken.data.PlayLog(this) }
    val saveBackups by lazy { io.github.prayasj.portkraken.data.SaveBackups(this) { gameDownloads.items.value.values } }
    val collections by lazy { io.github.prayasj.portkraken.data.CollectionStore(this) }
    val controls by lazy { io.github.prayasj.portkraken.data.ControlStore(this) }
    val appBackups by lazy { io.github.prayasj.portkraken.data.AppBackups(this) }
    val downloadGate by lazy { io.github.prayasj.portkraken.sources.DownloadGate(this) }
    val gameMover by lazy { io.github.prayasj.portkraken.sources.GameMover(this, gameDownloads) }
    val mods by lazy { io.github.prayasj.portkraken.mods.ModManager(this) }
    val workshop by lazy { io.github.prayasj.portkraken.mods.SteamWorkshop(this) }
    val oneTapSetup by lazy { io.github.prayasj.portkraken.sources.OneTapSetup(this) }
    val ownGames by lazy { io.github.prayasj.portkraken.sources.OwnLibrary(this) }
    val pcSaves by lazy { io.github.prayasj.portkraken.sources.PcSaveCopies(this) }
    val pcMover by lazy { io.github.prayasj.portkraken.sources.PcMover(this) }
    val pcMods by lazy { io.github.prayasj.portkraken.mods.PcModShelf(this) }
    val stats by lazy { io.github.prayasj.portkraken.sources.AppStats(this) }
    val sharedSettings by lazy { io.github.prayasj.portkraken.sources.SharedSettings(this) }
    val ownCheats by lazy { io.github.prayasj.portkraken.cheats.OwnCheats(this) }
    val freeGames by lazy { io.github.prayasj.portkraken.sources.FreeGames(this) }
    val pcLibrary by lazy { io.github.prayasj.portkraken.sources.PcLibrary(this) }
    val gameInfos by lazy { io.github.prayasj.portkraken.sources.GameInfos(this) }
    val windowsGames by lazy { io.github.prayasj.portkraken.sources.WindowsGames(this) }
    val storePlans by lazy { io.github.prayasj.portkraken.sources.StorePlans(this) }
    val updateChecker by lazy { io.github.prayasj.portkraken.sources.GameUpdateChecker(this) }
    val rommConnect: RommConnect by lazy { RommConnect(romm, RommHttp.api, CoroutineScope(SupervisorJob() + Dispatchers.Main)) }

    private fun processName(): String =
        if (android.os.Build.VERSION.SDK_INT >= 28) getProcessName()
        else runCatching { java.io.File("/proc/self/cmdline").readText().substringBefore('\u0000') }.getOrDefault("")

    /** The Windows programs that are downloaded when they are first needed. */
    val helpers by lazy { Helpers(java.io.File(filesDir, "helpers"), OkHttpClient()) }

    override fun onCreate() {
        super.onCreate()
        // A Windows game runs in a process of its own, which needs nothing of the library.
        if (processName().endsWith(":wine")) {
            io.github.prayasj.portkraken.ui.lookOfSessions(getString(R.string.app_name))
            app.amphora.sdk.SessionAdvice.onFailure = ::antiCheatNote
            return
        }
        UpdateCheckWorker.schedule(this)
        stats.ping()
        stats.fetchFixes()
        io.github.prayasj.portkraken.data.AppLanguage.forgetChoice(this)
        // A port installed for the first time: is its ROM on the player's RomM?
        installManager.onFirstInstall = { portId ->
            if (romm.connection.value != null) rommSuggester.onFirstInstall(portId)
            // A PC port: its page offers the game from Steam, GOG or Epic when the player has it there.
            storeOffers.offer(portId)
        }
        installManager.onUpdate = saveBackups::beforeUpdate
        // Workshop items that finished downloading while the app was closed become mods.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { workshop }
        // A move to the SD card that was cut off.
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch { pcMover.tidy() }
        // The daily RomM sweep by hash runs only while connected.
        CoroutineScope(SupervisorJob() + Dispatchers.Main).launch {
            romm.connection.collect { c ->
                if (c != null) io.github.prayasj.portkraken.sources.RommSweepWorker.schedule(this@PortKrakenApplication)
                else io.github.prayasj.portkraken.sources.RommSweepWorker.cancel(this@PortKrakenApplication)
            }
        }
    }

    /**
     * Cover art is cached on disk, so the library still has its covers offline. A short connect
     * timeout: when a CDN is blocked (Cloudflare during football matches in Spain) the cover moves
     * on to its next source in seconds instead of OkHttp's default ten.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .crossfade(true)
            .components {
                val client = OkHttpClient.Builder()
                    .connectTimeout(4, TimeUnit.SECONDS)
                    .readTimeout(20, TimeUnit.SECONDS)
                    .build()
                add(OkHttpNetworkFetcherFactory(callFactory = client))
            }
            .build()
}
