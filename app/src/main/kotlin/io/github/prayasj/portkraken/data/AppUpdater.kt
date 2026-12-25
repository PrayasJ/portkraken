package io.github.prayasj.portkraken.data

import io.github.prayasj.portkraken.BuildConfig
import io.github.prayasj.portkraken.core.catalog.Fork
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.catalog.Release
import io.github.prayasj.portkraken.core.catalog.ReleaseAsset
import io.github.prayasj.portkraken.core.catalog.Requirements
import io.github.prayasj.portkraken.core.net.Servers
import io.github.prayasj.portkraken.core.update.AppRelease
import io.github.prayasj.portkraken.core.update.AppReleases
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Looks for a newer version of PortKraken: the version.json attached to the latest release of
 * its own repository. Debug builds are signed with another key, so they don't look.
 */
class AppUpdater(
    private val client: OkHttpClient = Http.client,
) {
    /** The newer release, or null when there is none or it cannot be checked. */
    suspend fun check(): AppRelease? = withContext(Dispatchers.IO) {
        runCatching {
            if (BuildConfig.DEBUG) return@runCatching null
            fetch(Servers.url(RELEASES, AppReleases.VERSION_FILE))?.let(AppReleases::parseVersionFile)
                ?.takeIf { AppReleases.isNewer(it.version, BuildConfig.VERSION_NAME) }
        }.getOrNull()
    }

    private fun fetch(url: String): String? {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .build()
        return client.newCall(request).execute().use { response ->
            if (response.isSuccessful) response.body?.string() else null
        }
    }

    companion object {
        const val UPDATE_ID = "recompa"

        /** The files of the latest release, whatever its number. */
        const val RELEASES = "https://github.com/PrayasJ/portkraken/releases/latest/download"

        /**
         * PortKraken described as a port, so the install manager can download, verify and
         * install the update with the same checks as any port. The installed app's
         * signature must match, which ApkCheck enforces.
         */
        fun asPort(release: AppRelease, packageName: String): Port {
            val name = release.apkUrl.substringAfterLast('/').ifEmpty { AppReleases.APK_NAME }
            val fork = Fork(
                repo = "PrayasJ/portkraken",
                assetPattern = AppReleases.APK_NAME,
                packageName = packageName,
                release = Release(
                    tag = release.tag,
                    name = release.tag,
                    asset = ReleaseAsset(name, release.apkUrl, release.size, release.sha256),
                ),
            )
            return Port(
                id = UPDATE_ID,
                name = "PortKraken",
                game = "PortKraken",
                originalPlatform = "other",
                type = "source-port",
                forks = listOf(fork),
                requirements = Requirements(abi = emptyList(), minSdk = 26),
            )
        }
    }
}
