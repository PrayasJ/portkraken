package app.amphora.sdk.pad

import android.content.Context
import android.os.FileObserver
import android.view.InputDevice
import app.amphora.sdk.internal.AmphoraJson
import app.amphora.sdk.internal.AmphoraLog
import app.amphora.sdk.internal.io.writeTextAtomically
import app.amphora.sdk.internal.session.SessionGamepad
import kotlinx.serialization.Serializable
import java.io.Closeable
import java.io.File
import java.io.IOException

/**
 * What is remembered of the controllers: their order, and which have A and B the other way round.
 * A file and not preferences, as the app and a running game are two processes and both change it.
 */
@Serializable
public data class PadBook(
    val order: List<String> = emptyList(), val swapped: Set<String> = emptySet(),
    /** Whether controllers shake when a game asks them to. */
    val vibrate: Boolean = true,
) {
    /** Sorts controllers by their [key]: known ones first, in their order, then the others as they came. */
    public fun <T> sort(pads: List<T>, key: (T) -> String): List<T> =
        pads.sortedBy { order.indexOf(key(it)).let { n -> if (n < 0) Int.MAX_VALUE else n } }

    /** With [keys] first in this order. Those not connected now keep their place after them. */
    public fun ordered(keys: List<String>): PadBook = copy(order = (keys + order).distinct().take(KEEP))

    public fun swap(key: String, on: Boolean): PadBook = copy(swapped = if (on) swapped + key else swapped - key)

    public companion object {
        private const val KEEP = 32

        private fun file(context: Context) = File(context.filesDir, "controllers.json")

        public fun read(context: Context): PadBook = try {
            file(context).takeIf(File::isFile)?.let { AmphoraJson.decodeFromString(serializer(), it.readText()) } ?: PadBook()
        } catch (e: IOException) {
            AmphoraLog.w("controllers not read", e)
            PadBook()
        } catch (e: IllegalArgumentException) {
            AmphoraLog.w("controllers not read", e)
            PadBook()
        }

        public fun write(context: Context, book: PadBook) {
            try {
                writeTextAtomically(file(context), AmphoraJson.encodeToString(serializer(), book))
            } catch (e: IOException) {
                AmphoraLog.w("controllers not saved", e)
            }
        }

        /** Calls [changed], on a thread of its own, each time the book is written, by this process or the other. */
        internal fun watch(context: Context, changed: () -> Unit): Closeable {
            val name = file(context).name
            val observer = object : FileObserver(context.filesDir, MOVED_TO or CLOSE_WRITE) {
                override fun onEvent(event: Int, path: String?) {
                    if (path == name) changed()
                }
            }
            observer.startWatching()
            return Closeable { observer.stopWatching() }
        }

        /** The controllers connected now, in their order: the first is player 1. */
        public fun connected(context: Context): List<InputDevice> {
            val pads = InputDevice.getDeviceIds().toList().mapNotNull(InputDevice::getDevice).filter { !it.isVirtual && SessionGamepad.isPhysicalGamepad(it) }
            return read(context).sort(pads) { it.descriptor }
        }
    }
}
