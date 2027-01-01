package app.amphora.sdk.internal.engine

import org.tukaani.xz.XZInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest

/** A library that comes with the app, packed, and is unpacked to load it. */
internal open class PackedLibrary(val VERSION: String, val ASSET: String, val SHA256: String, private val file: String) {
    /** The library in [folder], or null when there is none. */
    fun at(folder: File): File? = File(folder, "$VERSION/$file").takeIf(File::isFile)

    /** Unpacks [packed] into [folder] when it isn't there yet, and drops older ones. */
    @Throws(IOException::class)
    fun ready(folder: File, sha256: String = SHA256, packed: () -> InputStream) {
        if (at(folder) != null) return
        val place = File(folder, VERSION)
        place.mkdirs()
        val part = File(place, "$file.part")
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            packed().use { raw -> DigestInputStream(XZInputStream(raw), digest).use { input -> part.outputStream().use { input.copyTo(it, 1 shl 16) } } }
            if (digest.digest().joinToString("") { "%02x".format(it) } != sha256) throw IOException("not the library that was expected")
            if (!part.renameTo(File(place, file))) throw IOException("the library can't be put in place")
        } finally {
            part.delete()
        }
        folder.listFiles().orEmpty().filter { it.name != VERSION }.forEach { it.deleteRecursively() }
    }
}

/** A newer graphics driver (Mesa's Turnip) than the engine's own, built by `tools/turnip/build.sh`. */
internal object EngineDriver : PackedLibrary(
    "26.3.3", "amphora/turnip-26.3.3.so.xz", "e095a03f144dcd4c9a35a051d1d6ed21721c5ec59caad39362b1bfa0ba247541", "libvulkan_freedreno.so",
)

/** A Vulkan layer that unpacks PC textures on chips that can't read them, built by `tools/bcn/build.sh`. */
internal object TextureLayer : PackedLibrary(
    "68b7292", "amphora/bcn-68b7292.so.xz", "aae854a9f14e0bbf50cf2737932c277f579b59b1c961890d2f42d4ab5084cdac", "libbcn_layer.so",
)
