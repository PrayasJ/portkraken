package io.github.prayasj.portkraken.cheats

import android.content.Context
import android.util.Log
import androidx.compose.runtime.Composable
import app.amphora.sdk.session.SessionPage
import io.github.prayasj.portkraken.R
import io.github.prayasj.portkraken.core.cheats.CheatTable
import io.github.prayasj.portkraken.core.cheats.ValueFinder
import io.github.prayasj.portkraken.core.cheats.ValueKind
import io.github.prayasj.portkraken.ui.CheatPage
import io.github.prayasj.portkraken.wand.WandSession
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

/** The player's table and the value finder while the game runs, beside Wand's cheats when there are any. */
class CheatSession(private val context: Context) : SessionPage {
    /** A place in the game: a line of the table, or one that was found. */
    sealed interface Spot {
        val kind: ValueKind
        data class Line(val at: Int, override val kind: ValueKind) : Spot
        data class Found(val at: Long, override val kind: ValueKind) : Spot
    }

    data class Search(val busy: Boolean = false, val done: Float = 0f, val started: Boolean = false, val kind: ValueKind = ValueKind.INT, val count: Int = 0, val cut: Boolean = false, val found: List<Long> = emptyList(), val failed: Boolean = false)

    private val _title = MutableStateFlow<String?>(null)
    override val title: StateFlow<String?> = _title.asStateFlow()
    private val _search = MutableStateFlow(Search())
    val search: StateFlow<Search> = _search.asStateFlow()
    private val _kept = MutableStateFlow<Map<Spot, String>>(emptyMap())
    /** The values that are held at what the player set. */
    val kept: StateFlow<Map<Spot, String>> = _kept.asStateFlow()

    var wand: WandSession? = null
        private set
    var table: CheatTable? = null
        private set
    var finds = false
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val one = Mutex()
    private var note: (String) -> Unit = {}
    private var program = File("")
    private var game = File("")
    @Volatile private var memory: ProcMemory? = null
    private var finder: ValueFinder? = null
    @Volatile private var stop = false
    private val held = ConcurrentHashMap<Spot, ByteArray>()

    override fun begin(note: (String) -> Unit) {
        this.note = note
        try {
            val (store, exe, dir, beside) = File(context.filesDir, "pc-cheats/${OwnCheats.NOW}").readLines()
            program = File(exe)
            game = File(dir)
            finds = File(store, OwnCheats.FINDER).exists()
            table = File(store, OwnCheats.TABLE).takeIf(File::isFile)?.let { CheatTable.parse(it.readText()) }
            if (beside == "wand") wand = WandSession(context).also { it.begin(note) }
        } catch (e: Exception) {
            if (e !is IOException && e !is IndexOutOfBoundsException) throw e
            Log.w("CheatSession", "no cheats this time", e)
        }
        _title.value = context.getString(R.string.wand_cheats)
        scope.launch {
            while (isActive) {
                delay(100)
                for ((spot, bytes) in held) put(spot, bytes)
            }
        }
    }

    override fun end() {
        stop = true
        scope.cancel()
        wand?.end()
    }

    /** The game's memory, once it runs. */
    @Synchronized
    private fun memory(): ProcMemory? = memory ?: ProcMemory.of(program, game)?.also { memory = it; note("cheats: the game is there, ${it.pointer * 8} bit, starts at ${it.module(program.name)?.toString(16)}") }

    private fun where(spot: Spot): Long? = when (spot) {
        is Spot.Found -> spot.at
        is Spot.Line -> memory()?.let { m -> table?.let { t -> ValueFinder.resolve(m, t, t.entries[spot.at]) } }
    }

    private fun put(spot: Spot, bytes: ByteArray): Boolean = try {
        val at = where(spot)
        if (at == null) false else { memory()?.write(at, bytes); true }
    } catch (_: IOException) {
        false
    }

    /** What is there now, as text; null while the game hasn't got it. */
    suspend fun now(spot: Spot): String? = withContext(Dispatchers.IO) {
        val at = where(spot) ?: return@withContext null
        val bytes = ByteArray(spot.kind.bytes)
        if (memory()?.read(at, bytes) == bytes.size) spot.kind.text(bytes) else null
    }

    /** Whether [text] went there. While it is held, it is held at the new one. */
    suspend fun set(spot: Spot, text: String): Boolean = withContext(Dispatchers.IO) {
        val bytes = spot.kind.write(text) ?: return@withContext false
        if (held.containsKey(spot)) { held[spot] = bytes; _kept.update { it + (spot to text) } }
        put(spot, bytes)
    }

    fun hold(spot: Spot, text: String?) {
        val bytes = text?.let(spot.kind::write)
        if (bytes == null) held.remove(spot) else held[spot] = bytes
        _kept.update { if (bytes == null) it - spot else it + (spot to text) }
    }

    fun first(kind: ValueKind, text: String) = look {
        val f = ValueFinder(it)
        finder = f
        f.first(kind, text) { done -> _search.update { s -> s.copy(done = done) }; !stop }
    }

    fun next(how: ValueFinder.Next, text: String = "") = look { finder?.next(how, text) ?: false }

    fun again() {
        finder?.clear()
        _kept.value.keys.filterIsInstance<Spot.Found>().forEach { hold(it, null) }
        _search.value = Search(kind = _search.value.kind)
    }

    private fun look(block: (ProcMemory) -> Boolean) {
        if (!one.tryLock()) return
        _search.update { it.copy(busy = true, done = 0f, failed = false) }
        scope.launch {
            try {
                val from = System.currentTimeMillis()
                val went = memory()?.let(block) ?: false
                val size = memory?.places()?.sumOf { r -> r.last - r.first + 1 }?.shr(20)
                val f = finder
                note("cheats: looked for ${System.currentTimeMillis() - from} ms in $size MB, ${f?.count} places")
                _search.value = if (went && f != null) Search(started = true, kind = f.kind, count = f.count, cut = f.cut, found = f.found(SHOWN)) else _search.value.copy(busy = false, failed = true)
            } catch (_: OutOfMemoryError) {
                finder = null
                _search.value = Search(failed = true)
            } finally {
                one.unlock()
            }
        }
    }

    @Composable
    override fun Content() = CheatPage(this)

    companion object { const val SHOWN = 20 }
}
