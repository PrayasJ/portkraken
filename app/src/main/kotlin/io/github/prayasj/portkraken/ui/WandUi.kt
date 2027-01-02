package io.github.prayasj.portkraken.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.wand.WandAnswers
import io.github.prayasj.portkraken.core.wand.WandAnswers.Refusal
import io.github.prayasj.portkraken.wand.Google
import io.github.prayasj.portkraken.wand.WandException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONTokener

private enum class WandStep { TYPING, CHECKING, SENDING }

/** Accounts and sources > Wand: the player's own Wand account, signed in to with its name and password. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WandSection() {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val login by app.wand.login.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    val links = LocalUriHandler.current
    var name by remember { mutableStateOf("") }
    // Only while this is on the screen: never kept over a turn of the device.
    var password by remember { mutableStateOf("") }
    var step by remember { mutableStateOf(WandStep.TYPING) }
    var wrong by remember { mutableStateOf<Int?>(null) }

    val current = login
    if (current != null && !current.expired) {
        PageNote(stringResource(R.string.wand_connected))
        val connected = stringResource(R.string.sources_connected_as, current.name)
        val signOut = stringResource(R.string.steam_sign_out)
        PageList(
            listOf(
                { PageRow(HugeIcons.Account, connected) },
                { PageRow(HugeIcons.Logout, signOut, onClick = { app.wand.signOut(); app.wandTrainers.forget() }) },
            ),
        )
        return
    }
    if (current != null) PageWarn(stringResource(R.string.wand_expired))
    PageNote(stringResource(R.string.wand_privacy))

    val google by app.wand.google.collectAsStateWithLifecycle()
    if (google == Google.Waiting || google == Google.Sending) {
        KrakenBusy(stringResource(if (google == Google.Waiting) R.string.wand_google_waiting else R.string.wand_signing_in))
        if (google == Google.Waiting) PageButtons { PageButton(stringResource(R.string.cancel), { app.wand.forgetGoogle() }, Modifier.weight(1f)) }
        return
    }
    if (google == Google.Checking) {
        PageNote(stringResource(R.string.wand_checking))
        HumanCheck { token -> app.wand.checked(token) }
        PageButtons { PageButton(stringResource(R.string.cancel), { app.wand.forgetGoogle() }, Modifier.weight(1f)) }
        return
    }
    fun withGoogle() {
        wrong = null
        // Not in a page of ours: Google only signs in where the player can see that it is Google.
        val page = Intent(Intent.ACTION_VIEW, app.wand.askGoogle().toUri()).addCategory(Intent.CATEGORY_BROWSABLE)
        if (runCatching { context.startActivity(page) }.isFailure) app.wand.forgetGoogle(Refusal.FAILED)
    }

    val typing = step == WandStep.TYPING
    val ready = typing && name.isNotBlank() && password.isNotEmpty()
    fun start() {
        if (!ready) return
        focus.clearFocus()
        wrong = null
        app.wand.forgetGoogle()
        step = WandStep.CHECKING
    }
    PageField(
        name, { name = it }, stringResource(R.string.wand_name), enabled = typing,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, autoCorrectEnabled = false),
    )
    PageField(
        password, { password = it }, stringResource(R.string.wand_password), enabled = typing,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Go, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onGo = { start() }),
    )
    val told = wrong ?: (google as? Google.Failed)?.let {
        when (it.reason) {
            Refusal.UNREACHABLE -> R.string.wand_err_unreachable
            Refusal.CHECK -> R.string.wand_err_google
            Refusal.NOT_US -> R.string.wand_err_not_us
            else -> R.string.wand_err_failed
        }
    }
    told?.let { PageWarn(stringResource(it)) }

    when (step) {
        WandStep.TYPING -> PageButtons {
            PageButton(stringResource(R.string.wand_sign_in), { start() }, Modifier.weight(1f), primary = true, enabled = ready)
            PageButton(stringResource(R.string.wand_google), { withGoogle() }, Modifier.weight(1f), icon = HugeIcons.Google)
            PageButton(stringResource(R.string.wand_create), { runCatching { links.openUri("https://www.wemod.com") } }, Modifier.weight(1f))
        }
        WandStep.CHECKING -> {
            PageNote(stringResource(R.string.wand_checking))
            HumanCheck { token ->
                if (token.isEmpty()) {
                    wrong = R.string.wand_err_check
                    step = WandStep.TYPING
                } else {
                    step = WandStep.SENDING
                    scope.launch {
                        try {
                            app.wand.signIn(name.trim(), password, token)
                            name = ""
                            password = ""
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            wrong = when ((e as? WandException)?.reason) {
                                Refusal.WRONG -> R.string.wand_err_wrong
                                Refusal.CHECK -> R.string.wand_err_check
                                Refusal.NOT_US -> R.string.wand_err_not_us
                                Refusal.UNREACHABLE -> R.string.wand_err_unreachable
                                else -> R.string.wand_err_failed
                            }
                        }
                        step = WandStep.TYPING
                    }
                }
            }
            PageButtons { PageButton(stringResource(R.string.cancel), { step = WandStep.TYPING }, Modifier.weight(1f)) }
        }
        WandStep.SENDING -> KrakenBusy(stringResource(R.string.wand_signing_in))
    }
}

/**
 * Wand's own page that asks whether a person is signing in. It tells the page around it, which is this small one:
 * what it said is read from there, so the page gets no way into the app. [onToken] gets its token, or nothing when it failed.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun HumanCheck(onToken: (String) -> Unit) {
    val told by rememberUpdatedState(onToken)
    var page by remember { mutableStateOf<WebView?>(null) }
    LaunchedEffect(page) {
        val view = page ?: return@LaunchedEffect
        repeat(CHECK_SECONDS * 4) {
            delay(250)
            var said: String? = null
            view.evaluateJavascript("window.said || ''") { result ->
                said = runCatching { JSONTokener(result).nextValue() as? String }.getOrNull()
                WandAnswers.check(said)?.let { token -> if (page != null) { page = null; told(token) } }
            }
        }
        page = null
        told("")
    }
    DisposableEffect(Unit) {
        onDispose {
            page = null
            CookieManager.getInstance().removeAllCookies(null)
            WebStorage.getInstance().deleteAllData()
        }
    }
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                webViewClient = object : WebViewClient() {
                    // It stays on this page.
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = request.isForMainFrame
                }
                // Wand's page answers to a file only, and Chrome tells files apart unless this is on. No other file is opened here.
                @Suppress("DEPRECATION")
                settings.allowFileAccessFromFileURLs = true
                loadUrl("file:///android_asset/wand/check.html")
                page = this
            }
        },
        onRelease = { it.destroy() },
        modifier = Modifier.widthIn(max = 340.dp).fillMaxWidth().height(84.dp),
    )
}

private const val CHECK_SECONDS = 120
