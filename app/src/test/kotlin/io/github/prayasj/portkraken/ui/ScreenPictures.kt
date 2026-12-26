package io.github.prayasj.portkraken.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.ViewModelProvider
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.captureScreenRoboImage
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.data.ThemeChoice
import io.github.prayasj.portkraken.sources.PcGame
import io.github.prayasj.portkraken.sources.WindowsGames
import io.github.prayasj.portkraken.steam.SteamLogin
import io.github.prayasj.portkraken.ui.theme.PortKrakenTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Android would have set WorkManager up before the app. */
class PicturesApplication : PortKrakenApplication() {
    override fun onCreate() {
        runCatching { androidx.work.WorkManager.initialize(this, androidx.work.Configuration.Builder().build()) }
        super.onCreate()
    }
}

/**
 * Pictures of the app's screens in several sizes, to look at while working on them. Only on request, as
 * it asks the real catalog: `SCREENS=/some/folder ./gradlew :app:testDebugUnitTest --tests '*ScreenPictures*'`,
 * with `SIZES` for some of the sizes only.
 */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = PicturesApplication::class)
class ScreenPictures(private val name: String, private val size: String) {
    @get:Rule(order = 0) val activity = object : org.junit.rules.ExternalResource() {
        override fun before() {
            val app = RuntimeEnvironment.getApplication()
            org.robolectric.Shadows.shadowOf(app.packageManager).addActivityIfNotPresent(android.content.ComponentName(app, ComponentActivity::class.java))
            if (folder != null) RuntimeEnvironment.setQualifiers(size)
            org.robolectric.util.ReflectionHelpers.setStaticField(android.os.Build::class.java, "SUPPORTED_ABIS", arrayOf("arm64-v8a"))
        }
    }
    @get:Rule(order = 1) val rule = createAndroidComposeRule<ComponentActivity>()
    private val folder = System.getenv("SCREENS")

    @Before fun asked() {
        assumeNotNull(folder)
        org.junit.Assume.assumeTrue(System.getenv("SIZES")?.split(',')?.contains(name) != false)
        rule.mainClock.autoAdvance = false
        // Several of the app's threads would load Robolectric's native parts at once, which ends in a crash.
        val dot = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
        dot.copyPixelsToBuffer(java.nio.ByteBuffer.allocateDirect(4))
    }

    @Suppress("UNCHECKED_CAST")
    private fun put(owner: Any, field: String, value: Any?) {
        (owner.javaClass.getDeclaredField(field).apply { isAccessible = true }.get(owner) as MutableStateFlow<Any?>).value = value
    }

    private fun wait(seconds: Int) = repeat(seconds * 5) {
        Thread.sleep(100)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        rule.mainClock.advanceTimeBy(200)
    }

    private fun tap(text: String, last: Boolean = false): Boolean {
        val found = rule.onAllNodes(hasText(text) or hasContentDescription(text), useUnmergedTree = false)
        if (found.fetchSemanticsNodes(atLeastOneRootRequired = false).isEmpty()) { println("SCREENS $name: no $text"); return false }
        val it = if (last) found[found.fetchSemanticsNodes().size - 1] else found.onFirst()
        runCatching { it.performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) }.onFailure { _ -> runCatching { it.performClick() } }
        wait(2)
        return true
    }

    @OptIn(ExperimentalRoborazziApi::class)
    private fun shot(what: String) {
        val options = RoborazziOptions(taskType = com.github.takahirom.roborazzi.RoborazziTaskType.Record)
        val dialogs = org.robolectric.shadows.ShadowDialog.getShownDialogs().filter { it.isShowing }
        // The picture of the whole screen leaves out a dialog over another one.
        if (dialogs.size > 1) {
            val view = dialogs.last().window!!.decorView
            val picture = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
            view.draw(android.graphics.Canvas(picture))
            File("$folder/$what-$name.png").outputStream().use { picture.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        else captureScreenRoboImage("$folder/$what-$name.png", options)
    }

    @Test fun screens() {
        val app = RuntimeEnvironment.getApplication() as PortKrakenApplication
        app.prefs.setTheme(if (name.endsWith("light")) ThemeChoice.LIGHT else ThemeChoice.DARK)
        put(app.steam, "_login", SteamLogin("player"))
        put(app.steam, "_library", GAMES.keys)
        put(app.pcLibrary, "_known", GAMES.map { (id, title) ->
            PcGame(FileSource.STEAM, "$id", title, listOf("https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/$id/library_600x900.jpg"))
        }.associateBy { it.key })
        downloading(app)
        val style = app.prefs.style.value
        rule.setContent {
            PortKrakenTheme(style, name.endsWith("light")) {
                ProvidePortrait { PortKrakenApp(ViewModelProvider(rule.activity)[CatalogViewModel::class.java], covered = false) }
            }
        }
        wait(12)
        shot("welcome")
        tap("Not now")
        // The catalog comes from the network, sooner or later.
        for (i in 1..20) if (rule.onAllNodes(hasContentDescription("Search")).fetchSemanticsNodes(false).isEmpty()) wait(1) else break
        wait(6)
        shot("library")
        val bar = rule.onAllNodesWithText("PC games").fetchSemanticsNodes(false).isNotEmpty()
        if (name.startsWith("site")) return site()
        if (tap("Search")) { shot("search"); back() }
        for (port in listOf("Ship of Harkinian", "2 Ship 2 Harkinian", "Alex Kidd in Miracle World 40", "CubeEvil4")) if (open(port)) {
            wait(6)
            shot("port")
            for (tab in listOf("Files you need", "On other devices")) if (tap(tab)) shot("port-" + tab.substringBefore(" ").lowercase())
            back()
            break
        }
        if (bar && tap("PC games")) {
            wait(10)
            shot("pc")
            if (tap("Filter and sort")) { wait(2); shot("pc-filter"); back() }
            if (open("Half-Life 2")) { wait(5); shot("pc-game"); back() }
        }
        if (rule.onAllNodesWithText("Settings").fetchSemanticsNodes(false).isEmpty() && rule.onAllNodes(hasContentDescription("Settings")).fetchSemanticsNodes(false).isEmpty()) back()
        if (tap("Downloads")) { shot("downloads"); back() }
        if (tap("Settings")) {
            wait(2)
            shot("settings")
            if (tap("Storage")) { wait(2); shot("storage"); back(); tap("Settings") }
            for ((label, what) in listOf("Steam" to "account-steam", "GOG" to "account-gog", "Epic Games" to "account-epic", "What's new" to "whatsnew")) if (tap(label, last = true)) {
                wait(1)
                shot(what)
                // The accounts go back to their list first.
                repeat(2) { if (org.robolectric.shadows.ShadowDialog.getShownDialogs().count { it.isShowing } > 1) back() }
            }
            scrollToEnd()
            shot("settings-end")
        }
    }

    /** A download on its way and one that waits, for the Downloads page. */
    private fun downloading(app: PortKrakenApplication) {
        val speeds = (0 until 60).map { i -> 11_000_000L + (4_000_000 * kotlin.math.sin(i / 4.0)).toLong() + (i % 5) * 700_000L }
        val pace = io.github.prayasj.portkraken.core.download.DownloadPace(speeds.last(), speeds.max(), 19_400_000, 2_340, speeds)
        fun item(id: Int, status: io.github.prayasj.portkraken.sources.GameDownloads.Status): Pair<String, io.github.prayasj.portkraken.sources.GameDownloads.Item> {
            val key = "windows/steam:$id"
            val file = io.github.prayasj.portkraken.core.download.PlannedFile("a.bin", 60_000_000_000, ref = "")
            val plan = io.github.prayasj.portkraken.core.download.DownloadPlan(key, "steam", GAMES.getValue(id), listOf(file))
            return key to io.github.prayasj.portkraken.sources.GameDownloads.Item(plan, io.github.prayasj.portkraken.sources.GameDownloads.Target.Dir("/none"), status)
        }
        put(app.gameDownloads, "_items", mapOf(
            item(620, io.github.prayasj.portkraken.sources.GameDownloads.Status.Running(14_600_000_000, 60_000_000_000, pace)),
            item(1145360, io.github.prayasj.portkraken.sources.GameDownloads.Status.Paused(4_100_000_000, 12_000_000_000)),
        ))
    }

    /** For the website: as on a device that runs everything, with every picture there. */
    private fun site() {
        fun settle(seconds: Int) = repeat(seconds) { Thread.sleep(800); wait(1) }
        val app = RuntimeEnvironment.getApplication() as PortKrakenApplication
        // Twice: the first time the pictures are still on their way.
        repeat(2) {
            settle(8)
            shot("library")
            tap("Search")
            rule.onAllNodes(androidx.compose.ui.test.hasSetTextAction()).onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString(PORT)) }
            settle(2)
            if (open(PORT)) { settle(10); shot("port"); back() }
            back()
            tap("PC games")
            settle(14)
            put(app.windowsGames, "_support", WindowsGames.Support.YES)
            wait(3)
            shot("pc")
            back()
        }
    }

    private fun open(title: String): Boolean {
        val found = rule.onAllNodes((hasText(title) or hasContentDescription(title)) and !androidx.compose.ui.test.hasSetTextAction())
        if (found.fetchSemanticsNodes(false).isEmpty()) return false
        found.onFirst().performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        wait(2)
        return true
    }

    /** The topmost window gets the Back key: a dialog, or the activity. */
    private fun back() {
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        if (dialog != null && dialog.isShowing) (dialog as? androidx.activity.ComponentDialog)?.onBackPressedDispatcher?.onBackPressed() ?: dialog.onBackPressed()
        else rule.activity.onBackPressedDispatcher.onBackPressed()
        wait(2)
    }

    private fun scrollToEnd() {
        val all = rule.onAllNodes(androidx.compose.ui.test.hasScrollAction())
        for (i in all.fetchSemanticsNodes(false).indices) runCatching {
            all[i].performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 20000f) }
        }
        wait(3)
    }

    companion object {
        /** The port whose page the website shows. */
        private const val PORT = "Dungeon Keeper"

        private val GAMES = mapOf(
            220 to "Half-Life 2", 400 to "Portal", 620 to "Portal 2", 413150 to "Stardew Valley", 504230 to "Celeste", 367520 to "Hollow Knight",
            1145360 to "Hades", 105600 to "Terraria", 292030 to "The Witcher 3: Wild Hunt", 1172470 to "Apex Legends", 22370 to "Fallout 3", 646570 to "Slay the Spire",
            26800 to "Braid", 268910 to "Cuphead", 588650 to "Dead Cells", 632470 to "Disco Elysium", 48000 to "LIMBO", 753640 to "Outer Wilds", 489830 to "Skyrim",
        )

        @JvmStatic @ParameterizedRobolectricTestRunner.Parameters(name = "{0}")
        fun sizes() = listOf(
            arrayOf("phone", "w393dp-h852dp-port-420dpi"), arrayOf("small", "w340dp-h680dp-port-320dpi"), arrayOf("land", "w852dp-h393dp-land-420dpi"),
            arrayOf("tablet", "w1152dp-h720dp-land-320dpi"), arrayOf("tabletport", "w720dp-h1152dp-port-320dpi"), arrayOf("long", "w393dp-h2300dp-port-240dpi"), arrayOf("long-light", "w393dp-h2300dp-port-240dpi"), arrayOf("site-light", "w1152dp-h711dp-land-222dpi"), arrayOf("site", "w1152dp-h711dp-land-222dpi"), arrayOf("tablong", "w1152dp-h2000dp-port-160dpi"),
        )
    }
}
