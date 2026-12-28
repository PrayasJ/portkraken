package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.cheats.CheatAddress
import io.github.prayasj.portkraken.core.cheats.CheatTable
import io.github.prayasj.portkraken.core.cheats.GameMemory
import io.github.prayasj.portkraken.core.cheats.ValueFinder
import io.github.prayasj.portkraken.core.cheats.ValueKind
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

class CheatsTest {
    private class Fake(size: Int, override val pointer: Int = 8) : GameMemory {
        val base = 0x10000L
        val data = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        override fun places() = listOf(base until base + data.capacity() / 2, base + data.capacity() / 2 until base + data.capacity())
        override fun read(at: Long, into: ByteArray, length: Int): Int {
            val from = (at - base).toInt()
            if (at < base || from >= data.capacity()) return 0
            val n = minOf(length, data.capacity() - from)
            System.arraycopy(data.array(), from, into, 0, n)
            return n
        }
        override fun write(at: Long, bytes: ByteArray) = System.arraycopy(bytes, 0, data.array(), (at - base).toInt(), bytes.size)
        override fun module(name: String) = base.takeIf { name.equals("Game.exe", true) }
    }

    @Test fun `a number is found once it changes`() {
        val game = Fake(3 shl 20)
        for (at in listOf(400, 80_000, 2_000_000)) game.data.putInt(at, 100)
        val finder = ValueFinder(game)
        assertTrue(finder.first(ValueKind.INT, "100"))
        assertEquals(3, finder.count)
        game.data.putInt(80_000, 95)
        assertTrue(finder.next(ValueFinder.Next.LESS))
        assertEquals(listOf(game.base + 80_000), finder.found(10))
        assertTrue(finder.next(ValueFinder.Next.SAME))
        assertEquals(1, finder.count)
        assertTrue(finder.next(ValueFinder.Next.EXACT, "96"))
        assertEquals(0, finder.count)
    }

    @Test fun `a fraction the game doesn't show still fits`() {
        val game = Fake(4096)
        game.data.putFloat(64, 57.3f)
        val finder = ValueFinder(game)
        finder.first(ValueKind.FLOAT, "57")
        assertEquals(listOf(game.base + 64), finder.found(5))
        finder.first(ValueKind.FLOAT, "57.1")
        assertEquals(0, finder.count)
        assertFalse(finder.first(ValueKind.INT, "abc"))
    }

    @Test fun `far too many places are cut short`() {
        val finder = ValueFinder(Fake(20 shl 20))
        finder.first(ValueKind.INT, "0")
        assertTrue(finder.cut)
        assertEquals(4_000_000, finder.count)
    }

    @Test fun `numbers as the game keeps them`() {
        assertContentEquals(byteArrayOf(-1, 0), ValueKind.SHORT.write("255"))
        assertContentEquals(byteArrayOf(-1), ValueKind.BYTE.write("-1"))
        assertNull(ValueKind.BYTE.write("256"))
        assertEquals("1.5", ValueKind.FLOAT.text(ValueKind.FLOAT.write("1,5")!!))
        assertEquals("-7", ValueKind.INT.text(ValueKind.INT.write("-7")!!))
    }

    @Test fun `addresses as tables write them`() {
        assertEquals(CheatAddress("Game.exe", 0x1A2B), CheatAddress.parse("\"Game.exe\"+1A2B"))
        assertEquals(CheatAddress("Unity Player.dll", 0x18), CheatAddress.parse("Unity Player.dll+20-8"))
        assertEquals(CheatAddress(at = 0x7FF0), CheatAddress.parse("7FF0"))
        assertEquals(CheatAddress(at = 16, fromParent = true), CheatAddress.parse("+10"))
        assertNull(CheatAddress.parse("pPlayer+10"))
        assertNull(CheatAddress.parse("\"pPlayer\"+10"))
    }

    private val table = """<?xml version="1.0" encoding="utf-8"?>
        <CheatTable CheatEngineTableVersion="42"><CheatEntries>
          <CheatEntry><ID>0</ID><Description>"Player"</Description><GroupHeader>1</GroupHeader><CheatEntries>
            <CheatEntry><Description>"Health"</Description><VariableType>Float</VariableType><Address>"Game.exe"+100</Address><Offsets><Offset>18</Offset><Offset>8</Offset></Offsets><CheatEntries>
              <CheatEntry><Description>"Armour"</Description><VariableType>4 Bytes</VariableType><Address>+4</Address></CheatEntry>
            </CheatEntries></CheatEntry>
            <CheatEntry><Description>"God mode"</Description><VariableType>Auto Assembler Script</VariableType><AssemblerScript>[ENABLE]</AssemblerScript></CheatEntry>
          </CheatEntries></CheatEntry>
        </CheatEntries></CheatTable>"""

    @Test fun `a table's values, through its pointers`() {
        val t = CheatTable.parse(table)!!
        assertEquals(listOf("Player" to 0, "Health" to 1, "Armour" to 2, "God mode" to 1), t.entries.map { it.name to it.depth })
        assertEquals(2 to 1, t.values to t.scripts)
        val game = Fake(8192)
        // Game.exe+100 -> A; A+8 -> B; the health is at B+18.
        game.data.putLong(0x100, game.base + 0x400)
        game.data.putLong(0x408, game.base + 0x800)
        assertEquals(game.base + 0x818, ValueFinder.resolve(game, t, t.entries[1]))
        assertEquals(game.base + 0x81C, ValueFinder.resolve(game, t, t.entries[2]))
        game.data.putLong(0x408, 0)
        assertNull(ValueFinder.resolve(game, t, t.entries[2]))
    }

    @Test fun `what isn't a table`() {
        assertNull(CheatTable.parse("hello"))
        assertNull(CheatTable.parse("<other/>"))
        assertNull(CheatTable.parse("<!DOCTYPE x [<!ENTITY a SYSTEM \"file:///etc/passwd\">]><CheatTable>&a;</CheatTable>"))
    }
}
