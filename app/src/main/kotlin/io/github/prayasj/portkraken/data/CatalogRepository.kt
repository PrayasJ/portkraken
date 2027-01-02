package io.github.prayasj.portkraken.data

import android.content.Context
import io.github.prayasj.portkraken.core.catalog.CatalogIndex
import io.github.prayasj.portkraken.core.catalog.CatalogParser
import io.github.prayasj.portkraken.core.catalog.Port
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Where a loaded catalog came from. */
enum class CatalogSource { NETWORK, CACHE }

data class LoadedCatalog(
    val index: CatalogIndex,
    val source: CatalogSource,
    /** The ETag of the downloaded `index.json`, to ask for it again only when it changed. */
    val etag: String? = null,
)

/** What a foreground refresh did. Failures are silent: the app keeps the catalog it has. */
sealed interface CatalogRefreshResult {
    data object NotModified : CatalogRefreshResult
    data class Updated(val catalog: LoadedCatalog) : CatalogRefreshResult
    data object Failed : CatalogRefreshResult
}

/**
 * Downloads `index.json` and keeps the last good copy in [cacheFile], so the
 * catalog still opens without a connection. The servers in [catalogUrls] are
 * tried in order, and the last good copy is used when none answers.
 */
class CatalogRepository(
    private val catalogUrls: List<String>,
    private val cacheFile: File,
    private val client: OkHttpClient = Http.client,
    /** PortKraken's own list of ports the catalog doesn't have, in the same format. */
    private val extra: ExtraPorts? = null,
) {
    private fun parse(text: String): CatalogIndex = CatalogParser.parse(text).with(extra?.ports().orEmpty())

    suspend fun load(): LoadedCatalog = withContext(Dispatchers.IO) {
        try {
            extra?.refresh()
            var fetched = downloadAny(savedEtag())
            if (fetched == Fetch.NotModified) {
                readCache()?.let { return@withContext it.copy(source = CatalogSource.NETWORK) }
                // The kept copy can't be read: ask for the whole file.
                fetched = downloadAny(ifNoneMatch = null)
            }
            store(fetched as Fetch.Body)
        } catch (e: IOException) {
            readCache() ?: throw e
        }
    }

    /** The last good copy, if there is one: shown at once while the servers are asked for changes. */
    suspend fun saved(): LoadedCatalog? = withContext(Dispatchers.IO) { readCache() }

    /**
     * Asks for the catalog again with [ifNoneMatch] (the ETag of the last good download).
     * A 304 means the copy on disk is still current; a 200 is parsed and replaces it.
     */
    suspend fun refresh(ifNoneMatch: String?): CatalogRefreshResult = withContext(Dispatchers.IO) {
        try {
            extra?.refresh()
            when (val fetched = downloadAny(savedEtag() ?: ifNoneMatch)) {
                // The background check may have saved a newer copy than the caller holds.
                Fetch.NotModified -> readCache()
                    ?.takeIf { it.etag != null && it.etag != ifNoneMatch }
                    ?.let { CatalogRefreshResult.Updated(it.copy(source = CatalogSource.NETWORK)) }
                    ?: CatalogRefreshResult.NotModified
                is Fetch.Body -> CatalogRefreshResult.Updated(store(fetched))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            CatalogRefreshResult.Failed
        }
    }

    private val etagFile = File(cacheFile.path + ".etag")

    /** The ETag of the kept copy, or null when there is no copy to fall back on. */
    private fun savedEtag(): String? =
        if (cacheFile.exists() && etagFile.exists()) etagFile.readText().ifBlank { null } else null

    /** Parses [fetched] and keeps it; a catalog that doesn't parse replaces nothing. */
    private fun store(fetched: Fetch.Body): LoadedCatalog {
        val index = parse(fetched.body)
        cacheFile.parentFile?.mkdirs()
        etagFile.delete()
        cacheFile.writeText(fetched.body)
        fetched.etag?.let { etagFile.writeText(it) }
        return LoadedCatalog(index, CatalogSource.NETWORK, fetched.etag)
    }

    private fun downloadAny(ifNoneMatch: String?): Fetch {
        var failure: IOException? = null
        for (url in catalogUrls) {
            try {
                return download(url, ifNoneMatch)
            } catch (e: IOException) {
                failure = e
            }
        }
        throw failure ?: IOException("No catalog server")
    }

    private fun download(url: String, ifNoneMatch: String?): Fetch {
        val request = Request.Builder()
            .url(url)
            .apply { if (ifNoneMatch != null) header("If-None-Match", ifNoneMatch) }
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 304) return Fetch.NotModified
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            val body = response.body?.string() ?: throw IOException("Empty catalog response")
            return Fetch.Body(body, response.header("ETag"))
        }
    }

    private fun readCache(): LoadedCatalog? {
        if (!cacheFile.exists()) return null
        return runCatching { LoadedCatalog(parse(cacheFile.readText()), CatalogSource.CACHE, savedEtag()) }
            .getOrNull()
    }

    private sealed interface Fetch {
        data object NotModified : Fetch
        data class Body(val body: String, val etag: String?) : Fetch
    }
}

/** PortKraken's own list: the one that came with the app or, when newer, the copy fetched from the project's page. */
class ExtraPorts(private val context: Context) {
    private val kept = File(context.filesDir, "catalog/extra-ports.json")
    @Volatile private var known: List<Port>? = null

    /** What is on the device; never waits for the network. */
    fun ports(): List<Port> = known ?: run {
        val shipped = runCatching { context.assets.open("extra-ports.json").bufferedReader().use { CatalogParser.parse(it.readText()) } }.getOrNull()
        val fetched = runCatching { kept.takeIf { it.exists() }?.let { CatalogParser.parse(it.readText()) } }.getOrNull()
        listOfNotNull(shipped, fetched).maxByOrNull { it.generatedAt }?.ports.orEmpty().also { known = it }
    }

    /** Asks for a newer copy, once a day at most. Failing changes nothing. */
    fun refresh() {
        if (System.currentTimeMillis() - kept.lastModified() < DAY) return
        runCatching {
            Http.client.newCall(Request.Builder().url(URL).build()).execute().use { answer ->
                val text = (if (answer.isSuccessful) answer.body?.string() else null) ?: return
                if (CatalogParser.parse(text).ports.isEmpty()) return
                kept.parentFile?.mkdirs()
                val part = File(kept.path + ".part")
                part.writeText(text)
                if (part.renameTo(kept)) known = null
            }
        }
    }

    private companion object {
        const val URL = "https://prayasj.github.io/portkraken/ports.json"
        const val DAY = 24 * 60 * 60 * 1000L
    }
}
