package app.amphora.sdk.internal.engine

import org.tukaani.xz.XZInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest

/** A newer graphics driver (Mesa's Turnip) than the engine's own. It comes with the app, built by `tools/turnip.sh`. */
internal object EngineDriver {
    const val VERSION: String = "26.3.3"
    const val ASSET: String = "amphora/turnip-$VERSION.so.xz"
    const val SHA256: String = "e095a03f144dcd4c9a35a051d1d6ed21721c5ec59caad39362b1bfa0ba247541"
    private const val FILE = "libvulkan_freedreno.so"

    /** The driver in [folder], or null when there is none and the engine's own is used. */
    fun at(folder: File): File? = File(folder, "$VERSION/$FILE").takeIf(File::isFile)

    /** Unpacks [packed] into [folder] when it isn't there yet, and drops older ones. */
    @Throws(IOException::class)
    fun ready(folder: File, sha256: String = SHA256, packed: () -> InputStream) {
        if (at(folder) != null) return
        val place = File(folder, VERSION)
        place.mkdirs()
        val part = File(place, "$FILE.part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            packed().use { raw -> DigestInputStream(XZInputStream(raw), digest).use { input -> part.outputStream().use { input.copyTo(it, 1 shl 16) } } }
            if (digest.digest().joinToString("") { "%02x".format(it) } != sha256) throw IOException("not the driver that was expected")
            if (!part.renameTo(File(place, FILE))) throw IOException("the driver can't be put in place")
        } finally {
            part.delete()
        }
        folder.listFiles().orEmpty().filter { it.name != VERSION }.forEach { it.deleteRecursively() }
    }
}
