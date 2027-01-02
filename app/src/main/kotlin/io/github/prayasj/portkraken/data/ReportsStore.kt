package io.github.prayasj.portkraken.data

import android.content.Context
import io.github.prayasj.portkraken.core.catalog.LiveReports
import io.github.prayasj.portkraken.core.net.Servers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * The catalog's compatibility reports and stars, kept on the phone. They are read from
 * `reports.json` on the catalog's file hosts, a static copy, and never from its feedback server.
 */
class ReportsStore(context: Context, private val client: OkHttpClient = Http.client) {
    private val file = File(context.filesDir, "reports/reports.json")
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The last answer kept, or null when there is none (or it can't be read). */
    fun cached(): LiveReports? =
        if (!file.exists()) null else runCatching { LiveReports.parse(file.readText()) }.getOrNull()

    /** When the kept answer was fetched (epoch ms), or 0. */
    fun fetchedAt(): Long = prefs.getLong(FETCHED_AT, 0L)

    /** Makes the next check due at [at] at the earliest, say after sending a report. */
    fun dueAt(at: Long, every: Long) {
        prefs.edit().putLong(FETCHED_AT, at - every).apply()
    }

    /** Downloads the answer from the file hosts; null if none answers. */
    suspend fun fetch(files: List<String>): LiveReports? = withContext(Dispatchers.IO) {
        val urls = files.map { Servers.url(it, FILE_NAME) }
        for (url in urls) {
            val text = try {
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (response.isSuccessful) response.body?.string() else null
                }
            } catch (e: IOException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            } ?: continue
            val parsed = runCatching { LiveReports.parse(text) }.getOrNull() ?: continue
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.parentFile, "$FILE_NAME.tmp")
                tmp.writeText(text)
                tmp.renameTo(file)
            }
            prefs.edit().putLong(FETCHED_AT, System.currentTimeMillis()).apply()
            return@withContext parsed
        }
        null
    }

    private companion object {
        const val PREFS = "reports"
        const val FETCHED_AT = "fetched_at"
        const val FILE_NAME = "reports.json"
    }
}
