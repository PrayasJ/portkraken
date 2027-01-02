package io.github.prayasj.portkraken.ui

import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import io.github.prayasj.portkraken.ui.theme.LocalPalette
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import android.text.format.DateUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.romm.RommUrl
import io.github.prayasj.portkraken.sources.RommConnect
import kotlinx.coroutines.launch

/**
 * Settings > Game sources > RomM server: connect (check the address, then pair by QR, code or
 * token), see the connection, test it and disconnect. The token is never shown again once saved.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RommSection() {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as PortKrakenApplication }
    val connect = app.rommConnect
    val step by connect.step.collectAsStateWithLifecycle()
    val problem by connect.problem.collectAsStateWithLifecycle()
    val connection by app.romm.connection.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var note by remember { mutableStateOf<String?>(null) }

    problem?.let { PageWarn(problemText(it)) }
    note?.let { PageNote(it) }

    when (val s = step) {
        RommConnect.Step.Connected -> {
            val c = connection
            if (c == null) {
                LaunchedEffect(Unit) { connect.reset() }
                return
            }
            val host = RommUrl.host(c.url)
            PageNote(
                if (c.username != null) stringResource(R.string.romm_connected, host, c.username, c.version)
                else stringResource(R.string.romm_connected_nouser, host, c.version),
            )
            val ok = stringResource(R.string.romm_test_ok)
            val bad = stringResource(R.string.romm_test_fail)
            val revokeToo = stringResource(R.string.romm_revoke_too)
            PageButtons {
                PageButton(stringResource(R.string.romm_test), { scope.launch { note = if (connect.test()) ok else bad } }, Modifier.weight(1f), primary = true)
                PageButton(stringResource(R.string.romm_disconnect), {
                    scope.launch {
                        note = if (app.romm.disconnect()) null else revokeToo
                        app.sourceMatches.clearRomm()
                        connect.reset()
                    }
                }, Modifier.weight(1f))
            }
        }
        RommConnect.Step.EnterUrl, RommConnect.Step.Checking -> {
            PageField(url, { url = it }, stringResource(R.string.acct_romm_address), placeholder = "192.168.1.20:8080",
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            if (s == RommConnect.Step.Checking) {
                SearchWait(stringResource(R.string.romm_checking))
            } else {
                PageButtons {
                    PageButton(stringResource(R.string.romm_check), { note = null; connect.check(url) }, Modifier.weight(1f), primary = true, enabled = url.isNotBlank())
                }
            }
        }
        is RommConnect.Step.CleartextWarning -> {
            PageWarn(stringResource(R.string.romm_cleartext_warning, RommUrl.host(s.url)))
            PageButtons {
                PageButton(stringResource(R.string.romm_continue_anyway), { connect.check(s.url, acceptCleartext = true) }, Modifier.weight(1f))
                PageButton(stringResource(R.string.romm_back), { connect.back() }, Modifier.weight(1f), primary = true)
            }
        }
        is RommConnect.Step.Pair -> {
            // The ways to pair, the one in use ticked; what it needs is under them.
            PageHeading(stringResource(R.string.acct_pair))
            val useCode = stringResource(R.string.romm_use_code)
            val codeWhere = stringResource(R.string.acct_code_where)
            val pasteToken = stringResource(R.string.romm_paste_token)
            val useQr = stringResource(R.string.romm_use_qr)
            val qrHelp = stringResource(R.string.acct_qr_help)
            @Composable
            fun way(mode: RommConnect.PairMode, icon: ImageVector, title: String, help: String?) {
                val picked = s.mode == mode
                PageRow(
                    icon, title, help, Modifier.semantics { selected = picked }, Role.RadioButton,
                    onClick = { if (!picked) connect.choose(s.url, s.version, mode) },
                    end = {
                        if (picked) Icon(HugeIcons.Check, contentDescription = null, tint = LocalPalette.current.accentText, modifier = Modifier.size(20.dp))
                        else Icon(HugeIcons.Forward, contentDescription = null, tint = LocalPalette.current.text, modifier = Modifier.size(16.dp))
                    },
                )
            }
            PageList(
                buildList {
                    add { way(RommConnect.PairMode.CODE, HugeIcons.PasswordReset, useCode, codeWhere) }
                    add { way(RommConnect.PairMode.TOKEN, HugeIcons.Key, pasteToken, null) }
                    if (s.version.hasDeviceFlow) add { way(RommConnect.PairMode.QR, HugeIcons.QrCode, useQr, qrHelp) }
                },
            )
            when (s.mode) {
                RommConnect.PairMode.QR -> {
                    val qr = s.qr
                    if (qr == null) {
                        ShortWait(stringResource(R.string.one_moment))
                    } else {
                        QrPanel(
                            qr.link, stringResource(R.string.romm_qr_description),
                            listOf(stringResource(R.string.romm_qr_step1), stringResource(R.string.romm_qr_step2, qr.userCode), stringResource(R.string.romm_qr_step3)),
                        ) {
                            Text(qr.userCode, style = MaterialTheme.typography.headlineMedium, fontFamily = FontFamily.Monospace)
                            SearchWait(stringResource(R.string.romm_qr_left, DateUtils.formatElapsedTime(qr.secondsLeft.toLong())))
                        }
                    }
                    PageButtons { PageButton(stringResource(R.string.romm_back), { connect.back() }, Modifier.weight(1f)) }
                }
                RommConnect.PairMode.CODE -> {
                    PageNote(stringResource(R.string.romm_code_help))
                    PageField(code, { code = it }, stringResource(R.string.romm_code_label),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
                    PageButtons {
                        PageButton(stringResource(R.string.romm_pair), { connect.pairWithCode(s.url, s.version, code) }, Modifier.weight(1f), primary = true, enabled = code.isNotBlank())
                        PageButton(stringResource(R.string.romm_back), { connect.back() }, Modifier.weight(1f))
                    }
                }
                RommConnect.PairMode.TOKEN -> {
                    PageNote(stringResource(R.string.romm_token_help))
                    PageField(token, { token = it }, stringResource(R.string.romm_token_label), visualTransformation = PasswordVisualTransformation())
                    PageButtons {
                        PageButton(stringResource(R.string.romm_connect), { connect.pairWithToken(s.url, s.version, token); token = "" }, Modifier.weight(1f), primary = true, enabled = token.isNotBlank())
                        PageButton(stringResource(R.string.romm_back), { connect.back() }, Modifier.weight(1f))
                    }
                }
            }
        }
        RommConnect.Step.Finishing -> KrakenBusy(stringResource(R.string.steam_finishing))
    }
}

@Composable
private fun problemText(problem: RommConnect.Problem): String = when (problem) {
    is RommConnect.Problem.Unreachable -> stringResource(R.string.romm_err_unreachable, problem.host)
    RommConnect.Problem.Certificate -> stringResource(R.string.romm_err_certificate)
    RommConnect.Problem.NotRomm -> stringResource(R.string.romm_err_not_romm)
    is RommConnect.Problem.TooOld -> stringResource(R.string.romm_err_too_old, problem.version)
    RommConnect.Problem.BadUrl -> stringResource(R.string.romm_err_bad_url)
    RommConnect.Problem.CodeExpired -> stringResource(R.string.romm_err_code_expired)
    RommConnect.Problem.Denied -> stringResource(R.string.romm_err_denied)
    RommConnect.Problem.TooManyTries -> stringResource(R.string.romm_err_too_many)
    RommConnect.Problem.BadToken -> stringResource(R.string.romm_err_bad_token)
    RommConnect.Problem.Failed -> stringResource(R.string.romm_err_failed)
}
