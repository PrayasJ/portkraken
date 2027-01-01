package io.github.prayasj.portkraken.steam

import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesFamilygroupsSteamclient as FamilyGroupsMessages
import io.github.prayasj.portkraken.core.download.ServerPicker
import io.github.prayasj.portkraken.data.downloadClient
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesPublishedfileSteamclient as Published
import `in`.dragonbra.javasteam.enums.EResult
import `in`.dragonbra.javasteam.steam.authentication.AuthSessionDetails
import `in`.dragonbra.javasteam.steam.authentication.IAuthenticator
import `in`.dragonbra.javasteam.steam.authentication.QrAuthSession
import `in`.dragonbra.javasteam.steam.cdn.Client
import `in`.dragonbra.javasteam.steam.cdn.DepotChunk
import `in`.dragonbra.javasteam.steam.cdn.Server
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesPlayerSteamclient as Player
import `in`.dragonbra.javasteam.enums.EOSType
import `in`.dragonbra.javasteam.steam.handlers.steamapps.GamePlayedInfo
import `in`.dragonbra.javasteam.steam.handlers.steamuserstats.SteamUserStats
import `in`.dragonbra.javasteam.steam.handlers.steamcloud.AppFileChangeList
import `in`.dragonbra.javasteam.steam.handlers.steamcloud.SteamCloud
import `in`.dragonbra.javasteam.protobufs.steamclient.SteammessagesCloudSteamclient as Cloud
import `in`.dragonbra.javasteam.steam.handlers.steamapps.License
import `in`.dragonbra.javasteam.steam.handlers.steamapps.PICSRequest
import `in`.dragonbra.javasteam.steam.handlers.steamapps.SteamApps
import `in`.dragonbra.javasteam.steam.handlers.steamapps.callback.LicenseListCallback
import `in`.dragonbra.javasteam.steam.handlers.steamcontent.SteamContent
import `in`.dragonbra.javasteam.steam.handlers.steamuser.LogOnDetails
import `in`.dragonbra.javasteam.steam.handlers.steamuser.SteamUser
import `in`.dragonbra.javasteam.steam.handlers.steamuser.callback.LoggedOnCallback
import `in`.dragonbra.javasteam.networking.steam3.ProtocolTypes
import `in`.dragonbra.javasteam.steam.steamclient.SteamClient
import `in`.dragonbra.javasteam.steam.steamclient.configuration.SteamConfiguration
import `in`.dragonbra.javasteam.steam.discovery.IServerListProvider
import `in`.dragonbra.javasteam.steam.discovery.ServerRecord
import java.time.Instant
import `in`.dragonbra.javasteam.steam.steamclient.callbackmgr.CallbackManager
import `in`.dragonbra.javasteam.steam.steamclient.callbacks.ConnectedCallback
import `in`.dragonbra.javasteam.steam.steamclient.callbacks.DisconnectedCallback
import `in`.dragonbra.javasteam.types.ChunkData
import `in`.dragonbra.javasteam.types.DepotManifest
import `in`.dragonbra.javasteam.types.KeyValue
import io.github.prayasj.portkraken.core.cloud.CloudFile
import io.github.prayasj.portkraken.core.cloud.CloudPlan
import io.github.prayasj.portkraken.core.cloud.CloudRule
import io.github.prayasj.portkraken.core.steam.SteamBranch
import io.github.prayasj.portkraken.core.steam.SteamDepot
import io.github.prayasj.portkraken.core.steam.SteamDepots
import io.github.prayasj.portkraken.core.steam.SteamLicense
import io.github.prayasj.portkraken.core.steam.SteamAchievement
import io.github.prayasj.portkraken.core.steam.SteamProgress
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.future.await
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.buffer
import okio.source
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.zip.ZipInputStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Why talking to Steam failed, in the player's terms. [message], when there is one, is a short
 * note of what failed (shown to the player to report it).
 */
class SteamException(val reason: Reason, message: String? = null) : Exception(message) {
    enum class Reason { UNREACHABLE, SIGNED_OUT, NOT_OWNED, PASSWORD_BRANCH, NO_DEPOTS, MISSING_DLC, RATE_LIMITED, FAILED }
}

/** An item of a game's Steam Workshop. [manifest] is 0 for the oldest kind, which Steam keeps apart. */
data class WorkshopItem(val id: Long, val title: String, val appId: Int, val size: Long, val manifest: Long)

private const val WORKSHOP_PAGES = 10
/** The biggest save taken along. */
private const val CLOUD_MOST = 64 shl 20
/** Steam's number for it. */
private const val POST = 3

/**
 * One connection to Steam with JavaSteam: connect, sign in (with the saved refresh token, or by
 * QR or name and password during pairing), and the calls PortKraken needs: licenses, app and package
 * info (PICS), depot keys, manifests and chunks from Steam's CDN. Opened when needed and closed by
 * its owner when idle. Nothing here logs tokens, the account, the steamid or paths.
 */
class SteamSession : Closeable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // TCP to Steam's servers (port 27017, Steam's own encryption) and, where that port is blocked,
    // WebSockets over port 443 with OkHttp (see [SteamConnections]). PortKraken asks Steam's
    // directory for both lists itself and alternates them, so a blocked port costs one attempt.
    /** What happened while connecting (kinds of failure only: no addresses, tokens or account). */
    val trail = SteamTrail()
    val client = SteamClient(SteamConfiguration.create {
        it.withProtocolTypes(java.util.EnumSet.of(ProtocolTypes.TCP, ProtocolTypes.WEB_SOCKET))
            .withConnectionFactory(SteamConnections(trail))
            .withDirectoryFetch(false)
            .withServerListProvider(SteamServers)
            .withHttpClient(downloadClient())
    })
    private val manager = CallbackManager(client)
    private val user = requireNotNull(client.getHandler<SteamUser>())
    private val apps = requireNotNull(client.getHandler<SteamApps>())
    private val content = requireNotNull(client.getHandler<SteamContent>())
    private val cloud = requireNotNull(client.getHandler<SteamCloud>())
    /** Steam tells the devices of an account apart by it. */
    private val cloudClient = java.security.SecureRandom().nextLong() ushr 1
    private val userStats = requireNotNull(client.getHandler<SteamUserStats>())
    @Volatile private var connected = CompletableDeferred<Boolean>()
    /** The connection PortKraken closed between two attempts is gone. */
    @Volatile private var gone = CompletableDeferred<Unit>()
    private var loggedOn = CompletableDeferred<LoggedOnCallback>()
    private var licenses = CompletableDeferred<List<License>>()
    @Volatile private var running = true
    private val depotKeys = ConcurrentHashMap<Int, ByteArray>()
    private val cdnMutex = Mutex()
    private var cdn: Client? = null
    private var servers: List<Server> = emptyList()

    val isConnected: Boolean get() = client.isConnected

    /** The account's id (the low 32 bits of its steamid), once signed in. */
    var accountId: Long = 0
        private set

    init {
        manager.subscribe(ConnectedCallback::class.java) { connected.complete(true) }
        manager.subscribe(DisconnectedCallback::class.java) {
            gone.complete(Unit)
            // PortKraken's own disconnect between attempts must not fail the next attempt.
            if (!it.isUserInitiated && !connected.isCompleted) connected.complete(false)
            if (!loggedOn.isCompleted) loggedOn.completeExceptionally(SteamException(SteamException.Reason.UNREACHABLE, trail.note("logon: disconnected")))
        }
        manager.subscribe(LoggedOnCallback::class.java) { loggedOn.complete(it) }
        manager.subscribe(LicenseListCallback::class.java) { if (it.result == EResult.OK) licenses.complete(it.licenseList) }
        Thread({ while (running) runCatching { manager.runWaitCallbacks(500) } }, "steam-callbacks").apply { isDaemon = true }.start()
    }

    /**
     * Connects to one of Steam's servers. A server that doesn't answer is marked bad by JavaSteam,
     * so each new attempt goes to the next one (port 443 and TCP alternate).
     */
    suspend fun connect() {
        SteamTrail.listen()
        repeat(CONNECT_TRIES) {
            connected = CompletableDeferred()
            // Off the main thread: the server list is fetched over the network here.
            // JavaSteam asserts there is no earlier connection: one that is slow to close costs an attempt, not the app.
            val started = kotlinx.coroutines.withContext(Dispatchers.IO) {
                SteamTrail.current = trail
                try { client.connect(); true } catch (e: AssertionError) { trail.add("still closing"); false }
            }
            val ok = started && (withTimeoutOrNull(TRY_MS) { connected.await() } ?: run { trail.add("timeout"); false })
            if (ok) return
            gone = CompletableDeferred()
            kotlinx.coroutines.withContext(Dispatchers.IO) { runCatching { client.disconnect() } }
            // It closes on its own thread: the next attempt starts once it has.
            withTimeoutOrNull(CLOSE_MS) { gone.await() }
        }
        throw SteamException(SteamException.Reason.UNREACHABLE, trail.note("connect"))
    }

    /** Signs in with a saved refresh token. */
    suspend fun logOn(accountName: String, refreshToken: String) {
        loggedOn = CompletableDeferred()
        licenses = CompletableDeferred()
        user.logOn(LogOnDetails(username = accountName, accessToken = refreshToken, shouldRememberPassword = true))
        val result = runCatching { withTimeout(CONNECT_MS) { loggedOn.await() } }.getOrElse {
            throw it as? SteamException ?: SteamException(SteamException.Reason.UNREACHABLE, trail.note("logon: no answer"))
        }
        when (result.result) {
            EResult.OK -> accountId = result.clientSteamID?.accountID ?: 0
            EResult.InvalidPassword, EResult.AccessDenied, EResult.Expired, EResult.Revoked, EResult.InvalidSignature ->
                throw SteamException(SteamException.Reason.SIGNED_OUT)
            EResult.RateLimitExceeded, EResult.AccountLoginDeniedThrottle -> throw SteamException(SteamException.Reason.RATE_LIMITED)
            EResult.ServiceUnavailable, EResult.TryAnotherCM, EResult.Busy ->
                throw SteamException(SteamException.Reason.UNREACHABLE, "logon: ${result.result}")
            else -> throw SteamException(SteamException.Reason.FAILED, "logon: ${result.result}")
        }
    }

    /** Starts a QR sign-in: the URL to show (it can change: [QrAuthSession.challengeUrlChanged]). */
    suspend fun beginQr(deviceName: String): QrAuthSession {
        val details = AuthSessionDetails().apply { this.deviceFriendlyName = deviceName; persistentSession = true }
        return client.authentication.beginAuthSessionViaQR(details).await()
    }

    /** Starts a sign-in with name and password; Steam Guard asks [authenticator] for codes. The password isn't kept. */
    suspend fun beginCredentials(name: String, password: String, guardData: String?, deviceName: String, authenticator: IAuthenticator) =
        client.authentication.beginAuthSessionViaCredentials(
            AuthSessionDetails().apply {
                username = name
                this.password = password
                this.guardData = guardData
                deviceFriendlyName = deviceName
                persistentSession = true
                this.authenticator = authenticator
            },
        ).await()

    /** The account's licenses (after [logOn]), as core sees them. */
    suspend fun licenses(): List<SteamLicense> =
        runCatching { withTimeout(CONNECT_MS) { licenses.await() } }.getOrElse { throw SteamException(SteamException.Reason.UNREACHABLE) }
            .map { SteamLicense(it.packageID, it.ownerAccountID) }

    private suspend fun accessTokens(appIds: List<Int>, packageIds: List<Int>): Pair<Map<Int, Long>, Map<Int, Long>> {
        val t = apps.picsGetAccessTokens(appIds, packageIds).await()
        return t.appTokens to t.packageTokens
    }

    /** The apps of each package (PICS). */
    suspend fun appsOfPackages(packageIds: List<Int>): Map<Int, List<Int>> {
        val out = HashMap<Int, List<Int>>()
        for (batch in packageIds.chunked(100)) {
            val (_, tokens) = accessTokens(emptyList(), batch)
            val result = apps.picsGetProductInfo(emptyList(), batch.map { PICSRequest(it, tokens[it] ?: 0L) }).await()
            for (cb in result.results) for ((id, info) in cb.packages) {
                out[id] = info.keyValues["appids"].children.mapNotNull { it.asInteger(-1).takeIf { a -> a > 0 } }
            }
        }
        return out
    }

    /** An app's PICS info: its depots, branches and installdir. */
    suspend fun appInfo(appId: Int): AppInfo {
        val (tokens, _) = accessTokens(listOf(appId), emptyList())
        val result = apps.picsGetProductInfo(listOf(PICSRequest(appId, tokens[appId] ?: 0L)), emptyList()).await()
        val kv = result.results.firstNotNullOfOrNull { it.apps[appId] }?.keyValues ?: throw SteamException(SteamException.Reason.NOT_OWNED)
        return parseAppInfo(kv)
    }

    /**
     * The names and covers of [appIds]: with no name for what isn't a game (a DLC, a tool, a demo), or
     * that Steam says nothing about.
     */
    /** The names of [appIds], DLC and all; what Steam doesn't say is left out. */
    suspend fun appNames(appIds: List<Int>): Map<Int, String> {
        val (tokens, _) = accessTokens(appIds, emptyList())
        val result = apps.picsGetProductInfo(appIds.map { PICSRequest(it, tokens[it] ?: 0L) }, emptyList()).await()
        return result.results.flatMap { it.apps.entries }.mapNotNull { (id, info) -> info.keyValues["common"]["name"].value?.takeIf(String::isNotBlank)?.let { id to it } }.toMap()
    }

    suspend fun gameNames(appIds: List<Int>): List<io.github.prayasj.portkraken.sources.PcGame> {
        val (tokens, _) = accessTokens(appIds, emptyList())
        val result = apps.picsGetProductInfo(appIds.map { PICSRequest(it, tokens[it] ?: 0L) }, emptyList()).await()
        val found = HashMap<Int, KeyValue>()
        for (answer in result.results) for ((id, info) in answer.apps) found[id] = info.keyValues["common"]
        return appIds.map { id ->
            val common = found[id]
            val name = common?.get("name")?.value?.takeIf { common["type"].value.equals("game", ignoreCase = true) }.orEmpty()
            // Newer games keep their cover under a folder with a changing name.
            val cover = common?.get("library_assets_full")?.get("library_capsule")?.get("image")?.get("english")?.value
            io.github.prayasj.portkraken.sources.PcGame(
                io.github.prayasj.portkraken.core.sources.FileSource.STEAM, "$id", name,
                if (name.isEmpty()) emptyList() else listOf(cover, "library_600x900.jpg", "header.jpg").filterNotNull().distinct()
                    .map { "https://shared.steamstatic.com/store_item_assets/steam/apps/$id/$it" },
            )
        }
    }

    /** What each game takes to download on Windows in English, without its DLC; what Steam doesn't say is left out. */
    suspend fun sizes(appIds: List<Int>): Map<Int, Long> {
        val (tokens, _) = accessTokens(appIds, emptyList())
        val result = apps.picsGetProductInfo(appIds.map { PICSRequest(it, tokens[it] ?: 0L) }, emptyList()).await()
        return result.results.flatMap { it.apps.entries }.associate { (id, info) ->
            id to info.keyValues["depots"].children.filter { d ->
                val config = d["config"]
                val os = config["oslist"].value.orEmpty()
                val language = config["language"].value.orEmpty()
                d.name?.toIntOrNull() != null && d["dlcappid"].value == null && !d["sharedinstall"].asBoolean(false) &&
                    (os.isEmpty() || "windows" in os) && (language.isEmpty() || language == "english") && config["osarch"].value != "32"
            }.sumOf { d -> d["manifests"]["public"].let { SteamDepots.downloadSize(it["download"].value?.toLongOrNull(), it["size"].value?.toLongOrNull()) } }
        }.filterValues { it > 0 }
    }

    /** The folders whose files Steam Cloud takes along on Windows. */
    suspend fun cloudRules(appId: Int): List<CloudRule> {
        val (tokens, _) = accessTokens(listOf(appId), emptyList())
        val result = apps.picsGetProductInfo(listOf(PICSRequest(appId, tokens[appId] ?: 0L)), emptyList()).await()
        val kv = result.results.firstNotNullOfOrNull { it.apps[appId] }?.keyValues ?: return emptyList()
        return kv["ufs"]["savefiles"].children.mapNotNull { one ->
            val on = one["platforms"].children.mapNotNull { it.value?.lowercase() }
            if (on.isNotEmpty() && "windows" !in on && "all" !in on) return@mapNotNull null
            CloudRule(one["root"].value ?: return@mapNotNull null, one["path"].value.orEmpty(), one["pattern"].value ?: "*", one["recursive"].asBoolean(false))
        }
    }

    /** What the player's Steam Cloud has of [appId]. */
    suspend fun cloudFiles(appId: Int): List<CloudFile> {
        // Asked directly: JavaSteam's own call takes an error for an empty cloud, and a full one could be written over.
        val answer = cloudService.getAppFileChangelist(Cloud.CCloud_GetAppFileChangelist_Request.newBuilder().setAppid(appId).setSyncedChangeNumber(0).build()).await()
        if (answer.result != EResult.OK) throw SteamException(SteamException.Reason.FAILED, "cloud ${answer.result}")
        val list = AppFileChangeList(answer.body)
        // Everything is asked for, so a part of it only is not to be trusted.
        if (list.isOnlyDelta) throw SteamException(SteamException.Reason.FAILED, "cloud list")
        return list.files.filter { it.persistState.number == 0 }.map { one ->
            // Without a shared start the place is none in the list.
            val start = list.pathPrefixes.getOrNull(one.pathPrefixIndex).orEmpty()
            CloudFile(CloudPlan.name(start, one.filename), CloudPlan.hex(one.shaFile), one.rawFileSize.toLong(), one.timestamp.time)
        }
    }

    /** The bytes of [file], checked against what Steam said of it. */
    suspend fun cloudGet(appId: Int, file: CloudFile): ByteArray {
        val at = cloud.clientFileDownload(appId, file.name).await()
        if (at.urlHost.isEmpty() || at.encrypted || at.rawFileSize !in 0..CLOUD_MOST) throw IOException("cloud file")
        val request = Request.Builder().url("https://${at.urlHost}${at.urlPath}").apply { at.requestHeaders.forEach { header(it.name, it.value) } }.build()
        val body = downloadClient().newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("cloud: HTTP ${r.code}")
            r.body.source().run {
                if (request(CLOUD_MOST + 1L)) throw IOException("cloud file")
                readByteArray()
            }
        }
        fun right(bytes: ByteArray) = CloudPlan.sha1(bytes) == file.sha1
        // Steam packs what gets smaller by it.
        val raw = if (right(body)) body else ZipInputStream(body.inputStream()).use { zip ->
            if (zip.nextEntry == null) body else zip.source().buffer().run {
                if (request(CLOUD_MOST + 1L)) throw IOException("cloud file")
                readByteArray()
            }
        }
        if (!right(raw)) throw IOException("cloud file")
        return raw
    }

    /** Puts [files] in the player's Steam Cloud, by Steam's names. All of them are told as done, or none. */
    suspend fun cloudSend(appId: Int, files: Map<String, File>) {
        val batch = cloud.beginAppUploadBatch(appId = appId, machineName = "PortKraken", filesToUpload = files.keys.toList(), filesToDelete = emptyList(), clientId = cloudClient, appBuildId = 0).await()
        if (batch.batchID == 0L) throw SteamException(SteamException.Reason.FAILED, "cloud batch")
        var well = false
        try {
            for ((name, file) in files) {
                val bytes = file.readBytes()
                if (bytes.size > CLOUD_MOST) throw IOException("too big for the cloud")
                val sha = java.security.MessageDigest.getInstance("SHA-1").digest(bytes)
                val upload = cloud.beginFileUpload(
                    appId = appId, fileSize = bytes.size, rawFileSize = bytes.size, fileSha = sha, timestamp = java.util.Date(file.lastModified()), filename = name,
                    canEncrypt = false, uploadBatchId = batch.batchID,
                ).await()
                if (upload.encryptFile) throw IOException("cloud wants it encrypted")
                var sent = false
                try {
                    for (block in upload.blockRequests) {
                        val part = block.explicitBodyData.takeIf { it.isNotEmpty() } ?: bytes.copyOfRange(block.blockOffset.toInt(), block.blockOffset.toInt() + block.blockLength)
                        val headers = block.requestHeaders.filterNot { it.name.equals("Content-Length", true) }
                        val type = headers.firstOrNull { it.name.equals("Content-Type", true) }?.value?.toMediaTypeOrNull()
                        val request = Request.Builder().url("https://${block.urlHost}${block.urlPath}").apply { headers.forEach { header(it.name, it.value) } }
                            .method(if (block.httpMethod == POST) "POST" else "PUT", part.toRequestBody(type)).build()
                        downloadClient().newCall(request).execute().use { r -> if (!r.isSuccessful) throw IOException("cloud: HTTP ${r.code}") }
                    }
                    sent = true
                } finally {
                    withContext(NonCancellable) {
                        val kept = cloud.commitFileUpload(transferSucceeded = sent, appId = appId, fileSha = sha, filename = name).await()
                        if (sent && !kept) throw IOException("cloud didn't keep it")
                    }
                }
            }
            well = true
        } finally {
            withContext(NonCancellable) { cloud.completeAppUploadBatch(appId, batch.batchID, if (well) EResult.OK else EResult.Fail).await() }
        }
    }

    data class AppInfo(val depots: List<SteamDepot>, val branches: List<SteamBranch>, val installdir: String?, val buildId: Long?, val launchExe: String, val launchArgs: String = "")

    private fun parseAppInfo(kv: KeyValue): AppInfo {
        val depotsKv = kv["depots"]
        val branches = depotsKv["branches"].children.map { b -> SteamBranch(b.name ?: "", b["pwdrequired"].asBoolean(false)) }
        val depots = depotsKv.children.mapNotNull { d ->
            val id = d.name?.toIntOrNull() ?: return@mapNotNull null
            val config = d["config"]
            SteamDepot(
                id = id,
                oslist = config["oslist"].value?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }?.toSet().orEmpty(),
                language = config["language"].value?.takeIf { it.isNotBlank() },
                manifests = d["manifests"].children.mapNotNull { m -> m["gid"].value?.toLongOrNull()?.let { (m.name ?: "") to it } }.toMap(),
                osarch = config["osarch"].value?.takeIf { it.isNotBlank() },
                sharedInstall = d["sharedinstall"].asBoolean(false),
                fromApp = d["depotfromapp"].value?.toIntOrNull(),
                dlcAppId = d["dlcappid"].value?.toIntOrNull(),
                bytes = d["manifests"]["public"]["size"].value?.toLongOrNull() ?: 0,
            )
        }
        val installdir = kv["config"]["installdir"].value
        val buildId = depotsKv["branches"]["public"]["buildid"].value?.toLongOrNull()
        // The first way to start it on Windows: Steam lists them in order.
        val launch = kv["config"]["launch"].children.firstOrNull { l ->
            val os = l["config"]["oslist"].value.orEmpty()
            (os.isEmpty() || "windows" in os) && l["config"]["betakey"].value.isNullOrEmpty() && l["executable"].value.orEmpty().endsWith(".exe", ignoreCase = true)
        }
        val exe = launch?.get("executable")?.value.orEmpty().replace('\\', '/').removePrefix("./")
        // Steam starts it with these: Ubisoft's games learn from them that they are Steam's copy.
        val args = launch?.get("arguments")?.value.orEmpty().trim()
        return AppInfo(depots, branches, installdir, buildId, exe, args)
    }

    private val workshop by lazy {
        requireNotNull(client.getHandler<`in`.dragonbra.javasteam.steam.handlers.steamunifiedmessages.SteamUnifiedMessages>())
            .createService(`in`.dragonbra.javasteam.rpc.service.PublishedFile::class.java)
    }

    private val cloudService by lazy {
        requireNotNull(client.getHandler<`in`.dragonbra.javasteam.steam.handlers.steamunifiedmessages.SteamUnifiedMessages>())
            .createService(`in`.dragonbra.javasteam.rpc.service.Cloud::class.java)
    }

    private val family by lazy {
        requireNotNull(client.getHandler<`in`.dragonbra.javasteam.steam.handlers.steamunifiedmessages.SteamUnifiedMessages>())
            .createService(`in`.dragonbra.javasteam.rpc.service.FamilyGroups::class.java)
    }

    /** The games the account's Steam family shares with it (after [logOn]); none for an account in no family. */
    suspend fun familyApps(): Set<Int> {
        val me = client.steamID?.convertToUInt64() ?: throw SteamException(SteamException.Reason.UNREACHABLE)
        val group = family.getFamilyGroupForUser(FamilyGroupsMessages.CFamilyGroups_GetFamilyGroupForUser_Request.newBuilder().setSteamid(me).build()).await()
        if (group.result != EResult.OK) throw SteamException(SteamException.Reason.FAILED, "family ${group.result}")
        if (group.body.isNotMemberOfAnyGroup || group.body.familyGroupid == 0L) return emptySet()
        val shared = family.getSharedLibraryApps(
            FamilyGroupsMessages.CFamilyGroups_GetSharedLibraryApps_Request.newBuilder().setFamilyGroupid(group.body.familyGroupid).setSteamid(me).build(),
        ).await()
        if (shared.result != EResult.OK) throw SteamException(SteamException.Reason.FAILED, "family library ${shared.result}")
        // One Steam gives a reason to leave out can't be played by this account.
        return shared.body.appsList.filter { it.excludeReason.number == 0 }.map { it.appid }.toSet()
    }

    private val player by lazy {
        requireNotNull(client.getHandler<`in`.dragonbra.javasteam.steam.handlers.steamunifiedmessages.SteamUnifiedMessages>())
            .createService(`in`.dragonbra.javasteam.rpc.service.Player::class.java)
    }

    /** Tells Steam that [appId] is being played now, or that nothing is. Steam counts the time in between. */
    fun playing(appId: Int?, build: Int = 0) = apps.notifyGamesPlayed(
        listOfNotNull(appId?.let { GamePlayedInfo(gameId = it.toLong(), processId = android.os.Process.myPid(), ownerId = accountId.toInt(), launchSource = FROM_LIBRARY, gameBuildId = build) }),
        EOSType.WinUnknown,
    )

    /** How long [appId] was played and its achievements. */
    suspend fun progress(appId: Int): SteamProgress {
        // Gone when the connection is; that says nothing about the sign-in.
        val me = client.steamID ?: throw SteamException(SteamException.Reason.UNREACHABLE)
        val asked = Player.CPlayer_GetOwnedGames_Request.newBuilder()
            .setSteamid(me.convertToUInt64()).setIncludePlayedFreeGames(true).addAppidsFilter(appId).build()
        val games = player.getOwnedGames(asked).await()
        val minutes = if (games.result == EResult.OK) games.body.gamesList.firstOrNull { it.appid == appId }?.playtimeForever else null
        val stats = userStats.getUserStats(appId, me).await()
        // A game without any answers "Fail" too.
        if (stats.result != EResult.OK) return SteamProgress(minutes, emptyList())
        val times = stats.achievementBlocks.associate { it.achievementId to it.unlockTime }
        // What is unlocked now. The times also keep what was reset since.
        val now = stats.stats.associate { it.statId to it.statValue }
        // From the game's whole list: Steam leaves out the blocks in which nothing is unlocked yet.
        val all = stats.schemaKeyValues["stats"].children.flatMap { block ->
            block["bits"].children.map { bit ->
                val number = block.name?.toIntOrNull()
                // Many lists have no "bit" of its own: the entry's name is it then.
                val at = SteamProgress.unlockedAt(now[number], times[number], bit["bit"].asInteger(bit.name?.toIntOrNull() ?: -1))
                val shown = bit["display"]
                fun text(key: String) = (shown[key]["english"].value ?: shown[key].value).orEmpty()
                val id = bit["name"].value.orEmpty()
                SteamAchievement(
                    id, text("name").ifEmpty { id }, text("desc"),
                    SteamProgress.icon(appId, shown[if (at > 0) "icon" else "icon_gray"].value ?: shown["icon"].value),
                    shown["hidden"].value == "1", at,
                )
            }
        }
        return SteamProgress(minutes, all)
    }

    /** The Workshop items of [appId] the account is subscribed to. */
    suspend fun workshopSubscriptions(appId: Int): List<WorkshopItem> {
        val found = mutableListOf<WorkshopItem>()
        for (page in 1..WORKSHOP_PAGES) {
            val request = Published.CPublishedFile_GetUserFiles_Request.newBuilder()
                .setSteamid(client.steamID!!.convertToUInt64()).setAppid(appId).setPage(page).setNumperpage(100).setType("mysubscriptions").build()
            val answer = workshop.getUserFiles(request).await()
            if (answer.result != EResult.OK) throw SteamException(SteamException.Reason.FAILED, "workshop ${answer.result}")
            val items = answer.body.publishedfiledetailsList
            found += items.map(::workshopItem)
            if (items.isEmpty() || found.size >= answer.body.total) break
        }
        return found.filter { it.title.isNotEmpty() }
    }

    /** One Workshop item, or null when it doesn't exist or isn't the player's to see. */
    suspend fun workshopItem(id: Long): WorkshopItem? {
        val answer = workshop.getDetails(Published.CPublishedFile_GetDetails_Request.newBuilder().addPublishedfileids(id).build()).await()
        if (answer.result != EResult.OK) throw SteamException(SteamException.Reason.FAILED, "workshop ${answer.result}")
        return answer.body.publishedfiledetailsList.firstOrNull()?.takeIf { it.result == EResult.OK.code() }?.let(::workshopItem)
    }

    private fun workshopItem(d: Published.PublishedFileDetails) =
        WorkshopItem(d.publishedfileid, d.title.ifEmpty { "${d.publishedfileid}" }, d.consumerAppid, d.fileSize, d.hcontentFile)

    /** The depot a game's Workshop files are in: its own, unless its info names another. */
    suspend fun workshopDepot(appId: Int): Int {
        val (tokens, _) = accessTokens(listOf(appId), emptyList())
        val result = apps.picsGetProductInfo(listOf(PICSRequest(appId, tokens[appId] ?: 0L)), emptyList()).await()
        val kv = result.results.firstNotNullOfOrNull { it.apps[appId] }?.keyValues ?: throw SteamException(SteamException.Reason.NOT_OWNED)
        return kv["depots"]["workshopdepot"].value?.toIntOrNull()?.takeIf { it > 0 } ?: appId
    }

    suspend fun depotKey(appId: Int, depotId: Int): ByteArray = depotKeys[depotId] ?: run {
        val cb = apps.getDepotDecryptionKey(depotId, appId).await()
        if (cb.result != EResult.OK) throw SteamException(if (cb.result == EResult.AccessDenied) SteamException.Reason.NOT_OWNED else SteamException.Reason.UNREACHABLE)
        cb.depotKey.also { depotKeys[depotId] = it }
    }

    private suspend fun cdn(): Pair<Client, List<Server>> = cdnMutex.withLock {
        val c = cdn ?: Client(client).also { cdn = it }
        if (servers.isEmpty()) {
            servers = content.getServersForSteamPipe(parentScope = scope).await()
                .filter { it.type == "SteamCache" || it.type == "CDN" }.sortedBy { it.weightedLoad }
            if (servers.isEmpty()) throw SteamException(SteamException.Reason.UNREACHABLE)
        }
        c to servers
    }

    /** A depot's manifest (file names already readable). */
    suspend fun manifest(appId: Int, depotId: Int, manifestId: Long, branch: String): DepotManifest {
        val code = content.getManifestRequestCode(depotId, appId, manifestId, branch, null, scope).await()
        val key = depotKey(appId, depotId)
        val (c, list) = cdn()
        var last: Exception? = null
        for (server in list.take(3)) {
            try {
                val m = c.downloadManifest(depotId, manifestId, code.toULong(), server, key)
                if (m.filenamesEncrypted) m.decryptFilenames(key)
                return m
            } catch (e: Exception) {
                last = e
            }
        }
        throw SteamException(SteamException.Reason.UNREACHABLE, last?.javaClass?.simpleName)
    }

    private var picker: Pair<List<Server>, ServerPicker<Server>>? = null

    /** The servers with the least to do, by Steam's own word, and how they do here. */
    private fun picker(list: List<Server>): ServerPicker<Server> = synchronized(this) {
        picker?.takeIf { it.first === list }?.second ?: ServerPicker(list.take(SPREAD)).also { picker = list to it }
    }

    /** One chunk, decrypted, decompressed and checked: its bytes. */
    suspend fun chunk(appId: Int, depotId: Int, chunk: ChunkData): ByteArray {
        val key = depotKey(appId, depotId)
        val (c, list) = cdn()
        var last: Exception? = null
        val picker = picker(list)
        val tried = HashSet<Server>()
        while (tried.size < 4) {
            val server = picker.take(tried) ?: break
            tried += server
            val from = System.nanoTime()
            val compressed = ByteArray(chunk.compressedLength)
            try {
                c.downloadDepotChunk(depotId, chunk, server, compressed, key)
            } catch (e: Exception) {
                picker.failed(server)
                last = e
                continue
            }
            picker.done(server, chunk.compressedLength.toLong(), (System.nanoTime() - from) / 1_000_000)
            try {
                val out = ByteArray(chunk.uncompressedLength)
                val n = withContext(UNPACKING) { DepotChunk.process(chunk, compressed, out, key) }
                return if (n == out.size) out else out.copyOf(n)
            } catch (e: Exception) {
                last = e
            }
        }
        // Only this piece failed: the session is fine, and others are using it.
        throw java.io.IOException("piece: " + last?.javaClass?.simpleName)
    }

    override fun close() {
        running = false
        depotKeys.values.forEach { it.fill(0) }
        depotKeys.clear()
        // Logging off writes to the socket: never on the main thread (Cancel in the sign-in).
        Thread({
            runCatching { user.logOff() }
            runCatching { client.disconnect() }
            runCatching { cdn?.close() }
        }, "steam-close").apply { isDaemon = true }.start()
    }

    private companion object {
        /** What Steam's own library says it starts a game from. */
        const val FROM_LIBRARY = 100
        const val SPREAD = 6
        /**
         * JavaSteam keeps 8 MB for good on every thread that ever unpacked a piece, and the usual threads are up to
         * 64: more than Android gives the app. So it is always these few, which end when there is nothing to do.
         */
        val UNPACKING = java.util.concurrent.ThreadPoolExecutor(4, 4, 20, java.util.concurrent.TimeUnit.SECONDS, java.util.concurrent.LinkedBlockingQueue()) { r ->
            Thread(r, "steam-unpack").apply { isDaemon = true }
        }.apply { allowCoreThreadTimeOut(true) }.asCoroutineDispatcher()
        const val CONNECT_MS = 30_000L
        const val TRY_MS = 15_000L
        const val CLOSE_MS = 3_000L
        const val CONNECT_TRIES = 4
    }
}

/**
 * Steam's servers from its directory over OkHttp, kept for an hour: TCP ("netfilter", port 27017)
 * and WebSockets on port 443, alternated so that a network blocking one kind still connects on
 * the next attempt. If the directory can't be reached, the last list (or none) is used.
 */
private object SteamServers : IServerListProvider {
    private val http = okhttp3.OkHttpClient.Builder().callTimeout(15, java.util.concurrent.TimeUnit.SECONDS).build()
    @Volatile private var servers: List<ServerRecord> = emptyList()
    @Volatile private var fetchedAt: Instant = Instant.EPOCH

    override val lastServerListRefresh: Instant get() = fetchedAt

    private var turn = 0

    /**
     * Each new session starts one TCP and one port 443 server further down the list, so trying
     * again (or the retry after TryAnotherCM) doesn't land on the same server.
     */
    @Synchronized
    override fun fetchServerList(): List<ServerRecord> {
        val list = currentList()
        if (list.isEmpty()) return list
        // Each kind rotated on its own, then alternated again with the first kind of the list first.
        val t = turn++
        val (first, second) = list.partition { it.protocolTypes == list.first().protocolTypes }
        fun List<ServerRecord>.rotated() = if (isEmpty()) this else (t % size).let { drop(it) + take(it) }
        val a = first.rotated()
        val b = second.rotated()
        return buildList { for (i in 0 until maxOf(a.size, b.size)) { a.getOrNull(i)?.let(::add); b.getOrNull(i)?.let(::add) } }
    }

    private fun currentList(): List<ServerRecord> {
        if (servers.isNotEmpty() && Instant.now().isBefore(fetchedAt.plusSeconds(3600))) return servers
        val tcp = endpoints("netfilter").mapNotNull { (host, port) -> runCatching { ServerRecord.createServer(host, port, ProtocolTypes.TCP) }.getOrNull() }
        val ws = endpoints("websockets").filter { it.second == 443 }
            .mapNotNull { (host, port) -> runCatching { ServerRecord.createServer(host, port, ProtocolTypes.WEB_SOCKET) }.getOrNull() }
        val fresh = buildList {
            // Port 443 first: most of the TCP servers the directory lists don't answer on 27017
            // any more (December 2026), and a dead first server was the whole sign-in failing.
            for (i in 0 until maxOf(tcp.size, ws.size)) {
                ws.getOrNull(i)?.let(::add)
                tcp.getOrNull(i)?.let(::add)
            }
        }
        if (fresh.isNotEmpty()) {
            servers = fresh
            fetchedAt = Instant.now()
        }
        // Steam's directory (api.steampowered.com) unreachable, blocked, or turned down over HTTPS
        // (a device whose date is wrong): a few of Steam's TCP servers (no HTTPS, so the date
        // doesn't matter) and port 443 servers by name, alternated, so the sign-in can still try.
        return servers.ifEmpty {
            SteamTrail.current?.add("no directory")
            buildList {
                for (i in 0 until maxOf(FALLBACK_TCP.size, FALLBACK.size)) {
                    FALLBACK_TCP.getOrNull(i)?.let { runCatching { ServerRecord.createServer(it, 27017, ProtocolTypes.TCP) }.getOrNull() }?.let(::add)
                    FALLBACK.getOrNull(i)?.let { runCatching { ServerRecord.createServer(it, 443, ProtocolTypes.WEB_SOCKET) }.getOrNull() }?.let(::add)
                }
            }
        }
    }

    private fun endpoints(type: String): List<Pair<String, Int>> = runCatching {
        http.newCall(okhttp3.Request.Builder().url("$DIRECTORY&cmtype=$type").build()).execute().use { r ->
            val list = org.json.JSONObject(r.body.string()).getJSONObject("response").getJSONArray("serverlist")
            (0 until list.length()).mapNotNull { i ->
                val endpoint = list.getJSONObject(i).optString("endpoint")
                val port = endpoint.substringAfterLast(':').toIntOrNull() ?: return@mapNotNull null
                endpoint.substringBeforeLast(':') to port
            }
        }
    }.getOrElse {
        SteamTrail.current?.add("directory " + SteamTrail.kind(it))
        emptyList()
    }

    override fun updateServerList(endpoints: List<ServerRecord>) = Unit

    private const val DIRECTORY = "https://api.steampowered.com/ISteamDirectory/GetCMListForConnect/v1/?cellid=0"
    private val FALLBACK = listOf(
        "cmp1-ord1.steamserver.net", "cmp1-sea1.steamserver.net", "cmp1-dfw2.steamserver.net",
        "cmp1-lax1.steamserver.net", "cmp2-ord1.steamserver.net", "cmp1-sgp1.steamserver.net",
    )

    /** Steam's TCP servers ("netfilter") that answered on 27017 in December 2026. */
    private val FALLBACK_TCP = listOf("162.254.196.67", "155.133.248.38", "162.254.197.39", "162.254.192.101", "162.254.193.102")
}

/**
 * A short record of what went wrong while connecting to Steam, to show with the error so a
 * player's screenshot says why: the kind of each failure (an exception's class, "timeout"...),
 * never addresses, tokens or the account. JavaSteam reports its TCP failures only to its log
 * listeners, so one listener writes them to the trail of the session that is connecting.
 */
class SteamTrail {
    private val events = java.util.concurrent.ConcurrentLinkedQueue<String>()

    fun add(event: String) {
        val e = event.take(60)
        if (events.size < MAX && e !in events) events.add(e)
    }

    /** "[stage] event, event…" for the error message. */
    fun note(stage: String): String = (listOf(stage) + events).joinToString(" · ")

    companion object {
        private const val MAX = 12
        @Volatile var current: SteamTrail? = null
        private val listening = java.util.concurrent.atomic.AtomicBoolean(false)
        /** Shown in the trail when a server's certificate isn't valid at the device's date. */
        const val CLOCK = "clock"

        /**
         * The kind of [t]: [CLOCK] when HTTPS failed because a certificate is expired or not yet
         * valid at the device's date (the device's clock is wrong), else the exception's class.
         */
        fun kind(t: Throwable): String {
            var c: Throwable? = t
            while (c != null) {
                if (c is java.security.cert.CertificateExpiredException || c is java.security.cert.CertificateNotYetValidException) return CLOCK
                c = c.cause
            }
            return t.javaClass.simpleName
        }

        private val NETWORK = setOf("TcpConnection", "EnvelopeEncryptedConnection", "CMClient", "SmartCMServerList")

        fun listen() {
            if (!listening.compareAndSet(false, true)) return
            `in`.dragonbra.javasteam.util.log.LogManager.addListener(object : `in`.dragonbra.javasteam.util.log.LogListener {
                override fun onLog(clazz: Class<*>, message: String?, throwable: Throwable?) = record(clazz, message, throwable)
                override fun onError(clazz: Class<*>, message: String?, throwable: Throwable?) = record(clazz, message, throwable)
            })
        }

        private fun record(clazz: Class<*>, message: String?, throwable: Throwable?) {
            if (clazz.simpleName !in NETWORK) return
            val trail = current ?: return
            when {
                throwable != null -> trail.add("tcp " + throwable.javaClass.simpleName)
                message == null -> Unit
                message.startsWith("Timed out while connecting") -> trail.add("tcp timeout")
                message.startsWith("Encryption") || message.contains("universe") -> trail.add("tcp encryption")
                message.startsWith("No CM servers") -> trail.add("no servers")
            }
        }
    }
}
