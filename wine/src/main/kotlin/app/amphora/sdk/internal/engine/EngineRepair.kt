package app.amphora.sdk.internal.engine

import app.amphora.sdk.internal.io.sha256
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Corrects a mistake in the engine's display driver that froze games at random.
 *
 * Two threads of a game wait for messages from the screen: one for the next free picture, one for a picture to be
 * shown. `read_host_messages` in dlls/wineandroid.drv/vulkan.c tells the other thread about what it took with
 * `pthread_cond_broadcast` only, which doesn't reach a thread that sleeps in `ppoll`: that one then waits for a message
 * that is gone, for good. In the source the correction is `if (changed) surface_wake_locked( surface );`.
 *
 * Here the `ppoll` without an end gets one of 16.8 ms, after which its callers look again, as they do after every wait:
 * `mov x2, xzr` becomes `adr x2, <16 bytes in the file's constants that read {0 s, 16777216 ns}>`.
 */
internal object EngineRepair {
    private const val FILE = "lib/wine/aarch64-unix/wineandroid.so"
    private const val BEFORE = "76ae96cc31eb024eccf1bc7b11b05a5ca4618afb869a253ebe490db23157d69b"
    internal const val AFTER = "949662b67bd978d53aeaf6c0d5445b21b483267da6a345f7b28fc9d8511effa9"
    private const val AT = 0x17a94
    private val OLD = byteArrayOf(0xe2.toByte(), 0x03.toByte(), 0x1f.toByte(), 0xaa.toByte())
    private val NEW = byteArrayOf(0xc2.toByte(), 0xce.toByte(), 0xf4.toByte(), 0x10.toByte())

    /** Only the one file it was made for is changed; true when the engine in [runtime] has the correction after it. */
    suspend fun apply(runtime: File): Boolean = repair(File(runtime, FILE), BEFORE, AFTER)

    internal suspend fun repair(file: File, before: String, after: String): Boolean {
        if (!file.isFile) return false
        val now = sha256(file)
        if (now.equals(after, ignoreCase = true)) return true
        if (!now.equals(before, ignoreCase = true)) return false
        val bytes = file.readBytes()
        if (!OLD.indices.all { bytes[AT + it] == OLD[it] }) return false
        NEW.copyInto(bytes, AT)
        val next = File(file.path + ".new")
        // The engine is kept read-only: its folder is open only while the file changes places.
        val folder = file.absoluteFile.parentFile ?: return false
        val closed = !folder.canWrite()
        try {
            if (closed) folder.setWritable(true, true)
            next.writeBytes(bytes)
            next.setExecutable(true, true)
            next.setWritable(false, false)
            if (!sha256(next).equals(after, ignoreCase = true)) throw IOException("unexpected result")
            Files.move(next.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            next.delete()
            if (closed) folder.setWritable(false, false)
        }
        return true
    }
}
