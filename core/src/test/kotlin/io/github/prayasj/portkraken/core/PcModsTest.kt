package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.PcMod
import io.github.prayasj.portkraken.core.library.PcMods
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PcModsTest {
    @get:Rule val temp = TemporaryFolder()
    private lateinit var game: File
    private lateinit var store: File
    private lateinit var mods: PcMods
    private lateinit var clean: Map<String, String>

    @Before fun put() {
        game = temp.newFolder("game")
        store = File(temp.root, "store")
        write(game, "Game.exe", "exe")
        write(game, "Data/Textures/Sky.dds", "blue")
        write(game, "Data/map.pak", "map")
        clean = all()
        mods = PcMods(game, store)
    }

    private fun write(dir: File, path: String, text: String) = File(dir, path).run { parentFile.mkdirs(); writeText(text) }
    private fun all() = game.walkTopDown().filter { it.isFile }.associate { it.relativeTo(game).path to it.readText() }
    private fun add(id: String, vararg files: Pair<String, String>, folder: String = "") {
        files.forEach { (path, text) -> write(mods.files(id), path, text) }
        mods.add(PcMod(id, "Mod $id", folder))
    }
    private fun on(vararg ids: String) = mods.set(mods.mods.map { it.copy(on = it.id in ids) })

    @Test fun `on and off again leaves the clean game`() {
        add("a", "data/textures/sky.dds" to "red", "New/deep/file.txt" to "new")
        assertEquals(clean, all())
        on("a")
        assertEquals(clean + ("Data/Textures/Sky.dds" to "red") + ("New/deep/file.txt" to "new"), all())
        on()
        assertEquals(clean, all())
        assertFalse(File(game, "New").exists())
    }

    @Test fun `the later mod wins and the order can change`() {
        add("a", "Data/map.pak" to "A", "a.txt" to "a")
        add("b", "map.pak" to "B", folder = "Data")
        on("a", "b")
        assertEquals("B", all()["Data/map.pak"])
        assertEquals(mapOf("data/map.pak" to listOf("Mod a", "Mod b")), mods.shared())
        mods.set(mods.mods.reversed())
        assertEquals("A", all()["Data/map.pak"])
        on("b")
        assertEquals(clean + ("Data/map.pak" to "B"), all())
        mods.remove("b")
        assertEquals(clean, all())
        assertEquals(listOf("a"), mods.mods.map { it.id })
    }

    @Test fun `after an update of the game its new files are the clean ones`() {
        add("a", "Data/map.pak" to "A", "Game.exe" to "patched")
        on("a")
        assertTrue(mods.fresh())
        write(game, "Data/map.pak", "map 2")
        assertFalse(mods.fresh())
        mods.apply()
        assertEquals("A", all()["Data/map.pak"])
        on()
        assertEquals(clean + ("Data/map.pak" to "map 2"), all())
    }

    @Test fun `it is all there in the next start of the app`() {
        add("a", "Data/map.pak" to "A")
        on("a")
        mods = PcMods(game, store)
        assertTrue(mods.fresh())
        on()
        assertEquals(clean, all())
    }

    @Test fun `stopped before a file was in place, nothing is lost`() {
        add("a", "Data/map.pak" to "A")
        on("a")
        // As if the last step hadn't happened yet.
        write(game, "Data/map.pak", "map")
        mods = PcMods(game, store)
        on()
        assertEquals(clean, all())
    }

    @Test fun `a folder outside the game is refused`() {
        add("a", "x" to "x")
        assertFailsWith<IllegalArgumentException> { mods.set(listOf(mods.mods[0].copy(folder = "../..", on = true))) }
        assertEquals(clean, all())
    }

    @Test fun `where a mod belongs`() {
        assertEquals("", PcMods.places(game, listOf("Data/map.pak", "readme.txt")).first())
        assertEquals("Data", PcMods.places(game, listOf("Textures/Sky.dds")).first())
        File(game, "Proj/Content/Paks").mkdirs()
        assertEquals("Proj/Content/Paks/~mods", PcMods.places(game, listOf("cool_P.pak")).first())
        assertEquals(listOf(""), PcMods.places(game, listOf("other.txt")))
    }

    @Test fun `loaders that stand in for a library of Windows`() =
        assertEquals(listOf("version", "winhttp"), PcMods.standIns(listOf("winhttp.dll", "BepInEx/core/0Harmony.dll", "bin/Version.dll")))

    @Test fun `a DirectDraw wrapper stands in, as a mod or brought by the game`() {
        assertEquals(listOf("ddraw"), PcMods.standIns(listOf("DDraw.dll")))
        fun folder(vararg files: String) = kotlin.io.path.createTempDirectory("brought").toFile().also { root ->
            files.forEach { java.io.File(root, it).apply { parentFile.mkdirs(); writeText("") } }
        }
        assertEquals(listOf("ddraw"), PcMods.brought(folder("KAIN.EXE", "DDRAW.DLL", "winmm.dll")))
        assertEquals(emptyList<String>(), PcMods.brought(folder("KAIN.EXE", "ddraw.ini")))
        assertEquals(listOf("winhttp"), PcMods.brought(folder("Game.exe", "winhttp.dll", "doorstop_config.ini")))
        assertEquals(listOf("version"), PcMods.brought(folder("Game.exe", "version.dll", "MelonLoader/a.dll")))
        assertEquals(listOf("dinput8"), PcMods.brought(folder("gta.exe", "dinput8.dll", "scripts/fix.asi")))
        assertEquals(listOf("dwmapi"), PcMods.brought(folder("Game.exe", "Pal/Binaries/Win64/Pal.exe", "Pal/Binaries/Win64/dwmapi.dll", "Pal/Binaries/Win64/ue4ss/UE4SS.dll")))
    }
}
