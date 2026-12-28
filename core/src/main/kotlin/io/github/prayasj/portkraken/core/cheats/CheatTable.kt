package io.github.prayasj.portkraken.core.cheats

import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.ParserConfigurationException
import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXException

/** The kinds of numbers a game keeps, little end first. */
enum class ValueKind(val bytes: Int, val label: String) {
    BYTE(1, "Byte"), SHORT(2, "2 bytes"), INT(4, "4 bytes"), LONG(8, "8 bytes"), FLOAT(4, "Float"), DOUBLE(8, "Double");

    /** What [text] is in the game's memory; null when it isn't such a number. */
    fun write(text: String): ByteArray? {
        val t = text.trim().replace(',', '.')
        val out = ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN)
        when (this) {
            FLOAT -> out.putFloat(t.toFloatOrNull()?.takeIf { it.isFinite() } ?: return null)
            DOUBLE -> out.putDouble(t.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null)
            else -> {
                val n = t.toLongOrNull() ?: return null
                // With and without a sign.
                if (this != LONG && n !in -(1L shl (bytes * 8 - 1)) until (1L shl (bytes * 8))) return null
                for (i in 0 until bytes) out.put((n shr (8 * i)).toByte())
            }
        }
        return out.array()
    }

    /** The number at [at] in [data], as one that is easy to compare. Whole numbers of 8 bytes lose a little when they are huge. */
    fun number(data: ByteBuffer, at: Int): Double = when (this) {
        BYTE -> (data.get(at).toInt() and 0xff).toDouble()
        SHORT -> data.getShort(at).toDouble()
        INT -> data.getInt(at).toDouble()
        LONG -> data.getLong(at).toDouble()
        FLOAT -> data.getFloat(at).toDouble()
        DOUBLE -> data.getDouble(at)
    }

    fun text(data: ByteArray): String {
        val b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        return when (this) {
            LONG -> b.getLong(0).toString()
            FLOAT -> "%.3f".format(java.util.Locale.ROOT, b.getFloat(0)).trimEnd('0').trimEnd('.')
            DOUBLE -> "%.3f".format(java.util.Locale.ROOT, b.getDouble(0)).trimEnd('0').trimEnd('.')
            else -> number(b, 0).toLong().toString()
        }
    }
}

/**
 * Where a value is: in the program or library [module] from its start, or from the value above it in the table when
 * [fromParent], or at a plain address. Each of [offsets] then follows a pointer, in this order.
 */
data class CheatAddress(val module: String = "", val at: Long = 0, val fromParent: Boolean = false, val offsets: List<Long> = emptyList()) {
    companion object {
        /** As tables write it: `"Game.exe"+1A2B`, `Game.exe+1A2B-8`, `+10`, `1A2B3C4D`. */
        fun parse(text: String, offsets: List<Long> = emptyList()): CheatAddress? {
            val t = text.trim()
            if (t.isEmpty()) return null
            if (t[0] == '+' || t[0] == '-') return CheatAddress(at = sum(t) ?: return null, fromParent = true, offsets = offsets)
            val quoted = Regex("^\"([^\"]{1,200})\"(.*)$").find(t)
            val (name, rest) = when {
                quoted != null -> quoted.groupValues[1] to quoted.groupValues[2]
                else -> Regex("^([^+\"]+?\\.(?:exe|dll|bin))(.*)$", RegexOption.IGNORE_CASE).find(t)?.let { it.groupValues[1] to it.groupValues[2] } ?: ("" to "+$t")
            }
            // A name that isn't a file is a symbol that a script would set.
            if (quoted != null && '.' !in name) return null
            return CheatAddress(name, if (rest.isBlank()) 0 else sum(rest) ?: return null, offsets = offsets)
        }

        /** Of numbers in base 16, each with its sign. */
        fun sum(text: String): Long? {
            val t = text.replace(" ", "")
            if (!Regex("([+-](0x)?[0-9a-fA-F]{1,16})+").matches(t)) return null
            return Regex("([+-])(?:0x)?([0-9a-fA-F]+)").findAll(t).sumOf { (it.groupValues[2].toULongOrNull(16)?.toLong() ?: return null) * if (it.groupValues[1] == "-") -1 else 1 }
        }
    }
}

/** One line of a table. A heading has no [kind]; [script] marks what only Cheat Engine itself can do. */
data class CheatEntry(val name: String, val depth: Int, val kind: ValueKind? = null, val address: CheatAddress? = null, val script: Boolean = false, /** The entry that its address counts from. */ val parent: Int = -1)

/** A table made with Cheat Engine: the values and pointers in it. Scripts are kept as names only. */
data class CheatTable(val entries: List<CheatEntry>) {
    val values: Int get() = entries.count { it.address != null }
    val scripts: Int get() = entries.count { it.script }

    companion object {
        private const val MOST = 5000

        fun parse(text: String): CheatTable? {
            // Nothing in a table needs one, and it could name other files.
            if (text.contains("<!DOCTYPE", ignoreCase = true) || text.contains("<!ENTITY", ignoreCase = true)) return null
            val root = try {
                DocumentBuilderFactory.newInstance().apply { isExpandEntityReferences = false }.newDocumentBuilder().parse(InputSource(StringReader(text.removePrefix("\uFEFF")))).documentElement
            } catch (_: SAXException) { return null } catch (_: ParserConfigurationException) { return null }
            if (root.tagName != "CheatTable") return null
            val all = ArrayList<CheatEntry>()
            root.child("CheatEntries")?.let { read(it, 0, -1, all) }
            return CheatTable(all)
        }

        private fun read(list: Element, depth: Int, parent: Int, into: MutableList<CheatEntry>) {
            if (depth > 20) return
            for (entry in list.children("CheatEntry")) {
                if (into.size >= MOST) return
                val name = entry.text("Description").trim().removeSurrounding("\"").take(200)
                val type = entry.text("VariableType")
                val kind = when (type) {
                    "Byte" -> ValueKind.BYTE; "2 Bytes" -> ValueKind.SHORT; "4 Bytes" -> ValueKind.INT; "8 Bytes" -> ValueKind.LONG
                    "Float" -> ValueKind.FLOAT; "Double" -> ValueKind.DOUBLE; else -> null
                }
                // The last one written is followed first.
                val offsets = entry.child("Offsets")?.children("Offset").orEmpty().map { CheatAddress.sum(it.textContent.trim().let { t -> if (t.startsWith("-") || t.startsWith("+")) t else "+$t" }) }.reversed()
                val address = if (kind == null || offsets.any { it == null }) null else CheatAddress.parse(entry.text("Address"), offsets.filterNotNull())
                into += CheatEntry(name, depth, kind.takeIf { address != null }, address, script = type == "Auto Assembler Script" || entry.child("AssemblerScript") != null, parent = parent)
                val me = into.lastIndex
                entry.child("CheatEntries")?.let { read(it, depth + 1, if (address != null) me else parent, into) }
            }
        }

        private fun Element.children(name: String): List<Element> = (0 until childNodes.length).mapNotNull { childNodes.item(it) as? Element }.filter { it.tagName == name }
        private fun Element.child(name: String): Element? = children(name).firstOrNull()
        private fun Element.text(name: String): String = child(name)?.textContent.orEmpty()
    }
}
