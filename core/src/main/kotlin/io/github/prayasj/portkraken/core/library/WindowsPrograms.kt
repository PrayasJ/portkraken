package io.github.prayasj.portkraken.core.library

/** Which of a Windows game's programs starts it. */
object WindowsPrograms {
    /** Installers, crash reporters and the like: never the game. */
    private val NOT_GAME = Regex(
        "unins|setup|install|redist|vcredist|vc_redist|dxsetup|dxwebsetup|dotnet|crash|report|helper|updater?\\b|cefprocess|subprocess|easyanticheat|battleye|beservice|activation|touchup|cleanup|config|settings|editor|server|benchmark",
        RegexOption.IGNORE_CASE,
    )
    private val SIDE_FOLDER = Regex("(^|/)(_?commonredist|redist|redistributables?|support|tools?|directx|dotnet|_installer|engine/extras)/", RegexOption.IGNORE_CASE)

    /** The .exe files of [files] (path to size) that may start [title], the likeliest first; [told] is the one the store names. */
    fun candidates(files: Map<String, Long>, title: String, told: String = ""): List<String> {
        val exes = files.filterKeys { it.endsWith(".exe", ignoreCase = true) }
        val named = exes.keys.firstOrNull { it.equals(told, ignoreCase = true) }
        val name = plain(title)
        val likely = exes.filterKeys { !NOT_GAME.containsMatchIn(it.substringAfterLast('/')) && !SIDE_FOLDER.containsMatchIn(it) }
        val sorted = likely.entries.sortedWith(
            compareByDescending<Map.Entry<String, Long>> { score(it.key, name) }.thenByDescending { it.value },
        ).map { it.key }
        return (listOfNotNull(named) + sorted).distinct()
    }

    private fun score(path: String, title: String): Int {
        val exe = plain(path.substringAfterLast('/').dropLast(4))
        var score = -2 * path.count { it == '/' }
        if (exe.isNotEmpty() && (exe in title || title in exe)) score += 6
        // Unreal's real program: the one at the top only starts it.
        if (exe.endsWith("shipping")) score += 1
        if ("launcher" in exe) score -= 5
        return score
    }

    /** The programs of [files] that [program] only starts: Unreal puts a small one at the top, and the game's own in Binaries. */
    fun behind(program: String, files: Collection<String>): List<String> {
        val folder = program.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }
        return files.filter { it != program && it.startsWith(folder, ignoreCase = true) && UNREAL.matches(it.substring(folder.length)) }
    }

    private val UNREAL = Regex("[^/]+/Binaries/Win[^/]*/[^/]+-Shipping\\.exe", RegexOption.IGNORE_CASE)

    /** Whether [program] ends itself when Steam for Windows isn't running: Steam's copy protection, or a call that asks for it. */
    fun asksForSteam(program: java.io.InputStream): Boolean {
        val call = "SteamAPI_RestartAppIfNecessary".toByteArray()
        val buffer = ByteArray(1 shl 16)
        var kept = 0
        var first = true
        while (true) {
            val n = program.read(buffer, kept, buffer.size - kept)
            if (n < 0) return false
            val size = kept + n
            // The protection adds a section with this name, listed at the start of the file.
            if (first && size >= HEADERS) {
                first = false
                if (find(buffer, HEADERS, ".bind\u0000\u0000\u0000".toByteArray())) return true
            }
            if (find(buffer, size, call)) return true
            kept = minOf(size, if (first) size else call.size - 1)
            buffer.copyInto(buffer, 0, size - kept, size)
        }
    }

    private const val HEADERS = 1024

    private fun find(bytes: ByteArray, size: Int, what: ByteArray): Boolean =
        (0..size - what.size).any { at -> bytes[at] == what[0] && what.indices.all { bytes[at + it] == what[it] } }

    private fun plain(text: String) = text.lowercase().filter { it.isLetterOrDigit() }

    /** What a GOG game's goggame-*.info says starts it, or "". */
    fun fromGogInfo(text: String): String = runCatching {
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true; isLenient = true }
        val info = json.decodeFromString(GogInfo.serializer(), text.removePrefix("\uFEFF"))
        val games = info.playTasks.filter { it.path.endsWith(".exe", ignoreCase = true) }
        (games.firstOrNull { it.isPrimary } ?: games.firstOrNull())?.path.orEmpty().replace('\\', '/')
    }.getOrDefault("")

    @kotlinx.serialization.Serializable
    private data class GogInfo(val playTasks: List<Task> = emptyList())

    @kotlinx.serialization.Serializable
    private data class Task(val path: String = "", val isPrimary: Boolean = false)
}
