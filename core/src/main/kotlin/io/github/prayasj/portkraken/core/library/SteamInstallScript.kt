package io.github.prayasj.portkraken.core.library

import java.io.File

/**
 * The registry entries a Steam game's install scripts (`installscript*.vdf`) ask for, which Steam for Windows
 * writes when it installs the game. Older games don't start, or lose their language, without them. The programs
 * such a script runs are not run: what a game misses of Microsoft's is found out by [PcNeeds].
 */
object SteamInstallScript {
    fun of(game: File): PcSetting? {
        val scripts = game.walkTopDown().maxDepth(2)
            .filter { it.isFile && it.name.startsWith("installscript", true) && it.extension.equals("vdf", true) && it.length() < 1 shl 20 }
            .sortedBy { it.path }.take(8).toList()
        val keys = LinkedHashMap<String, Map<String, String>>()
        for (script in scripts) runCatching { registry(script.readText()) }.getOrNull()?.forEach { (key, values) -> keys[key] = keys[key].orEmpty() + values }
        return keys.takeIf { it.isNotEmpty() }?.let { PcSetting(registry = it) }
    }

    /** Key to its values, as [PcSetting.registry] takes them. */
    fun registry(text: String): Map<String, Map<String, String>> {
        val tokens = TOKEN.findAll(text).filterNot { it.value.startsWith("//") }.map { it.value }.iterator()
        fun block(depth: Int): Map<String, Any> {
            val map = LinkedHashMap<String, Any>()
            while (tokens.hasNext()) {
                val name = tokens.next()
                if (name == "}" || !tokens.hasNext()) break
                val value = tokens.next()
                map[unquote(name).lowercase() + "\u0000" + unquote(name)] = if (value == "{" && depth < 12) block(depth + 1) else unquote(value)
            }
            return map
        }
        fun Any?.entries() = (this as? Map<*, *>).orEmpty().map { (it.key as String).substringAfter('\u0000') to it.value!! }
        fun Any?.child(name: String) = entries().firstOrNull { it.first.equals(name, true) }?.second

        val found = LinkedHashMap<String, Map<String, String>>()
        for ((key, kinds) in block(0).entries.firstOrNull { it.key.startsWith("installscript\u0000") }?.value.child("Registry").entries()) {
            val hive = when (key.substringBefore('\\').uppercase()) {
                "HKEY_LOCAL_MACHINE", "HKLM" -> "HKLM"
                "HKEY_CURRENT_USER", "HKCU" -> "HKCU"
                else -> continue
            }
            val path = key.substringAfter('\\', "").trim('\\')
            if (path.isEmpty()) continue
            val values = LinkedHashMap<String, String>()
            for ((kind, dword) in listOf("string" to false, "dword" to true)) {
                val block = kinds.child(kind)
                // Values for every language, then those for English.
                for ((name, value) in block.entries() + block.child("english").entries()) {
                    if (value !is String || name.isEmpty() || name.equals("(Default)", true)) continue
                    if (dword) value.toLongOrNull()?.let { values[name] = "dword:%08x".format(it.toInt()) }
                    else value.replace("%INSTALLDIR%", "\${install}", true).takeIf { '%' !in it }?.let { values[name] = it }
                }
            }
            if (values.isEmpty()) continue
            found["$hive\\$path"] = values
            // Steam writes these as a 32-bit program does, which a 64-bit Windows keeps apart.
            if (hive == "HKLM" && path.startsWith("Software\\", true) && !path.contains("Wow6432Node", true)) {
                found["HKLM\\Software\\Wow6432Node\\${path.substringAfter('\\')}"] = values
            }
        }
        return found
    }

    private val TOKEN = Regex("""//[^\n]*|"(?:\\.|[^"\\])*"|[{}]|[^\s{}"]+""")
    private val ESCAPE = Regex("""\\(.)""")
    private fun unquote(token: String) = if (token.startsWith("\"")) ESCAPE.replace(token.drop(1).dropLast(1)) { it.groupValues[1] } else token
}
