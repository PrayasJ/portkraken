package io.github.prayasj.portkraken

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.data.AppLanguage
import io.github.prayasj.portkraken.data.AppStyle
import io.github.prayasj.portkraken.data.ThemeChoice
import io.github.prayasj.portkraken.ui.DeepLinks
import io.github.prayasj.portkraken.ui.ProvidePortrait
import io.github.prayasj.portkraken.ui.PortKrakenApp
import io.github.prayasj.portkraken.ui.Splash
import io.github.prayasj.portkraken.ui.theme.PortKrakenTheme

class MainActivity : ComponentActivity() {
    private val secondScreen get() = (application as PortKrakenApplication).secondScreen

    /** The opening animation is on screen. */
    private var splash by mutableStateOf(false)

    // Any button skips the opening, and does nothing else. (Lint takes this for androidx's own
    // method, but it is Activity's, open to every app.)
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (!splash || event.isSystem && event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP) splash = false
        return true
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguage.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dark until the theme is read below; only the Console look can be light.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val prefs = (application as PortKrakenApplication).prefs
        if (BuildConfig.DEBUG) intent?.getStringExtra("hub_style")?.let { prefs.setStyle(AppStyle.fromId(it)) }
        if (savedInstanceState == null) {
            follow(intent)
            backToGame(intent)
        }
        // The opening plays when the app starts afresh, not on a turn, a new language or a link to a game.
        splash = savedInstanceState == null && !opened && intent?.data == null
        opened = true
        setContent {
            // Frontend mode hides the system bars; a swipe from the edge shows them for a moment.
            val frontend by prefs.frontendMode.collectAsStateWithLifecycle()
            LaunchedEffect(frontend) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                if (frontend) {
                    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    controller.hide(WindowInsetsCompat.Type.systemBars())
                } else {
                    controller.show(WindowInsetsCompat.Type.systemBars())
                }
            }
            val style by prefs.style.collectAsStateWithLifecycle()
            val theme by prefs.theme.collectAsStateWithLifecycle()
            val light = style == AppStyle.CONSOLE && (theme == ThemeChoice.LIGHT || theme == ThemeChoice.SYSTEM && !isSystemInDarkTheme())
            LaunchedEffect(light) {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = light
                controller.isAppearanceLightNavigationBars = light
            }
            PortKrakenTheme(style, light) {
                ProvidePortrait {
                    PortKrakenApp(covered = splash)
                    if (splash) Splash { splash = false }
                }
            }
        }
    }

    // singleTask: a link opened while PortKraken runs arrives here.
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (BuildConfig.DEBUG) intent.getStringExtra("hub_style")?.let { (application as PortKrakenApplication).prefs.setStyle(AppStyle.fromId(it)) }
        follow(intent)
        backToGame(intent)
    }

    /** Opening PortKraken from its icon while a PC game runs goes back to the game: Android drops its screen on the way here. */
    private fun backToGame(intent: Intent?) {
        if (intent?.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            (application as PortKrakenApplication).windowsGames.backToGame()
        }
    }

    private fun follow(intent: Intent?) {
        DeepLinks.handle(intent)
        if (intent?.action == Intent.ACTION_VIEW) intent.dataString?.let { (application as PortKrakenApplication).wand.returned(it) }
    }

    // The second screen follows the library: up while it is on screen, closed when a port runs.
    override fun onStart() {
        super.onStart()
        secondScreen.attach(this)
        // Games installed or removed in GameNative meanwhile (at most every 30 s).
        (application as PortKrakenApplication).localFolder.rescan()
    }

    override fun onStop() {
        super.onStop()
        secondScreen.detach(this)
    }

    /** PortKraken was moved to the other screen: the second screen swaps places. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        secondScreen.update()
    }

    // Any input wakes the second screen from its slideshow: buttons and touch here, sticks below.
    override fun onUserInteraction() {
        super.onUserInteraction()
        secondScreen.onInput()
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        secondScreen.onInput()
        return super.dispatchGenericMotionEvent(event)
    }

    private companion object {
        /** Whether this process already opened the app once. */
        var opened = false
    }
}
