package io.github.prayasj.portkraken.core.frontend

/**
 * The text of the files that put a PC game into a frontend. Each game is a small file holding its
 * `portkraken://` link. Whatever the player already has in a shared config file is kept.
 */
object FrontendFiles {
    const val EXTENSION = ".portkraken"

    /** ES-DE's system folder for these games. Not "pc", which is ES-DE's own DOS system. */
    const val SYSTEM = "portkraken"

    const val PEGASUS_METADATA = "portkraken.metadata.pegasus.txt"

    /** [title] as a file name without extension. */
    fun fileName(title: String): String =
        title.replace(Regex("""[\\/:*?"<>|\u0000-\u001f]"""), " ").replace(Regex("\\s+"), " ")
            .trim().trimStart('.').take(100).trim().ifEmpty { "Game" }

    private fun xml(text: String) = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** ES-DE's es_systems.xml with our system in it; null when [existing] isn't a file we can add to. */
    fun esSystems(existing: String?, gamesPath: String): String? = merge(
        existing, "systemList", "system", SYSTEM,
        """
        |    <system>
        |        <name>$SYSTEM</name>
        |        <fullname>PortKraken PC games</fullname>
        |        <path>${xml(gamesPath)}</path>
        |        <extension>$EXTENSION</extension>
        |        <command label="PortKraken">%EMULATOR_PORTKRAKEN% %ACTION%=android.intent.action.VIEW %DATA%=%INJECT%=%ROM%</command>
        |        <platform>pc</platform>
        |        <theme>pc</theme>
        |    </system>
        """.trimMargin(),
    ) { block -> "<name>$SYSTEM</name>" in block }

    /** ES-DE's es_find_rules.xml with the way to PortKraken's [component] (package/activity) in it. */
    fun esFindRules(existing: String?, component: String): String? = merge(
        existing, "ruleList", "emulator", "PORTKRAKEN",
        """
        |    <emulator name="PORTKRAKEN">
        |        <rule type="androidpackage">
        |            <entry>${xml(component)}</entry>
        |        </rule>
        |    </emulator>
        """.trimMargin(),
    ) { block -> "name=\"PORTKRAKEN\"" in block }

    private fun merge(existing: String?, root: String, tag: String, id: String, block: String, ours: (String) -> Boolean): String? {
        if (existing.isNullOrBlank()) return "<?xml version=\"1.0\"?>\n<$root>\n$block\n</$root>\n"
        val old = Regex("""[ \t]*<$tag[\s>].*?</$tag>""", RegexOption.DOT_MATCHES_ALL).findAll(existing).firstOrNull { ours(it.value) }
        if (old != null) return existing.replaceRange(old.range, block)
        val end = existing.lastIndexOf("</$root>")
        if (end < 0) return null
        return existing.substring(0, end) + block + "\n" + existing.substring(end)
    }

    /** Pegasus's metadata file with the game [title], started by [component] with [link]. */
    fun pegasus(existing: String?, title: String, file: String, component: String, link: String): String {
        val header = "collection: PortKraken\nshortname: $SYSTEM\nextension: ${EXTENSION.removePrefix(".")}"
        val games = existing.orEmpty().split(Regex("\n\\s*\n")).map { it.trim() }
            .filter { block -> block.startsWith("game:") && block.lines().none { it == "file: $file" } }
        val game = "game: ${title.replace(Regex("[\r\n]+"), " ")}\nfile: $file\n" +
            "launch: am start --user 0 -a android.intent.action.VIEW -n $component -d $link"
        return (listOf(header) + games + game).joinToString("\n\n", postfix = "\n")
    }
}
