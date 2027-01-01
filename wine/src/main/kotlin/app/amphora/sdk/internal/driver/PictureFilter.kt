package app.amphora.sdk.internal.driver

import android.os.Build
import androidx.annotation.Keep
import app.amphora.sdk.internal.AmphoraLog
import java.io.File
import java.io.IOException

/** What is done with a game's finished pictures before the screen shows them. */
internal data class PictureChoice(
    /** A picture smaller than the screen is enlarged with Snapdragon Game Super Resolution. */
    val sharp: Boolean = false,
    /** Pictures are shown evenly spaced, at the fastest rate the game holds. */
    val steady: Boolean = false,
    /** The graphics driver makes up one more between every two. Always steady. */
    val generate: Boolean = false,
) {
    fun write(): String = "sharp=$sharp steady=$steady generate=$generate"
}

/** The library that comes between the engine and Android's compositor (`cpp/picture.c`). */
@Keep
internal object PictureFilter {
    /** Whether pictures pass through here. Without, games show as they always did. */
    @Volatile var ready: Boolean = false
        private set

    /** Before [WineDriver.load] loads `wineandroid.so`, which looks up Android's functions right then. */
    fun attach(library: File) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || ready) return
        ready = try {
            System.loadLibrary("portkraken_picture")
            hook(library.path)
        } catch (e: UnsatisfiedLinkError) {
            AmphoraLog.w("no picture filter", e)
            false
        }
    }

    /** Counts at once, also while a game runs. [width] and [height] are the screen's, [refreshRate] the one it is at; [most] limits the pictures a second, 0 for no limit. */
    fun set(choice: PictureChoice, width: Int, height: Int, refreshRate: Float, most: Int = 0) {
        if (ready) configure(choice.sharp, choice.steady, choice.generate, width, height, refreshRate, most)
    }

    val generates: Boolean get() = ready && canGenerate()

    /** Pictures made up so far. */
    val madeUp: Int get() = if (ready) made() else 0

    /** Notes a choice made while the game runs, for the app to take over. */
    fun note(file: File, choice: PictureChoice) {
        try {
            file.parentFile?.mkdirs()
            file.writeText(choice.write())
        } catch (e: IOException) {
            AmphoraLog.w("choice not noted", e)
        }
    }

    private external fun hook(path: String): Boolean

    private external fun configure(sharp: Boolean, steady: Boolean, generate: Boolean, width: Int, height: Int, hz: Float, most: Int)

    private external fun canGenerate(): Boolean

    private external fun made(): Int

    external fun held(): Int
}
