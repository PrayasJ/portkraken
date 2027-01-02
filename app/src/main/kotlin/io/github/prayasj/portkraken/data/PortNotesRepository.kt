package io.github.prayasj.portkraken.data

import io.github.prayasj.portkraken.core.catalog.Fork
import io.github.prayasj.portkraken.core.catalog.PortNotes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * A fork's release notes, from the GitHub API. Asked for only when someone opens a version's
 * notes, and kept on disk: a copy younger than [MAX_AGE_MS] is used as it is, an older one only
 * when GitHub does not answer. Forks hosted elsewhere have none here; their release page does.
 */
class PortNotesRepository(
    private val cacheDir: File,
    private val client: OkHttpClient = Http.client,
    private val now: () -> Long = System::currentTimeMillis,
    private val api: String = "https://api.github.com",
) {
    suspend fun load(portId: String, fork: Fork): PortNotes? = withContext(Dispatchers.IO) {
        if (!fork.onGitHub) return@withContext null
        val cached = File(cacheDir, "${safe(fork.repo)}.json")
        fun kept(): PortNotes? = if (cached.exists()) parse(portId, fork.repo, cached.readText()) else null
        if (now() - cached.lastModified() < MAX_AGE_MS) kept()?.let { return@withContext it }
        val text = runCatching { download("$api/repos/${fork.repo}/releases?per_page=100") }.getOrNull()
        val parsed = text?.let { parse(portId, fork.repo, it) } ?: return@withContext kept()
        runCatching { cached.apply { parentFile?.mkdirs() }.writeText(text) }
        parsed
    }

    private fun parse(portId: String, repo: String, text: String): PortNotes? =
        runCatching { PortNotes.fromGitHub(portId, repo, text) }.getOrNull()

    private fun download(url: String): String {
        val request = Request.Builder().url(url).header("Accept", "application/vnd.github+json").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            return response.body?.string() ?: throw IOException("Empty response")
        }
    }

    private fun safe(id: String) = id.replace(Regex("[^A-Za-z0-9._-]"), "_")

    private companion object {
        const val MAX_AGE_MS = 60 * 60 * 1000L
    }
}
