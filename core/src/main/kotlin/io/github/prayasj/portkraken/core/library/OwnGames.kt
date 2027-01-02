package io.github.prayasj.portkraken.core.library

import java.io.InputStream
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/** A Windows game the player brought themselves: from a disc, a shop without a launcher, or made by them. */
@Serializable
data class OwnGame(
    val id: String,
    val title: String,
    /** The folder with what the player brought. */
    val folder: String,
    /** Its installer, seen from [folder], until it has put the game somewhere. */
    val installer: String = "",
    /** The Windows folder its installer ran in, which the game needs as well. */
    val prefix: String = "",
    val added: Long = 0,
    /** What it was called when brought, while it has the name of the game it was found to be. */
    val brought: String = "",
    /** The player's own pictures for it, as file names, and what they wrote about it; "" for what the stores say. */
    val cover: String = "",
    val banner: String = "",
    val about: String = "",
)

/** What a folder, an archive or a program the player brings is, and where its installer put the game. */
object OwnGames {
    private val json = Json { ignoreUnknownKeys = true }

    sealed interface Kind {
        data class Game(val program: String) : Kind
        data class Installer(val program: String) : Kind
        /** Nothing in it that Windows could start. */
        data object Nothing : Kind
    }

    /** What [files] (path to size) are. [installs] says whether a program is an installer whatever its name. */
    fun kind(files: Map<String, Long>, title: String, installs: (String) -> Boolean): Kind {
        val exes = files.filterKeys { it.endsWith(".exe", ignoreCase = true) }
        val games = WindowsPrograms.candidates(files, title)
        // A folder with a game in it often has installers of other things beside it.
        val real = games.filter { exes.size > SOME || !installs(it) }
        if (real.isNotEmpty()) return Kind.Game(real.first())
        val setups = exes.keys.filter { path -> SETUP.containsMatchIn(path.substringAfterLast('/')) && !OTHER.containsMatchIn(path) } + games
        return setups.distinct().minWithOrNull(compareBy({ it.count { c -> c == '/' } }, { -exes.getValue(it) }))?.let(Kind::Installer) ?: Kind.Nothing
    }

    /** A game among the programs an installer left on drive C: its folder there and its programs, seen from that. */
    data class Place(val folder: String, val program: String)

    /** Where an installer put [title], from the .exe [files] on drive C (path to size). */
    fun installed(files: Map<String, Long>, title: String): Place? {
        val new = files.filterKeys { path -> !WINDOWS.containsMatchIn(path) }
        val program = WindowsPrograms.candidates(new, title).firstOrNull() ?: return null
        val parts = program.split('/')
        val deep = when {
            parts[0].startsWith("Program Files", ignoreCase = true) -> 2
            parts[0].equals("users", ignoreCase = true) -> parts.indexOfFirst { it.equals("Programs", ignoreCase = true) }.let { if (it > 0) it + 2 else parts.size - 1 }
            parts[0].lowercase() in SHELVES -> 2
            else -> 1
        }.coerceAtMost(parts.size - 1)
        // On the drive itself: nothing around it is only the game's.
        if (deep == 0) return null
        return Place(parts.take(deep).joinToString("/"), parts.drop(deep).joinToString("/"))
    }

    /** A name for what came as "setup_my_game_1.2.3_(64bit)_(4567).exe". */
    fun title(name: String): String {
        val plain = name.replace(Regex("\\.(exe|zip)$", RegexOption.IGNORE_CASE), "")
        val words = plain.replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ").replace('_', ' ').let { if (' ' in it.trim()) it else it.replace('-', ' ').replace(Regex("(?<=[a-z])(?=[A-Z])"), " ") }
            .replace(Regex("\\bv?\\d+(\\.\\d+)+[a-z]?\\b", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("\\b(setup|installer|install|win(dows)?(32|64)?|x64|x86|64 ?bit|32 ?bit|portable|pc)\\b", RegexOption.IGNORE_CASE), " ")
            .split(Regex("\\s+")).filter { w -> w.any(Char::isLetterOrDigit) }
        val text = words.joinToString(" ") { w -> if (w.length > 1 && w == w.lowercase()) w.replaceFirstChar(Char::uppercase) else w }
        return text.ifEmpty { plain.trim() }.take(MAX_TITLE).trim().ifEmpty { "Game" }
    }

    /** Whether [program] is an installer made with one of the usual kits. */
    fun installs(program: InputStream): Boolean {
        val marks = KITS.flatMap { listOf(it.toByteArray(Charsets.UTF_8), it.toByteArray(Charsets.UTF_16LE)) }
        val longest = marks.maxOf { it.size }
        val buffer = ByteArray(1 shl 16)
        var kept = 0
        var seen = 0L
        while (seen < LOOK) {
            val n = program.read(buffer, kept, buffer.size - kept)
            if (n < 0) return false
            seen += n
            val size = kept + n
            if (marks.any { mark -> has(buffer, size, mark) }) return true
            kept = minOf(size, longest - 1)
            buffer.copyInto(buffer, 0, size - kept, size)
        }
        return false
    }

    private fun has(bytes: ByteArray, size: Int, what: ByteArray): Boolean {
        outer@ for (at in 0..size - what.size) {
            if (bytes[at] != what[0]) continue
            for (i in 1 until what.size) if (bytes[at + i] != what[i]) continue@outer
            return true
        }
        return false
    }

    fun encode(all: List<OwnGame>): String = json.encodeToString(ListSerializer(OwnGame.serializer()), all)
    fun decode(text: String): List<OwnGame> = json.decodeFromString(ListSerializer(OwnGame.serializer()), text)

    /**
     * [game] once it is known to be [found] on Steam ("" when it is known as none): called by that name, unless the player
     * gave it one of their own.
     */
    fun named(game: OwnGame, found: String, renamed: Boolean): OwnGame {
        val name = found.replace(Regex("[\u2122\u00ae\u00a9]"), "").trim().take(MAX_TITLE)
        return when {
            name.isEmpty() -> if (game.brought.isEmpty()) game else game.copy(title = game.brought, brought = "")
            name == game.title || game.brought.isEmpty() && renamed -> game
            else -> game.copy(title = name, brought = game.brought.ifEmpty { game.title })
        }
    }

    const val MAX_TITLE = 80
    private const val LOOK = 8L shl 20
    /** With more programs than these, it is a game's folder and not an installer. */
    private const val SOME = 2
    private val KITS = listOf("Inno Setup", "NullsoftInst", "InstallShield", ".wixburn", "WiseMain", "BitRock Installer")
    private val SETUP = Regex("setup|install", RegexOption.IGNORE_CASE)
    private val OTHER = Regex("unins|redist|dxsetup|dxwebsetup|directx|dotnet|vcredist|physx|webview", RegexOption.IGNORE_CASE)
    private val SHELVES = setOf("games", "gog games", "game", "my games")
    /** What Windows has by itself. */
    private val WINDOWS = Regex("^(windows|programdata)/|^program files[^/]*/(common files|internet explorer|windows [^/]*|webview2|microsoft[^/]*)/|/(temp|cache)/", RegexOption.IGNORE_CASE)
}
