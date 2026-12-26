package io.github.prayasj.portkraken.core.library

import java.io.File

/**
 * A game's own Windows folder, while nothing runs in it: writes what a [PcSetting] asks for.
 * [install] is the game's folder; Wine shows this device's files as drive Z.
 */
class WindowsFolder(private val prefix: File, private val install: File) {
    private val driveC = File(prefix, "drive_c")

    fun apply(setting: PcSetting) {
        for (folder in setting.delete) inside(driveC, folder)?.takeIf { it != driveC }?.deleteRecursively()
        for ((path, text) in setting.files) {
            val file = file(path) ?: continue
            if (!file.exists()) write(file, text)
        }
        for (ini in setting.ini) {
            val file = file(ini.path) ?: continue
            if (!file.isFile && !ini.create) continue
            val old = if (file.isFile) file.readText(Charsets.ISO_8859_1) else ""
            val new = withValues(old, ini.section, ini.values)
            if (new != old) write(file, new)
        }
        val keys = setting.registry.entries.groupBy { if (hive(it.key) == USER) "user.reg" else "system.reg" }
        for ((name, wanted) in keys) {
            val file = File(prefix, name)
            if (!file.isFile) continue
            val old = file.readText(Charsets.ISO_8859_1)
            val new = wanted.fold(old) { text, (key, values) -> withKey(text, key, values.mapValues { fill(it.value) }) }
            if (new != old) write(file, new)
        }
    }

    private fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        val part = File(file.path + ".part")
        part.writeText(text, Charsets.ISO_8859_1)
        if (!part.renameTo(file)) part.delete()
    }

    private fun fill(value: String) = value.replace("\${install}", "Z:" + install.path.replace('/', '\\'))

    private fun file(path: String): File? = when {
        path.startsWith("\${install}/") -> inside(install, path.substringAfter('/'))
        path.startsWith("\${user}/") -> inside(File(driveC, "users/steamuser"), path.substringAfter('/'))
        path.startsWith("\${drive_c}/") -> inside(driveC, path.substringAfter('/'))
        else -> null
    }

    /** [path] under [root], taking what is there whatever its capitals: Windows games mix them. */
    private fun inside(root: File, path: String): File? {
        var at = root
        for (part in path.split('/').filter { it.isNotEmpty() }) {
            if (part == "..") return null
            val exact = File(at, part)
            at = if (exact.exists()) exact else at.listFiles()?.firstOrNull { it.name.equals(part, ignoreCase = true) } ?: exact
        }
        return at
    }

    companion object {
        private const val USER = "HKCU"
        private fun hive(key: String) = when (key.substringBefore('\\')) {
            "HKCU", "HKEY_CURRENT_USER" -> USER
            else -> "HKLM"
        }

        /** Sets [values] in one section of an ini file, and leaves everything else as it is. */
        fun withValues(text: String, section: String, values: Map<String, String>): String {
            val end = if ("\r\n" in text) "\r\n" else "\n"
            val lines = text.split("\n").map { it.removeSuffix("\r") }.toMutableList()
            if (lines.last().isEmpty()) lines.removeAt(lines.lastIndex)
            var start = 0
            if (section.isNotEmpty()) {
                start = lines.indexOfFirst { it.trim().equals("[$section]", ignoreCase = true) } + 1
                if (start == 0) {
                    lines += "[$section]"
                    start = lines.size
                }
            }
            for ((name, value) in values) {
                val stop = (start until lines.size).firstOrNull { lines[it].trimStart().startsWith("[") } ?: lines.size
                val at = (start until stop).firstOrNull { '=' in lines[it] && lines[it].substringBefore('=').trim().equals(name, ignoreCase = true) }
                if (at == null) lines.add((start until stop).lastOrNull { lines[it].isNotBlank() }?.plus(1) ?: start, "$name=$value")
                else if (lines[at].substringAfter('=').trim() != value) lines[at] = lines[at].substringBefore('=') + "=" + (if (lines[at].substringAfter('=').startsWith(" ")) " " else "") + value
            }
            return lines.joinToString(end, postfix = end)
        }

        /** Adds the [values] that [key] doesn't have to one of Wine's registry files. Wine joins a key that comes twice. */
        fun withKey(text: String, key: String, values: Map<String, String>): String {
            // The current control set is a link in there.
            val path = key.substringAfter('\\').replace(Regex("""^System\\CurrentControlSet""", RegexOption.IGNORE_CASE)) { "System\\ControlSet001" }
            val head = "[" + escape(path) + "]"
            val have = HashSet<String>()
            var here = false
            for (line in text.lineSequence()) {
                if (line.startsWith("[")) here = line.startsWith(head, ignoreCase = true)
                else if (here && line.startsWith("\"")) have += line.substring(1).substringBefore("\"=").lowercase()
            }
            val missing = values.filterKeys { escape(it).lowercase() !in have }
            if (missing.isEmpty()) return text
            val lines = missing.entries.joinToString("\n") { (name, value) -> "\"${escape(name)}\"=" + if (value.startsWith("dword:")) value else "\"${escape(value)}\"" }
            return text.trimEnd('\n') + "\n\n$head\n$lines\n"
        }

        private fun escape(text: String) = buildString {
            for (c in text) when {
                c == '\\' || c == '"' -> append('\\').append(c)
                c.code in 32..126 -> append(c)
                else -> append("\\x%04x".format(c.code))
            }
        }
    }
}
