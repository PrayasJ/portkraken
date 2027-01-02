package io.github.prayasj.portkraken.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.amazon.AmazonException
import io.github.prayasj.portkraken.core.amazon.AmazonAnswers
import io.github.prayasj.portkraken.core.amazon.AmazonSignIn
import kotlinx.coroutines.launch

/** Accounts and sources > Amazon Games: Amazon's own sign-in page in a web view, refresh, sign out. */
@Composable
fun AmazonSection() {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val login by app.amazon.login.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var signIn by remember { mutableStateOf<AmazonSignIn?>(null) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.amazon_err_failed)
    val unreachable = stringResource(R.string.amazon_err_unreachable)
    val refreshed = stringResource(R.string.steam_library_updated)
    val signedOut = stringResource(R.string.amazon_signed_out)
    fun told(e: Throwable) = if (e is AmazonException && e.reason == AmazonException.Reason.UNREACHABLE) unreachable else failed

    note?.let { PageNote(it) }
    if (busy) SignInWait(stringResource(R.string.steam_finishing))
    val current = login
    if (current == null || current.expired) {
        if (current?.expired == true) PageWarn(stringResource(R.string.amazon_expired))
        PageNote(stringResource(R.string.amazon_help))
        PageButtons { PageButton(stringResource(R.string.amazon_sign_in), { note = null; signIn = AmazonSignIn.new() }, Modifier.weight(1f), primary = true) }
    } else {
        val signOut = rememberSignOut("Amazon") { scope.launch { app.amazon.signOut(); note = signedOut } }
        val refresh = stringResource(R.string.steam_refresh)
        PageList(
            listOf(
                {
                    PageRow(HugeIcons.Reload, refresh, onClick = {
                        scope.launch { note = runCatching { app.amazon.refreshLibrary() }.fold({ refreshed }, ::told) }
                    })
                },
                signOut,
            ),
        )
    }
    signIn?.let { mine ->
        WebLoginDialog(
            url = mine.url(),
            isEnd = { AmazonAnswers.code(it) != null },
            onEnd = { url ->
                signIn = null
                busy = true
                scope.launch {
                    note = runCatching { app.amazon.finishLogin(mine, url) }.fold({ null }, ::told)
                    busy = false
                }
            },
            onDismiss = { signIn = null },
        )
    }
}
