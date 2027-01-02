package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.update.AppReleases
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppReleaseTest {
    @Test
    fun parsesTheVersionFile() {
        val body = """
            {"version": "0.4.3", "apk_url": "https://files.example/portkraken-0.4.3.apk",
             "size": 42, "sha256": "${"A".repeat(64)}", "notes": "ignored"}
        """
        val release = assertNotNull(AppReleases.parseVersionFile(body))
        assertEquals("0.4.3", release.version)
        assertEquals("v0.4.3", release.tag)
        assertEquals("https://files.example/portkraken-0.4.3.apk", release.apkUrl)
        assertEquals(42L, release.size)
        assertEquals("a".repeat(64), release.sha256)
    }

    @Test
    fun versionFileWithoutAUsableApkOrHashIsHandled() {
        assertNull(AppReleases.parseVersionFile("""{"version": "0.4.3", "apk_url": "http://x/recompa.apk"}"""))
        assertNull(AppReleases.parseVersionFile("""{"version": " ", "apk_url": "https://x/recompa.apk"}"""))
        val noHash = assertNotNull(AppReleases.parseVersionFile("""{"version": "v0.4.3", "apk_url": "https://x/a.apk", "sha256": "nope"}"""))
        assertEquals("0.4.3", noHash.version)
        assertNull(noHash.sha256)
    }

    @Test
    fun comparesVersionsNumerically() {
        assertTrue(AppReleases.isNewer("0.10.0", "0.9.2"))
        assertTrue(AppReleases.isNewer("v1.0", "0.9.9"))
        assertFalse(AppReleases.isNewer("0.2.0", "0.2.0"))
        assertFalse(AppReleases.isNewer("0.2.0", "0.3.0-nightly.5"))
        assertTrue(AppReleases.isNewer("0.2.1", "0.2"))
    }
}
