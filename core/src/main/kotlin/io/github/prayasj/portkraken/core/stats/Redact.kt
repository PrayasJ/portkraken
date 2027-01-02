package io.github.prayasj.portkraken.core.stats

/**
 * Takes out of a log what could say who a player is, before they look it over and send it. What is taken follows
 * DirectGames' Scrub.kt (GPL-3.0), which has Bannerlator's and DroidDeck's rules.
 */
object Redact {
    private val rules = listOf(
        // What stands behind a link's "?" or "#" is often a sign-in, and so is what stands before its "@".
        Regex("""(?i)\b([a-z][a-z0-9+.-]*://)[^/\s"'<>?#@]+@""") to "$1<removed>@",
        Regex("""(?i)\b([a-z][a-z0-9+.-]*://[^\s"'<>?#]+)([?#])[^\s"'<>]+""") to "$1$2<removed>",
        // Headers, to the end of their line.
        Regex("""(?i)\b(authorization|set-cookie|cookie|x-api-key|apikey)(["']?\s*[:=]\s*)[^\r\n]+""") to "$1$2<removed>",
        // Addresses of people and of machines.
        Regex("""[\w.+-]+@[\w-]+(\.[\w-]+)+""") to "<email>",
        Regex("""\b(\d{1,3}\.){3}\d{1,3}\b""") to "<ip>",
        // IPv6, written out or shortened. Names joined by "::" in code don't end in an address's digits.
        Regex("""(?i)(?<![\w:])(?:(?:[0-9a-f]{1,4}:){7}[0-9a-f]{1,4}|(?:[0-9a-f]{1,4}:){1,6}:(?:[0-9a-f]{1,4}(?::[0-9a-f]{1,4}){0,5})?)(?![\w:])""") to "<ip>",
        Regex("""(?i)(?<![0-9a-z:-])[0-9a-f]{2}([:-])(?:[0-9a-f]{2}\1){4}[0-9a-f]{2}(?![0-9a-z:-])""") to "<mac>",
        Regex("""(?i)(\b(?:android[_ ]?id|(?:device|controller)[_ ]?serial|serial(?:[_ ]?number)?)["']?\s*[:=]\s*["']?)[^\s"'<>&;,]{4,}""") to "$1<removed>",
        // Steam's numbers for an account, in the ways it writes them.
        Regex("""\b7656119\d{10}\b""") to "<steam id>",
        Regex("""\[U:1:\d+\]""") to "<steam id>",
        Regex("""(?i)(\buserdata[/\\]+|\bfor user |\baccount ?id[\s:="]+)\d{5,10}\b""") to "$1<steam id>",
        // Keys and tokens.
        Regex("""\beyJ[\w-]+\.[\w-]+\.[\w-]*""") to "<token>",
        Regex("""\b[A-Fa-f0-9]{32,}\b""") to "<key>",
        // Any other long run of letters and digits.
        Regex("""(?<![\w-])(?=[A-Za-z_-]*\d)(?=[\d_-]*[A-Za-z])[\w-]{88,}""") to "<token>",
        Regex("""(?i)((?:steam\s*)?guard\s*code[\s:=]*|two[\s-]?factor[\s:=]*|2fa[\s:=]*)(?=[A-Z]*\d)[A-Z0-9]{5}\b""") to "$1<removed>",
        // The name Epic's games are started with may have spaces, inside quotes around the whole of it.
        Regex("""(?i)(")(-epicusername=)[^"\r\n]+""") to "$1$2<removed>",
        Regex("""(?i)(')(-epicusername=)[^'\r\n]+""") to "$1$2<removed>",
        // Steam's own files.
        Regex("""(?i)("(?:AccountName|PersonaName)"\s+")[^"\r\n]+""") to "$1<removed>",
        // NAME=value and NAME: value, also as a part of a longer name such as refresh_token or AUTH_PASSWORD.
        Regex(
            """(?i)\b([\w-]*?(?:token|password|passwd|pwd|secret|ticket|sessionid|steamloginsecure|api[_-]?key|auth[_-]?code|exchange[_-]?code|machine[_-]?auth|""" +
                """account(?:[_-]?name)?|user[_-]?name|persona(?:[_-]?name)?|player[_-]?name|nick[_-]?name))(["']?\s*[=:]\s*["']?)""" +
                """(?!steamuser\b)((?<=["'])[^"'<\r\n]+|[^\s"',;&<]+)""",
        ) to "$1$2<removed>",
        Regex("""(?i)(\b(?:logged in|logged on|signed in|authenticated) as\b[\s:"']*)[^\s"',;)<][^"',;)<\r\n]*""") to "$1<removed>",
        // Folders on the shared storage are named by the player.
        Regex("""(/storage/[\w-]+(/emulated/\d+)?|/sdcard|Z:\\storage)[^\r\n"':]*""") to "<storage path>",
        // A Windows user folder, but for the one every install has.
        Regex("""(?i)(users[\\/])(?!steamuser|public)[^\\/\r\n"']+""") to "$1<user>",
    )

    /** [names] are the player's own where the app knows them, such as a store's account name: they go wherever they stand. */
    fun of(text: String, names: Collection<String> = emptyList()): String {
        // Shorter ones, and the one every install has, would spoil every line.
        val own = names.map(String::trim).filter { it.length >= 3 && !it.equals("steamuser", true) && !it.equals("public", true) }
            .sortedByDescending { it.length }
            .map { Regex("""(?<![\p{L}\p{N}])${Regex.escape(it)}(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE) to "<name>" }
        // First the other rules, so that an address with the name in it goes as a whole.
        return (rules + own).fold(text) { out, (pattern, by) -> pattern.replace(out, by) }
    }
}
