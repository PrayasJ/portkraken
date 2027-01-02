package io.github.prayasj.portkraken.ui

import androidx.compose.ui.res.pluralStringResource
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.catalog.Asset
import io.github.prayasj.portkraken.core.catalog.DeliveryMode
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.sources.GameDownloads
import io.github.prayasj.portkraken.steam.SteamConnect
import io.github.prayasj.portkraken.steam.SteamDownloads
import io.github.prayasj.portkraken.steam.SteamException
import io.github.prayasj.portkraken.steam.SteamTrail
import kotlinx.coroutines.launch
import java.util.Locale

/** Accounts and sources > Steam: sign in by QR (or name and password), see the account, refresh, sign out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SteamSection(owned: Int, family: Int) {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val login by app.steam.login.collectAsStateWithLifecycle()
    val connect = app.steamConnect
    val step by connect.step.collectAsStateWithLifecycle()
    val problem by connect.problem.collectAsStateWithLifecycle()
    val detail by connect.detail.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    val steamHere = remember(step) { SteamApp.here(context) }
    // Steam's app takes a code only from its camera, never from this device. Here a password and its approval do it.
    fun start() { note = null; if (steamHere) connect.showCredentials() else connect.startQr() }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    problem?.let { PageWarn(steamProblem(it)) }
    // What exactly failed, small, so a screenshot of a report says why.
    if (problem != null) detail?.let {
        // HTTPS turned down because the device's date is wrong: say so, it's the player's fix.
        if (SteamTrail.CLOCK in it) PageWarn(stringResource(R.string.steam_err_clock))
        Text(stringResource(R.string.steam_err_detail, it), style = MaterialTheme.typography.labelSmall)
    }
    note?.let { PageNote(it) }

    val current = login
    if (current != null && step !is SteamConnect.Step.Qr && step !is SteamConnect.Step.Credentials && step !is SteamConnect.Step.Code) {
        if (current.expired) PageWarn(stringResource(R.string.steam_expired))
        val refreshed = stringResource(R.string.steam_library_updated)
        val failed = stringResource(R.string.steam_err_unreachable)
        val expired = stringResource(R.string.steam_expired)
        val limited = stringResource(R.string.steam_err_limit)
        val other = stringResource(R.string.steam_err_failed)
        val detailFmt = stringResource(R.string.steam_err_detail, "%s")
        val signedOut = stringResource(R.string.steam_signed_out)
        val signOut = rememberSignOut("Steam") {
            scope.launch {
                app.steam.signOut()
                app.sourceMatches.updateSteam(emptyList(), emptySet())
                io.github.prayasj.portkraken.steam.SteamLibraryWorker.cancel(context)
                note = signedOut
            }
        }
        val connected = connectedRow(if (current.expired) null else pluralStringResource(R.plurals.set_games, owned, owned))
        val refresh = stringResource(R.string.steam_refresh)
        val reconnect = stringResource(R.string.steam_reconnect)
        val tells by app.steam.tellsPlaying.collectAsStateWithLifecycle()
        val playtime = stringResource(R.string.steam_playtime)
        val playtimeHelp = stringResource(R.string.steam_playtime_help)
        PageList(
            buildList {
                if (current.expired) {
                    add { PageRow(HugeIcons.QrCode, reconnect, onClick = { start() }) }
                } else {
                    add(connected)
                    add {
                        PageRow(HugeIcons.Reload, refresh, onClick = {
                            scope.launch {
                                note = runCatching { app.steam.refreshLibrary() }.fold({ refreshed }, {
                                    val reason = (it as? SteamException)?.reason
                                    when (reason) {
                                        SteamException.Reason.UNREACHABLE -> failed
                                        SteamException.Reason.SIGNED_OUT -> expired
                                        SteamException.Reason.RATE_LIMITED -> limited
                                        else -> other
                                    } + ((it as? SteamException)?.message ?: it.javaClass.simpleName).let { d -> "\n" + detailFmt.format(d) }
                                })
                            }
                        })
                    }
                }
                add { PageSwitchRow(HugeIcons.Gift, playtime, playtimeHelp, tells) { app.steam.setTellsPlaying(it) } }
                add(signOut)
            },
        )
        if (family > 0) {
            PageHeading(stringResource(R.string.acct_family))
            val title = stringResource(R.string.acct_family_games)
            val help = pluralStringResource(R.plurals.acct_family_help, family, family)
            PageList(listOf { PageRow(HugeIcons.Users, title, help) })
        }
        return
    }

    when (val s = step) {
        SteamConnect.Step.Idle, is SteamConnect.Step.Done -> {
            PageForm {
            PageNote(stringResource(R.string.steam_help))
            PageButtons {
                if (steamHere) {
                    PageButton(stringResource(R.string.steam_sign_in_password), { start() }, Modifier.weight(1f), primary = true)
                    PageButton(stringResource(R.string.steam_sign_in_qr), { connect.startQr() }, Modifier.weight(1f))
                } else {
                    PageButton(stringResource(R.string.steam_sign_in_qr), { start() }, Modifier.weight(1f), primary = true)
                    PageButton(stringResource(R.string.steam_sign_in_password), { connect.showCredentials() }, Modifier.weight(1f))
                }
            }
            }
        }
        SteamConnect.Step.Starting -> SignInWait(stringResource(R.string.steam_starting))
        SteamConnect.Step.Finishing -> SignInWait(stringResource(R.string.steam_finishing))
        is SteamConnect.Step.Qr -> {
            QrPanel(
                s.url, stringResource(R.string.steam_qr_description),
                listOf(stringResource(R.string.steam_qr_step1), stringResource(R.string.steam_qr_step2), stringResource(R.string.steam_qr_step3)),
            ) {
                SearchWait(stringResource(R.string.steam_qr_waiting))
                Text(stringResource(if (steamHere) R.string.steam_qr_app_here else R.string.steam_qr_same_device), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            PageButtons {
                PageButton(stringResource(R.string.steam_sign_in_password), { connect.showCredentials() }, Modifier.weight(1f))
                PageButton(stringResource(R.string.cancel), { connect.cancel() }, Modifier.weight(1f))
            }
        }
        SteamConnect.Step.Credentials -> PageForm {
            PageField(name, { name = it }, stringResource(R.string.steam_account_name))
            PageField(password, { password = it }, stringResource(R.string.steam_password),
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            PageNote(stringResource(R.string.steam_password_note))
            PageButtons {
                PageButton(stringResource(R.string.steam_sign_in), { connect.startCredentials(name, password); password = "" }, Modifier.weight(1f),
                    primary = true, enabled = name.isNotBlank() && password.isNotEmpty())
                PageButton(stringResource(R.string.cancel), { connect.cancel() }, Modifier.weight(1f))
            }
        }
        is SteamConnect.Step.Code -> PageForm {
            PageNote(if (s.email != null) stringResource(R.string.steam_code_email, s.email.ifEmpty { "…" }) else stringResource(R.string.steam_code_app))
            if (s.wrongBefore) PageWarn(stringResource(R.string.steam_code_wrong))
            PageField(code, { code = it.uppercase(Locale.ROOT) }, stringResource(R.string.steam_code))
            PageButtons {
                PageButton(stringResource(R.string.steam_sign_in), { connect.submitCode(code); code = "" }, Modifier.weight(1f), primary = true, enabled = code.isNotBlank())
            }
        }
        is SteamConnect.Step.ApproveInApp -> {
            SignInWait(stringResource(if (steamHere) R.string.steam_approve_here else R.string.steam_approve))
            PageButtons {
                if (steamHere) PageButton(stringResource(R.string.steam_open_app), { SteamApp.open(context) }, Modifier.weight(1f), primary = true)
                if (s.codeAllowed) PageButton(stringResource(R.string.steam_use_code), { connect.useCodeInstead() }, Modifier.weight(1f))
                PageButton(stringResource(R.string.cancel), { connect.cancel() }, Modifier.weight(1f))
            }
        }
    }
}

/** The Steam app on this device, where a sign-in with a password is approved. */
private object SteamApp {
    private const val PACKAGE = "com.valvesoftware.android.steam.community"

    private fun intent(context: Context): Intent? = context.packageManager.getLaunchIntentForPackage(PACKAGE)

    fun here(context: Context): Boolean = intent(context) != null

    fun open(context: Context) {
        try {
            context.startActivity(intent(context) ?: return)
        } catch (_: ActivityNotFoundException) {
            // Removed meanwhile; a code is still a way.
        }
    }
}

@Composable
private fun steamProblem(p: SteamConnect.Problem): String = stringResource(
    when (p) {
        SteamConnect.Problem.UNREACHABLE -> R.string.steam_err_unreachable
        SteamConnect.Problem.DENIED -> R.string.steam_err_denied
        SteamConnect.Problem.EXPIRED -> R.string.steam_err_expired
        SteamConnect.Problem.WRONG_PASSWORD -> R.string.steam_err_password
        SteamConnect.Problem.RATE_LIMITED -> R.string.steam_err_limit
        SteamConnect.Problem.FAILED -> R.string.steam_err_failed
    },
)

/** Whether [port]'s game is in the player's Steam library. */
@Composable
fun inSteam(port: Port): Boolean {
    val context = LocalContext.current
    val sources by remember(context) { (context.applicationContext as PortKrakenApplication).sourceMatches.sources }.collectAsStateWithLifecycle()
    return port.id in sources["steam"].orEmpty()
}
