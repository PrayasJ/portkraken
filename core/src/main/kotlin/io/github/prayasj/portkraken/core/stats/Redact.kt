package io.github.prayasj.portkraken.core.stats

/** Takes out of a log what could say who a player is, before they look it over and send it. */
object Redact {
    private val rules = listOf(
        // Addresses of people and of machines.
        Regex("""[\w.+-]+@[\w-]+(\.[\w-]+)+""") to "<email>",
        Regex("""\b(\d{1,3}\.){3}\d{1,3}\b""") to "<ip>",
        // Steam's number for an account.
        Regex("""\b7656119\d{10}\b""") to "<steam id>",
        // Keys and tokens.
        Regex("""\beyJ[\w-]+\.[\w-]+\.[\w-]*""") to "<token>",
        Regex("""\b[A-Fa-f0-9]{32,}\b""") to "<key>",
        Regex("""(?i)\b(token|password|passwd|secret|ticket|account|username|persona)(["']?\s*[=:]\s*["']?)[^\s"',;&]+""") to "$1$2<removed>",
        // Folders on the shared storage are named by the player.
        Regex("""(/storage/[\w-]+(/emulated/\d+)?|/sdcard|Z:\\storage)[^\r\n"':]*""") to "<storage path>",
        // A Windows user folder, but for the one every install has.
        Regex("""(?i)(users[\\/])(?!steamuser|public)[^\\/\r\n"']+""") to "$1<user>",
    )

    fun of(text: String): String = rules.fold(text) { out, (pattern, by) -> pattern.replace(out, by) }
}
