package io.github.prayasj.portkraken.core.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** What one PC game is known to need to run. */
@Serializable
data class PcSetting(
    /** The game in the stores: "steam:220", "gog:1207658883", "epic:Catnip". */
    val ids: List<String> = emptyList(),
    val game: String = "",
    val args: String = "",
    val env: Map<String, String> = emptyMap(),
    /** Library to order, as Wine takes it: "n,b" the game's own first, "b" Wine's, "" none. */
    val dlls: Map<String, String> = emptyMap(),
    /** A program that doesn't work here to the one to start in its place, seen from its folder. */
    val program: Map<String, String> = emptyMap(),
    /** The engine's way to wait for threads, where the usual one is too new for the game. */
    val sync: String = "",
    /** The most processor cores the game can deal with; 0 for any number. */
    val cores: Int = 0,
    /** Key to its values, set where missing; "dword:" starts a number. */
    val registry: Map<String, Map<String, String>> = emptyMap(),
    val ini: List<PcIni> = emptyList(),
    /** Path to the text of a file the game should find at its first start. */
    val files: Map<String, String> = emptyMap(),
    /** Folders on Windows' drive C to empty before each start. */
    val delete: List<String> = emptyList(),
    /** What it needs of Microsoft's and others' that the engine doesn't have, by name. */
    val parts: List<String> = emptyList(),
    /** What the app gets for it from Microsoft, by its name in `pc-parts.json`. */
    val install: List<String> = emptyList(),
) {
    /** The variables, one per line. Wine wants a number of cores together with which ones. The last are the fastest,
     *  and go first: a game that ties its busiest thread to a core takes the first one it is shown. */
    fun envLines(coresHere: Int): String {
        val limit = if (cores in 1 until coresHere) mapOf("WINE_CPU_TOPOLOGY" to "$cores:" + (coresHere - 1 downTo coresHere - cores).joinToString(",")) else emptyMap()
        return (env + limit).entries.joinToString("\n") { "${it.key}=${it.value}" }
    }

    val dllLine: String get() = dlls.entries.joinToString(";") { "${it.key}=${it.value}" }

    /** Whether there is anything to do for the game, and not only parts it misses. */
    val helps: Boolean get() = writes || install.isNotEmpty() || args.isNotEmpty() || env.isNotEmpty() || dlls.isNotEmpty() || program.isNotEmpty() || sync.isNotEmpty() || cores > 0

    /** Whether something has to be written before the game starts. */
    val writes: Boolean get() = registry.isNotEmpty() || ini.isNotEmpty() || files.isNotEmpty() || delete.isNotEmpty()

    operator fun plus(o: PcSetting) = PcSetting(
        ids, game.ifEmpty { o.game }, listOf(args, o.args).filter { it.isNotEmpty() }.distinct().joinToString(" "), env + o.env, dlls + o.dlls, program + o.program,
        o.sync.ifEmpty { sync }, if (o.cores > 0) o.cores else cores, registry + o.registry, ini + o.ini, files + o.files, delete + o.delete, (parts + o.parts).distinct(), (install + o.install).distinct(),
    )

    /** The program to start in place of [chosen], if that is one that doesn't work and the other is among [all]. */
    fun instead(chosen: String, all: Collection<String>): String? {
        val path = chosen.replace('\\', '/')
        for ((from, to) in program) {
            val start = path.length - from.length
            if (start < 0 || !path.endsWith(from, ignoreCase = true) || start > 0 && path[start - 1] != '/') continue
            val parts = ArrayList<String>()
            for (part in (path.take(start) + to).split('/')) when (part) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull() ?: return null
                else -> parts += part
            }
            val target = parts.joinToString("/")
            return all.firstOrNull { it.replace('\\', '/').equals(target, ignoreCase = true) }
        }
        return null
    }
}

/**
 * What a game that brings its own .NET (Core, or 5 and later) needs under translation: it can't use Microsoft's
 * write protection of its code there, and asks for too much address space. Taken from DroidDeck.
 */
object OwnDotNet {
    private val SETTINGS = PcSetting(env = mapOf("DOTNET_EnableWriteXorExecute" to "0", "DOTNET_GCRegionRange" to "800000000"))

    // Godot keeps it two folders down.
    fun of(game: File): PcSetting? = SETTINGS.takeIf { game.walkTopDown().maxDepth(3).any { it.name.equals("coreclr.dll", ignoreCase = true) } }
}

/** Values to set in a settings file of the game; [create] also where there is no file yet. */
@Serializable
data class PcIni(val path: String, val section: String = "", val values: Map<String, String>, val create: Boolean = false)

/** The lists that come with the app (`pc-settings*.json`). */
@Serializable
class PcSettings(private val from: String = "", private val games: List<PcSetting> = emptyList()) {
    private val byId: Map<String, PcSetting> by lazy {
        val all = HashMap<String, PcSetting>()
        for (g in games) for (id in g.ids) all[id] = all[id]?.plus(g) ?: g
        all
    }

    /** What is known for the game under the first of [ids] that is listed. */
    fun of(ids: List<String>): PcSetting? = ids.firstNotNullOfOrNull { byId[it] }
    val size: Int get() = byId.size

    operator fun plus(other: PcSettings) = PcSettings(from, games + other.games)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String): PcSettings = json.decodeFromString(serializer(), text)
    }
}
