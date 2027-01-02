package io.github.prayasj.portkraken.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.catalog.PortSuggestion
import io.github.prayasj.portkraken.data.FeedbackClient
import io.github.prayasj.portkraken.data.FeedbackResult
import kotlinx.coroutines.launch

/**
 * Lets players suggest a port for the catalog: they paste its repository (GitHub, GitLab, Codeberg...) and PortKraken
 * sends it through the catalog's feedback endpoint, no GitHub account needed. If no endpoint
 * answers, it opens the suggestion form on the website instead. Either
 * way the catalog maintainer approves it from the private admin panel.
 */
@Composable
fun SuggestPortDialog(ports: List<Port>, initialGame: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var url by rememberSaveable { mutableStateOf("") }
    var game by rememberSaveable { mutableStateOf(initialGame) }
    var notes by rememberSaveable { mutableStateOf("") }
    var tried by rememberSaveable { mutableStateOf(false) }
    var sending by rememberSaveable { mutableStateOf(false) }
    var failure by rememberSaveable { mutableStateOf<String?>(null) }
    val feedbackUrls = LocalFeedbackUrls.current
    val scope = rememberCoroutineScope()
    val sentText = stringResource(R.string.suggest_sent)
    val messages = feedbackMessages()

    val repo = PortSuggestion.repoFromUrl(url)
    val existing = repo?.let { PortSuggestion.portWithRepo(it, ports) }
    val problem = when {
        repo == null && (tried || url.isNotBlank() && "/" in url) -> stringResource(R.string.suggest_bad_url)
        existing != null -> stringResource(R.string.suggest_already, existing.name)
        else -> null
    }

    // The same suggestion as an issue, for the player to send from their own account.
    fun onGitHub() {
        if (repo == null || existing != null) return
        context.startSafely(Intent(Intent.ACTION_VIEW, Uri.parse("https://github.com/PrayasJ/portkraken/issues/new").buildUpon()
            .appendQueryParameter("title", "Add a port: $repo").appendQueryParameter("body", listOf(game.trim(), notes.trim()).filter { it.isNotEmpty() }.joinToString("\n\n")).build()))
        onDismiss()
    }

    fun send() {
        if (repo == null || existing != null) return
        if (feedbackUrls.isEmpty()) {
            onGitHub()
            return
        }
        sending = true
        failure = null
        scope.launch {
            val sent = FeedbackClient(feedbackUrls).sendSuggestion(repo, game.trim(), notes.trim())
            sending = false
            if (sent == FeedbackResult.Sent) {
                Toast.makeText(context, sentText, Toast.LENGTH_LONG).show()
                onDismiss()
            } else {
                failure = messages(sent)
            }
        }
    }

    BannerScreen(stringResource(R.string.suggest_title), MingIcons.Bulb, { if (!sending) onDismiss() }) {
        PageNote(stringResource(R.string.suggest_help))
        PageField(
            url, { url = it }, stringResource(R.string.suggest_url), placeholder = "https://github.com/…",
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
        )
        problem?.let { PageWarn(it) }
        PageField(game, { game = it }, stringResource(R.string.suggest_game), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next))
        PageField(notes, { notes = it }, stringResource(R.string.suggest_notes), minLines = 2)
        if (feedbackUrls.isEmpty()) PageNote(stringResource(R.string.suggest_web_note))
        failure?.let { message ->
            PageWarn(message)
            if (repo != null) PageButtons { PageButton(stringResource(R.string.feedback_retry), { send() }, Modifier.weight(1f)) }
        }
        PageButtons {
            PageButton(
                stringResource(if (feedbackUrls.isEmpty()) R.string.suggest_send else if (sending) R.string.feedback_sending else R.string.feedback_send),
                { tried = true; send() }, Modifier.weight(1f), primary = true, enabled = !sending,
            )
            if (feedbackUrls.isNotEmpty()) PageButton(stringResource(R.string.suggest_send), { tried = true; onGitHub() }, Modifier.weight(1f), enabled = !sending)
        }
    }
}
