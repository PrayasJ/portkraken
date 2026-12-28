package app.amphora.sdk.internal.engine

import app.amphora.sdk.internal.io.sha256
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Corrects mistakes in the engine's display driver, wineandroid.so. Only the one file it was made for is changed.
 *
 * Games froze at random: two threads of a game wait for messages from the screen, one for the next free picture, one
 * for a picture to be shown. `read_host_messages` in dlls/wineandroid.drv/vulkan.c tells the other thread about what it
 * took with `pthread_cond_broadcast` only, which doesn't reach a thread that sleeps in `ppoll`: that one then waits for
 * a message that is gone, for good. In the source the correction is `if (changed) surface_wake_locked( surface );`.
 * Here the `ppoll` without an end gets one of 16.8 ms, after which its callers look again, as they do after every wait:
 * `mov x2, xzr` becomes `adr x2, <16 bytes in the file's constants that read {0 s, 16777216 ns}>`.
 *
 * Shift, Ctrl, Alt and the punctuation keys did nothing in many games: `vkey_to_scancode` in
 * dlls/wineandroid.drv/keyboard.c has a value too many before VK_LSHIFT, so every key from there on has the scan code
 * of the one before it. They move back to their places, and keys that had none get theirs.
 *
 * Letters and digits did nothing in games made with Unreal Engine, which asks MapVirtualKey what character a key types:
 * `ANDROID_MapVirtualKeyEx` in the same file looks for MAPVK_VK_TO_CHAR only among the names of the other keys. When
 * the key isn't there it now goes on to [LETTERS], which takes the place of a message about a kind of question no
 * program asks.
 */
internal object EngineRepair {
    private const val FILE = "lib/wine/aarch64-unix/wineandroid.so"

    /** As it is downloaded, and with only the first correction. */
    private val BEFORE = setOf(
        "76ae96cc31eb024eccf1bc7b11b05a5ca4618afb869a253ebe490db23157d69b",
        "949662b67bd978d53aeaf6c0d5445b21b483267da6a345f7b28fc9d8511effa9",
    )
    internal const val AFTER = "8481b3e192c0e791fd0b969993f6cb749fa74febbc2e9d0408155ca3edb37d40"

    private const val WAIT = 0x17a94
    private val WAIT_OLD = byteArrayOf(0xe2.toByte(), 0x03.toByte(), 0x1f.toByte(), 0xaa.toByte())
    private val WAIT_NEW = byteArrayOf(0xc2.toByte(), 0xce.toByte(), 0xf4.toByte(), 0x10.toByte())

    private const val NOT_THERE = 0x101bc
    private val NOT_THERE_OLD = instructions(0x1400003a)
    private val NOT_THERE_NEW = instructions(0x14000026) // b LETTERS + 4
    private const val LETTERS_AT = 0x10250
    private val LETTERS_OLD = instructions(0x900000a8, 0x39720108)
    private val LETTERS = instructions(
        0x14000015, // b <answer 0>, for the kind of question nobody asks
        0x5100c288, 0x7100291f, 0x54000083, // w8 = key - '0'; below 10: the key itself
        0x51010688, 0x7100691f, 0x540001e2, // w8 = key - 'A'; not below 26: b <answer 0>
        0x2a1403f5, 0x14000017, // answer = key; b <answer>
    )

    private fun instructions(vararg words: Long) = ByteArray(words.size * 4) { (words[it / 4] shr (it % 4 * 8)).toByte() }

    /** `keycode_to_vkey`, 4 bytes for each of Android's keys, and `vkey_to_scancode`, 2 for each of Windows'. */
    private const val KEYS = 0x5550
    private const val SCANS = 0x58c0
    private const val LEFT_SHIFT = 0xa0

    /** Android's Menu, Print Screen, Pause and the number pad's Enter, which Windows has too. */
    private val UNKNOWN = mapOf(82 to 0x5d, 120 to 0x2c, 121 to 0x13, 160 to 0x0d)

    /** Pause, Print Screen, both Windows keys, Menu, the number pad's division, Num Lock and Scroll Lock. */
    private val MISSING = mapOf(
        0x13 to 0x45, 0x2c to 0x137, 0x5b to 0x15b, 0x5c to 0x15c, 0x5d to 0x15d, 0x6f to 0x135, 0x90 to 0x145, 0x91 to 0x46,
    )

    /** True when the engine in [runtime] has the corrections after it. */
    suspend fun apply(runtime: File): Boolean = repair(File(runtime, FILE), BEFORE, AFTER)

    /** [bytes] with the corrections, or false when they aren't what is expected. */
    internal fun correct(bytes: ByteArray): Boolean {
        if (bytes.size < WAIT + WAIT_NEW.size) return false
        fun at(place: Int, wanted: ByteArray) = wanted.indices.all { bytes[place + it] == wanted[it] }
        if (!at(WAIT, WAIT_OLD) && !at(WAIT, WAIT_NEW)) return false
        if (!at(NOT_THERE, NOT_THERE_OLD) || !at(LETTERS_AT, LETTERS_OLD)) return false
        // Left Shift has none, and the key after it has Left Shift's.
        if (!at(SCANS + LEFT_SHIFT * 2, byteArrayOf(0, 0, 0x2a, 0))) return false
        WAIT_NEW.copyInto(bytes, WAIT)
        NOT_THERE_NEW.copyInto(bytes, NOT_THERE)
        LETTERS.copyInto(bytes, LETTERS_AT)
        bytes.copyInto(bytes, SCANS + LEFT_SHIFT * 2, SCANS + LEFT_SHIFT * 2 + 2, SCANS + 0x100 * 2)
        fun scan(vkey: Int, code: Int) {
            bytes[SCANS + vkey * 2] = code.toByte()
            bytes[SCANS + vkey * 2 + 1] = (code shr 8).toByte()
        }
        scan(0xff, 0)
        MISSING.forEach { (vkey, code) -> scan(vkey, code) }
        UNKNOWN.forEach { (key, vkey) -> bytes[KEYS + key * 4] = vkey.toByte() }
        return true
    }

    internal suspend fun repair(file: File, before: Set<String>, after: String): Boolean {
        if (!file.isFile) return false
        val now = sha256(file)
        if (now.equals(after, ignoreCase = true)) return true
        if (now.lowercase() !in before) return false
        val bytes = file.readBytes()
        if (!correct(bytes)) return false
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
