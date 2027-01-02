package io.github.prayasj.portkraken.wand

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import app.amphora.sdk.session.SessionPage
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.wand.TrainerStep
import io.github.prayasj.portkraken.core.wand.WandCheat
import io.github.prayasj.portkraken.core.wand.WandLink
import io.github.prayasj.portkraken.core.wand.WandTrainer
import io.github.prayasj.portkraken.ui.WandPage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.File
import java.io.IOException

/** The cheats of the game that runs in this process, as [WandTrainers.prepare] left them. */
class WandSession(private val context: Context) : SessionPage, WandLink.Listener {
    private val dir = WandTrainers.place(context)
    private val _title = MutableStateFlow<String?>(null)
    override val title: StateFlow<String?> = _title.asStateFlow()

    private val _trainer = MutableStateFlow<WandTrainer?>(null)
    val trainer: StateFlow<WandTrainer?> = _trainer.asStateFlow()
    private val _state = MutableStateFlow(WandLink.State.WAITING)
    val state: StateFlow<WandLink.State> = _state.asStateFlow()
    private val _values = MutableStateFlow<Map<String, Double>>(emptyMap())
    /** What the cheats are set to, by [WandCheat.target]. */
    val values: StateFlow<Map<String, Double>> = _values.asStateFlow()
    private val _refused = MutableStateFlow<Set<String>>(emptySet())
    /** The cheats the game didn't take the last time. */
    val refused: StateFlow<Set<String>> = _refused.asStateFlow()

    private var link: WandLink? = null
    private var note: (String) -> Unit = {}
    private var build = 0L
    private var file = ""

    override fun begin(note: (String) -> Unit) {
        this.note = note
        try {
            val (build, file) = File(dir, WandTrainers.START).readLines()
            this.build = build.toLong()
            this.file = file
            _trainer.value = WandTrainer.parse(File(dir, WandTrainers.TRAINER).readText()) ?: return
            val link = WandLink(this)
            this.link = link
            File(dir, "link.txt").delete()
            File(dir, "link.cfg").writeText("${WandTrainers.SERVICE}\n${link.greeting("C:\\windows\\temp")}\n")
            _title.value = context.getString(R.string.wand_cheats)
        } catch (e: Exception) {
            if (e !is IOException && e !is IllegalArgumentException && e !is IndexOutOfBoundsException) throw e
            Log.w("WandSession", "no cheats this time", e)
            link?.close()
        }
    }

    /** How far the trainer has got, and the program it waits for. */
    fun progress(): Pair<TrainerStep, String> = WandTrainers.step(context) to WandTrainers.awaited(context)

    override fun end() {
        // The session's log keeps it, for a problem report.
        WandTrainers.logs(context).lines().filter { it.isNotEmpty() }.forEach { note("trainer: $it") }
        link?.stop()
    }

    override fun run(): WandLink.Run? = try {
        // Written by link.dll in the game before the service calls.
        val (process, here) = File(dir, "link.txt").readLines()
        WandLink.Run(here + WandTrainers.PLUGIN, here + file, process.toInt(), build, _trainer.value?.variables.orEmpty())
    } catch (e: Exception) {
        if (e !is IOException && e !is IllegalArgumentException && e !is IndexOutOfBoundsException) throw e
        null
    }

    override fun state(state: WandLink.State, why: String) {
        _state.value = state
        note("trainer: ${state.name.lowercase()} $why".trim())
    }

    override fun value(name: String, value: Double) = _values.update { it + (name to value) }

    fun set(cheat: WandCheat, value: Double) {
        val before = _values.value[cheat.target]
        // Shown at once; the game's own report comes over it.
        _values.update { it + (cheat.target to value) }
        _refused.update { it - cheat.id }
        link?.set(cheat.target, value) { outcome ->
            if (outcome == WandLink.Outcome.REFUSED) {
                _values.update { if (it[cheat.target] != value) it else if (before == null) it - cheat.target else it + (cheat.target to before) }
                _refused.update { it + cheat.id }
            }
        }
    }

    @Composable
    override fun Content() = WandPage(this)
}
