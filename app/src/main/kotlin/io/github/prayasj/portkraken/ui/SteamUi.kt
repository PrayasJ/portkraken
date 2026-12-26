package io.github.prayasj.portkraken.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.widget.Toast
import android.util.Log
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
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
fun SteamSection() {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val login by app.steam.login.collectAsStateWithLifecycle()
    val connect = app.steamConnect
    val step by connect.step.collectAsStateWithLifecycle()
    val problem by connect.problem.collectAsStateWithLifecycle()
    val detail by connect.detail.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var note by remember { mutableStateOf<String?>(null) }
    val steamHere = remember(step) { SteamApp.canApprove(context) }
    // The sign-in goes on to the Steam app by itself once its link is there.
    var handOver by remember { mutableStateOf(false) }
    LaunchedEffect(step) {
        val qr = step as? SteamConnect.Step.Qr
        if (handOver && qr != null) { handOver = false; SteamApp.approve(context, qr.url) }
        else if (step is SteamConnect.Step.Idle || step is SteamConnect.Step.Credentials) handOver = false
    }
    fun start(inApp: Boolean) { note = null; connect.startQr(); handOver = inApp }
    var name by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }

    problem?.let { Text(steamProblem(it), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
    // What exactly failed, small, so a screenshot of a report says why.
    if (problem != null) detail?.let {
        // HTTPS turned down because the device's date is wrong: say so, it's the player's fix.
        if (SteamTrail.CLOCK in it) Text(stringResource(R.string.steam_err_clock), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.steam_err_detail, it), style = MaterialTheme.typography.labelSmall)
    }
    note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }

    val current = login
    if (current != null && step !is SteamConnect.Step.Qr && step !is SteamConnect.Step.Credentials && step !is SteamConnect.Step.Code) {
        if (current.expired) Text(stringResource(R.string.steam_expired), color = MaterialTheme.colorScheme.error)
        val refreshed = stringResource(R.string.steam_library_updated)
        val failed = stringResource(R.string.steam_err_unreachable)
        val expired = stringResource(R.string.steam_expired)
        val limited = stringResource(R.string.steam_err_limit)
        val other = stringResource(R.string.steam_err_failed)
        val detailFmt = stringResource(R.string.steam_err_detail, "%s")
        val signedOut = stringResource(R.string.steam_signed_out)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (current.expired) {
                Button(onClick = { start(steamHere) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_reconnect)) }
            } else {
                OutlinedButton(onClick = {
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
                }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_refresh)) }
            }
            TextButton(onClick = {
                scope.launch {
                    app.steam.signOut()
                    app.sourceMatches.updateSteam(emptyList(), emptySet())
                    io.github.prayasj.portkraken.steam.SteamLibraryWorker.cancel(context)
                    note = signedOut
                }
            }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_sign_out)) }
        }
        return
    }

    when (val s = step) {
        SteamConnect.Step.Idle, is SteamConnect.Step.Done -> {
            Text(stringResource(R.string.steam_help), style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (steamHere) {
                    Button(onClick = { start(true) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_sign_in_app)) }
                    OutlinedButton(onClick = { start(false) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_sign_in_qr)) }
                } else Button(onClick = { start(false) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_sign_in_qr)) }
                OutlinedButton(onClick = { connect.showCredentials() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_sign_in_password)) }
            }
        }
        SteamConnect.Step.Starting -> KrakenBusy(stringResource(R.string.steam_starting))
        SteamConnect.Step.Finishing -> KrakenBusy(stringResource(R.string.steam_finishing))
        is SteamConnect.Step.Qr -> {
            QrPanel(
                s.url, stringResource(R.string.steam_qr_description),
                listOf(stringResource(R.string.steam_qr_step1), stringResource(R.string.steam_qr_step2), stringResource(R.string.steam_qr_step3)),
            ) {
                SearchWait(stringResource(R.string.steam_qr_waiting))
                if (steamHere) {
                    Text(stringResource(R.string.steam_qr_app_here), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { SteamApp.approve(context, s.url) }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_open_app)) }
                    Text(stringResource(R.string.steam_app_nothing), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else Text(stringResource(R.string.steam_qr_same_device), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = { connect.showCredentials() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_sign_in_password)) }
                TextButton(onClick = { connect.cancel() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
            }
        }
        SteamConnect.Step.Credentials -> {
            OutlinedTextField(name, { name = it }, label = { Text(stringResource(R.string.steam_account_name)) }, singleLine = true, modifier = Modifier.fillMaxWidth().freesSecondScreen())
            OutlinedTextField(password, { password = it }, label = { Text(stringResource(R.string.steam_password)) }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth().freesSecondScreen())
            Text(stringResource(R.string.steam_password_note), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { connect.startCredentials(name, password); password = "" }, enabled = name.isNotBlank() && password.isNotEmpty(),
                    modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_sign_in)) }
                TextButton(onClick = { connect.cancel() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
            }
        }
        is SteamConnect.Step.Code -> {
            Text(
                if (s.email != null) stringResource(R.string.steam_code_email, s.email.ifEmpty { "…" }) else stringResource(R.string.steam_code_app),
                style = MaterialTheme.typography.bodySmall,
            )
            if (s.wrongBefore) Text(stringResource(R.string.steam_code_wrong), color = MaterialTheme.colorScheme.error)
            OutlinedTextField(code, { code = it.uppercase(Locale.ROOT) }, label = { Text(stringResource(R.string.steam_code)) }, singleLine = true,
                modifier = Modifier.fillMaxWidth().freesSecondScreen())
            OutlinedButton(onClick = { connect.submitCode(code); code = "" }, enabled = code.isNotBlank(), modifier = Modifier.focusRing()) {
                Text(stringResource(R.string.steam_sign_in))
            }
        }
        is SteamConnect.Step.ApproveInApp -> {
            KrakenBusy(stringResource(R.string.steam_approve))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (s.codeAllowed) {
                    TextButton(onClick = { connect.useCodeInstead() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.steam_use_code)) }
                }
                TextButton(onClick = { connect.cancel() }, modifier = Modifier.focusRing()) { Text(stringResource(R.string.cancel)) }
            }
        }
    }
}

/** The Steam app on this device. The code it would scan is a link it also opens. */
private object SteamApp {
    private const val PACKAGE = "com.valvesoftware.android.steam.community"
    private const val LINKS = "https://s.team/q/"

    private fun intent(link: String) = Intent(Intent.ACTION_VIEW, link.toUri()).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun canApprove(context: Context): Boolean = intent(LINKS + "1/1").resolveActivity(context.packageManager) != null

    /** Hands the sign-in to the Steam app, or at least opens the app. */
    fun approve(context: Context, link: String) {
        if (link.startsWith(LINKS) && open(context, intent(link))) return
        val app = context.packageManager.getLaunchIntentForPackage(PACKAGE)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (app == null || !open(context, app)) Toast.makeText(context, R.string.steam_app_closed, Toast.LENGTH_LONG).show()
    }

    private fun open(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w("SteamApp", "not opened", e)
        false
    } catch (e: SecurityException) {
        Log.w("SteamApp", "not opened", e)
        false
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
