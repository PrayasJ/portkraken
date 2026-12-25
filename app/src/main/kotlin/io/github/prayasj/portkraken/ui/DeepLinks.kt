package io.github.prayasj.portkraken.ui

import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Links from the website (portkraken://port/<id>) that ask to open a port's page. */
object DeepLinks {
    private val pending = MutableStateFlow<String?>(null)

    /** The port id waiting to be opened, until [consume]. */
    val portId: StateFlow<String?> = pending.asStateFlow()

    private val pendingSection = MutableStateFlow<AppSection?>(null)

    /** Nightlies only: a section asked for with an extra, for screenshots. */
    val section: StateFlow<AppSection?> = pendingSection.asStateFlow()

    fun consumeSection() {
        pendingSection.value = null
    }

    fun handle(intent: Intent?) {
        if (io.github.prayasj.portkraken.BuildConfig.DEBUG) {
            intent?.getStringExtra("hub_section")?.let { name ->
                AppSection.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }?.let {
                    pendingSection.value = it
                }
            }
        }
        val data = intent?.takeIf { it.action == Intent.ACTION_VIEW }?.data ?: return
        if (data.scheme != "portkraken" || data.host != "port") return
        val id = data.pathSegments.firstOrNull()?.takeIf { it.isNotBlank() } ?: return
        pending.value = id
    }

    /** Opens the page of port [id] (or of the port that took that id over) from inside the app. */
    fun open(id: String) {
        pending.value = id
    }

    fun consume() {
        pending.value = null
    }
}
