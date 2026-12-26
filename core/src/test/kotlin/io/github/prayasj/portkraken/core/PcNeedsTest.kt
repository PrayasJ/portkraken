package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcNeeds
import io.github.prayasj.portkraken.core.library.PcOutlook
import io.github.prayasj.portkraken.core.library.PcProgram
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PcNeedsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val known = setOf("d3dx9_43", "d3dx9", "d3dcompiler_47", "vcrun14", "mfc42", "mono")
    private val windows = setOf("kernel32", "user32", "d3d9", "d3d11", "msvcr100", "openal32")

    /** The smallest program with one section, which has the tables of the libraries it loads. */
    private fun program(vararg loads: String, later: List<String> = emptyList(), net: Boolean = false, wide: Boolean = true): ByteArray {
        val b = ByteBuffer.allocate(8192).order(ByteOrder.LITTLE_ENDIAN)
        b.putShort(0, 0x5a4d); b.putInt(60, 128)
        b.putInt(128, 0x4550); b.putShort(134, 1)
        val size = if (wide) 240 else 224
        b.putShort(148, size.toShort()); b.putShort(152, if (wide) 0x20b else 0x10b)
        val tables = 152 + if (wide) 112 else 96
        b.putInt(tables - 4, 16)
        val section = 152 + size
        b.putInt(section + 8, 7000); b.putInt(section + 12, 0x1000); b.putInt(section + 16, 7168); b.putInt(section + 20, 1024)
        fun address(place: Int) = place - 1024 + 0x1000
        var text = 4096
        fun name(n: String): Int { val at = text; n.toByteArray().forEachIndexed { i, c -> b.put(at + i, c) }; text += n.length + 1; return address(at) }
        if (loads.isNotEmpty()) { b.putInt(tables + 8, address(1024)); loads.forEachIndexed { i, n -> b.putInt(1024 + i * 20 + 12, name(n)) } }
        if (later.isNotEmpty()) { b.putInt(tables + 13 * 8, address(2048)); later.forEachIndexed { i, n -> b.putInt(2048 + i * 32 + 4, name(n)) } }
        if (net) b.putInt(tables + 14 * 8, address(3000))
        return b.array()
    }

    private fun game(vararg files: Pair<String, ByteArray>): File = tmp.newFolder().also { dir -> files.forEach { (n, b) -> File(dir, n).apply { parentFile.mkdirs() }.writeBytes(b) } }
    private fun needs(dir: File, vararg programs: String) = PcNeeds.of(dir, programs.map { File(dir, it) }, known, windows)

    @Test fun `the libraries of a program are read`() {
        for (wide in listOf(true, false)) {
            val dir = game("a.exe" to program("KERNEL32.dll", "D3DX9_43.dll", later = listOf("d3d11.dll"), wide = wide))
            val p = PcProgram.read(File(dir, "a.exe"))!!
            assertEquals(setOf("kernel32.dll", "d3dx9_43.dll"), p.libraries)
            assertEquals(setOf("d3d11.dll"), p.later)
            assertEquals(false, p.net)
        }
    }

    @Test fun `what is no program, or damaged, is no trouble`() {
        val good = program("d3dx9_43.dll", later = listOf("d3d11.dll"))
        val dir = game("a.exe" to ByteArray(0), "b.exe" to "hello".toByteArray(), "c.exe" to ByteArray(9000) { 0x4d })
        for (n in listOf("a.exe", "b.exe", "c.exe", "none.exe")) assertNull(PcProgram.read(File(dir, n)))
        val random = kotlin.random.Random(3)
        val file = File(dir, "d.exe")
        repeat(400) {
            val bad = good.copyOf(if (it % 4 == 0) random.nextInt(good.size) else good.size)
            repeat(6) { if (bad.isNotEmpty()) bad[random.nextInt(minOf(bad.size, 3100))] = random.nextInt().toByte() }
            file.writeBytes(bad)
            PcNeeds.of(dir, listOf(file), known, windows)
        }
    }

    @Test fun `a game gets the parts it loads and doesn't bring`() {
        val dir = game("game.exe" to program("d3d9.dll", "d3dx9_43.dll", "VCRUNTIME140_1.dll", "engine.dll", "api-ms-win-crt-heap-l1-1-0.dll"), "Engine.dll" to program("D3DCOMPILER_47.dll", "mfc42u.dll"))
        assertEquals(PcNeeds(setOf("d3dx9_43", "vcrun14", "d3dcompiler_47", "mfc42"), listOf("DirectX 9", "Visual C++")), needs(dir, "game.exe"))
        File(dir, "d3dcompiler_47.dll").writeBytes(program("kernel32.dll"))
        assertEquals(setOf("d3dx9_43", "vcrun14", "mfc42"), needs(dir, "game.exe").parts)
        // One that only comes in a bundle.
        assertEquals(setOf("d3dx9"), needs(game("a.exe" to program("d3dx9_30.dll")), "a.exe").parts)
    }

    @Test fun `NET is told by the program itself, or by one that loads it`() {
        assertEquals(PcNeeds(setOf("mono", "vcrun14"), listOf("Visual C++", ".NET")), needs(game("a.exe" to program("mscoree.dll", net = true), "native.dll" to program("msvcp140.dll")), "a.exe"))
        assertEquals(setOf("mono"), needs(game("a.exe" to program("mscoree.dll")), "a.exe").parts)
        // A .NET library beside an ordinary program, as Unity has them, says nothing.
        assertEquals(emptySet(), needs(game("a.exe" to program("user32.dll"), "b.dll" to program("mscoree.dll", net = true)), "a.exe").parts)
    }

    @Test fun `PhysX is fetched when a game brings only its loader`() {
        val all = known + "physx"
        val dir = game("a.exe" to program("PhysXLoader.dll"), "PhysXLoader.dll" to program("kernel32.dll"))
        assertEquals(PcNeeds(setOf("physx"), listOf("PhysX")), PcNeeds.of(dir, listOf(File(dir, "a.exe")), all, windows))
        File(dir, "PhysXCore.dll").writeBytes(program("kernel32.dll"))
        assertEquals(emptySet(), PcNeeds.of(dir, listOf(File(dir, "a.exe")), all, windows).parts)
    }

    @Test fun `old sound libraries are for the games known to need them only`() {
        val dir = game("b.exe" to program("dsound.dll", "dplayx.dll"))
        assertEquals(emptySet(), PcNeeds.of(dir, listOf(File(dir, "b.exe")), known + setOf("dsound", "directplay"), windows).parts)
    }

    @Test fun `what nobody has is named, unless the game has it somewhere`() {
        val dir = game("bin/a.exe" to program("xlive.dll", "strange.dll", "other.dll", later = listOf("maybe.dll")), "lib/other.dll" to program())
        assertEquals(listOf("Games for Windows Live", "strange.dll"), needs(dir, "bin/a.exe").missing)
        // What only an add-on lacks doesn't keep the game from starting, but what a needed library lacks does.
        val addOn = game("a.exe" to program("mscoree.dll", net = true), "side.dll" to program("strange.dll"))
        assertEquals(emptyList(), needs(addOn, "a.exe").missing)
        val late = game("a.exe" to program("one.dll", later = listOf("two.dll")), "one.dll" to program("two.dll"), "two.dll" to program("strange.dll"))
        assertEquals(listOf("strange.dll"), needs(late, "a.exe").missing)
        // Without the engine nothing can be said.
        assertTrue(PcNeeds.of(dir, listOf(File(dir, "bin/a.exe")), known, emptySet()).missing.isEmpty())
    }

    @Test fun `the page says what the files say, after what is known`() {
        val read = PcNeeds(setOf("mono"), listOf(".NET"))
        assertEquals(PcOutlook(PcOutlook.Kind.GETS, listOf(".NET"), 40), PcOutlook.of(false, emptyList(), null, 40, read))
        assertNull(PcOutlook.of(false, emptyList(), null, 0, read))
        assertEquals(PcOutlook(PcOutlook.Kind.PARTS, listOf("strange.dll")), PcOutlook.of(false, emptyList(), null, 40, read.copy(missing = listOf("strange.dll"))))
        assertEquals(PcOutlook.Kind.RAN, PcOutlook.of(true, emptyList(), null, 40, read.copy(missing = listOf("strange.dll")))?.kind)
    }
}
