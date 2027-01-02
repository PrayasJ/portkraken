package io.github.prayasj.portkraken.ui

import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.sources.FileSource
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.gog.GogAccount
import io.github.prayasj.portkraken.gog.GogException
import io.github.prayasj.portkraken.gog.GogLibraryWorker
import kotlinx.coroutines.launch

/** Accounts and sources > GOG: GOG's own login page in a web view, the account, refresh, sign out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GogSection(owned: Int) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val login by app.gog.login.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var showingLogin by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf<String?>(null) }
    val failed = stringResource(R.string.gog_err_failed)
    val unreachable = stringResource(R.string.gog_err_unreachable)
    val refreshed = stringResource(R.string.steam_library_updated)
    val signedOut = stringResource(R.string.gog_signed_out)

    note?.let { PageNote(it) }
    if (busy) SignInWait(stringResource(R.string.steam_finishing))
    val current = login
    if (current == null || current.expired) {
        if (current?.expired == true) PageWarn(stringResource(R.string.gog_expired))
        PageNote(stringResource(R.string.gog_help))
        PageButtons { PageButton(stringResource(R.string.gog_sign_in), { note = null; showingLogin = true }, Modifier.weight(1f), primary = true) }
    } else {
        val signOut = rememberSignOut("GOG") {
            app.gog.signOut()
            app.gogPlayed.signOut()
            app.sourceMatches.updateGog(emptyList(), emptySet())
            GogLibraryWorker.cancel(context)
            note = signedOut
        }
        val connected = connectedRow(pluralStringResource(R.plurals.set_games, owned, owned))
        val refresh = stringResource(R.string.steam_refresh)
        val playtime = playtimeRow(app.gogPlayed, storeName(FileSource.GOG))
        PageList(
            listOf(
                connected,
                {
                    PageRow(HugeIcons.Reload, refresh, onClick = {
                        scope.launch { note = runCatching { app.gog.refreshLibrary() }.fold({ refreshed }, { if (it is GogException && it.reason == GogException.Reason.UNREACHABLE) unreachable else failed }) }
                    })
                },
                playtime, signOut,
            ),
        )
    }
    if (showingLogin) {
        WebLoginDialog(
            url = GogAccount.LOGIN_URL,
            isEnd = app.gog::isLoginRedirect,
            onEnd = { url ->
                showingLogin = false
                busy = true
                scope.launch {
                    note = runCatching { app.gog.finishLogin(url) }.fold({ GogLibraryWorker.schedule(context); null }, { failed })
                    busy = false
                }
            },
            onDismiss = { showingLogin = false },
        )
    }
}

/** Whether [port]'s game is in the player's GOG library. */
@Composable
fun inGog(port: Port): Boolean {
    val context = LocalContext.current
    val sources by remember(context) { (context.applicationContext as PortKrakenApplication).sourceMatches.sources }.collectAsStateWithLifecycle()
    return port.id in sources["gog"].orEmpty()
}
