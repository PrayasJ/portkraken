package io.github.prayasj.portkraken.sources

import io.github.prayasj.portkraken.PortKrakenApplication
import io.github.prayasj.portkraken.core.catalog.Asset
import io.github.prayasj.portkraken.core.catalog.Fork
import io.github.prayasj.portkraken.core.catalog.Port
import io.github.prayasj.portkraken.core.sources.FileSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Installs a port and, at the same time, downloads its files from the store the player has the game in. */
class OneTapSetup(private val app: PortKrakenApplication) {
    sealed interface Step {
        data object Planning : Step
        data object Downloading : Step
        /** [message] says why the files could not start; the port still installs. */
        data class Failed(val message: Int) : Step
        data object NeedsFolder : Step
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _steps = MutableStateFlow<Map<String, Step>>(emptyMap())
    val steps: StateFlow<Map<String, Step>> = _steps.asStateFlow()

    /** A port to install; [source] and [asset] are null when only the app itself can be. */
    class Wanted(val port: Port, val fork: Fork, val source: FileSource?, val asset: Asset?)

    fun start(port: Port, fork: Fork, source: FileSource, asset: Asset) {
        if (_steps.value[port.id] == Step.Planning) return
        app.installManager.install(port, fork)
        files(port, source, asset)
    }

    /** Several at once: the files share the download queue, the apps go one after the other, since Android asks about each. */
    fun startAll(all: List<Wanted>) {
        all.forEach { if (it.source != null && it.asset != null) files(it.port, it.source, it.asset) }
        scope.launch { all.forEach { app.installManager.installAndWait(it.port, it.fork) } }
    }

    private fun files(port: Port, source: FileSource, asset: Asset) {
        if (_steps.value[port.id] == Step.Planning) return
        _steps.update { it + (port.id to Step.Planning) }
        app.storePlans.request(source, port, asset)
        scope.launch {
            val key = app.storePlans.key(source, port, asset)
            val plan = app.storePlans.states.first { it[key].let { s -> s != null && s != StorePlans.State.Planning } }.getValue(key)
            val step = when (plan) {
                is StorePlans.State.Ready -> if (app.storePlans.download(port, asset, plan.planned) is StorePlans.Where.Ok) Step.Downloading else Step.NeedsFolder
                is StorePlans.State.Error -> Step.Failed(plan.message)
                StorePlans.State.Planning -> return@launch
            }
            _steps.update { it + (port.id to step) }
        }
    }
}
