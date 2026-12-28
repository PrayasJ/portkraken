package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.ProgramBuild
import io.github.prayasj.portkraken.core.wand.WandCatalog
import io.github.prayasj.portkraken.core.wand.WandCheat.Control
import io.github.prayasj.portkraken.core.wand.WandGame
import io.github.prayasj.portkraken.core.wand.WandTrainer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.io.path.createTempFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WandTrainerTest {
    @Test fun `the catalogue keeps the games a store's game can be matched to`() {
        val catalog = WandCatalog.parse("""{"titles":{},"games":{
            "1":{"id":"1","correlationIds":["steam:10","uwp:X"],"flags":772,"versionPath":"A.exe","trainer":{"cheatCount":3,"supportedVersions":[5,6],"updatedAt":"u"}},
            "2":{"id":"2","correlationIds":["steam:10"],"flags":0,"trainer":{"cheatCount":9,"supportedVersions":[7]}},
            "3":{"id":"3","correlationIds":["epic:Wren"],"flags":12,"trainer":{"cheatCount":9}},
            "4":{"id":"4","correlationIds":["epic:Wren"],"trainer":{"cheatCount":2}},
            "5":{"id":"../5","correlationIds":["gog:1"],"trainer":{"cheatCount":2}},
            "6":{"id":"6","correlationIds":["gog:2"],"trainer":null},
            "7":7}}""")!!
        assertEquals(listOf("1", "2", "4"), catalog.games.map { it.id })
        assertEquals(listOf("steam:10"), catalog.games[0].stores)
        // The one made for the build that is here, else the one with the most.
        assertEquals("1", catalog.find("steam", "10", 6)?.id)
        assertEquals("2", catalog.find("steam", "10")?.id)
        assertEquals("4", catalog.find("epic", "Wren")?.id)
        assertNull(catalog.find("steam", "1"))
        assertNull(WandCatalog.parse("<html>"))
        assertEquals(catalog, WandCatalog.read(catalog.written()))
        assertNull(WandCatalog.read("{"))
    }

    @Test fun `the newest whole package is found`() {
        val list = "\uFEFFAA Wand-12.9.0-full.nupkg 5\r\nBB Wand-12.82.0-delta.nupkg 5\nCC Wand-12.80.1-full.nupkg 5\nDD ../Wand-99.0.0-full.nupkg 5\n"
        assertEquals("Wand-12.80.1-full.nupkg", WandCatalog.newestPackage(list))
        assertNull(WandCatalog.newestPackage("<html>"))
    }

    private val body = """{"trainer":{"loader":"trainerlib","loaderArgs":{"binaryUrl":"https://x/y","binaryHash":"${"Ab".repeat(32)}"},
        "brokenCheatUuids":["b"],"gameEvents":[{"key":"a_very_long_event_name_of_a_game"}],
        "blueprint":{"notes":" Read me ","config":{"activate":{"flags":3}},"cheats":[
        {"uuid":"a","name":"Health","category":"player","type":"toggle","target":"hp","args":[]},
        {"uuid":"b","name":"Broken","category":"player","type":"toggle","target":"br"},
        {"uuid":"c","name":"Gold","category":"stats","type":"number","target":"gold","args":{"min":0,"max":1000,"step":10,"button":"set"}},
        {"uuid":"d","name":"Low","category":"stats","type":"number","target":"low","args":{"default":-5,"max":10}},
        {"uuid":"e","name":"Speed","category":"game","type":"slider","target":"sp","args":{"min":0.1,"max":5,"step":0.1,"default":1}},
        {"uuid":"f","name":"Time","category":"game","type":"selection","target":"t","args":{"options":["Noon",2,{"label":"Night","value":3}]}},
        {"uuid":"g","name":"Scale","category":"game","type":"scalar","target":"sc","args":{"options":[1,0.75],"default":"0.75","postfix":"x"}},
        {"uuid":"h","name":"Add","category":"game","type":"incremental","target":"ad","args":{"options":[-10,5]}},
        {"uuid":"i","name":"Room","category":"game","type":"number","target":"r","instructions":"This mod is for information only. Changing it has no effect."},
        {"uuid":"j","name":"New","category":"game","type":"from-the-future","target":"n"},
        {"uuid":"k","name":"Save","category":"game","type":"button","target":"s"},
        {"uuid":"l","name":12.5e999,"category":"game","type":[]}, null]}}}"""

    @Test fun `every kind of cheat is read`() {
        val trainer = WandTrainer.parse(body)!!
        val by = trainer.cheats.associateBy { it.id }
        assertEquals(Control.Switch, by.getValue("a").control)
        assertEquals(Control.None(broken = true), by.getValue("b").control)
        assertEquals(Control.Number(0.0, 1000.0, 10.0, 0.0, slider = false, confirm = true, adds = false), by.getValue("c").control)
        assertEquals(0.0, assertIs<Control.Number>(by.getValue("d").control).start)
        assertTrue(assertIs<Control.Number>(by.getValue("e").control).slider)
        assertEquals(listOf("Noon" to 0.0, "2" to 1.0, "Night" to 2.0), assertIs<Control.Choice>(by.getValue("f").control).options)
        assertEquals(listOf("1x" to 1.0, "0.75x" to 0.75) to 0.75, assertIs<Control.Choice>(by.getValue("g").control).let { it.options to it.start })
        assertEquals(listOf("-10" to -10.0, "+5" to 5.0) to true, assertIs<Control.Choice>(by.getValue("h").control).let { it.options to it.adds })
        assertEquals(Control.Shown, by.getValue("i").control)
        assertEquals(Control.None(broken = false), by.getValue("j").control)
        assertEquals(Control.Press(1.0), by.getValue("k").control)
        assertEquals(listOf("player", "stats", "game"), trainer.groups.keys.toList())
        assertTrue(by.getValue("a").usable)
        assertFalse(by.getValue("i").usable || by.getValue("b").usable)
    }

    @Test fun `what runs it is only taken when it can be checked`() {
        val trainer = WandTrainer.parse(body)!!
        assertEquals("ab".repeat(32), trainer.file?.sha256)
        assertEquals(3L, trainer.how)
        assertEquals(listOf(true, false), listOf(trainer.runs, trainer.copy(how = 17).runs))
        assertEquals("" to "G.exe", trainer.program to WandTrainer.parse(body.replace("\"activate\"", "\"target\":{\"image\":\"G.exe\"},\"activate\""))!!.program)
        assertEquals("wm_event_a_very_long_event_name", trainer.variables.last())
        assertNull(WandTrainer.parse(body.replace("https://x", "http://x"))!!.file)
        assertNull(WandTrainer.parse(body.replace("\"trainerlib\"", "\"other\""))!!.file)
        assertNull(WandTrainer.parse(body.replace("AbAb", "../x"))!!.file)
        assertNull(WandTrainer.parse("""{"error":"x"}"""))
        assertEquals("/v3/games/7/trainer?gameVersions=5&locale=en-US&supportedLoaders=artifacts&v=3", WandTrainer.path(WandGame("7", emptyList()), 5))
    }

    @Test fun `a program says when it was built`() {
        val file = createTempFile().toFile().apply { deleteOnExit() }
        val bytes = ByteBuffer.allocate(0x100).order(ByteOrder.LITTLE_ENDIAN).putShort(0, 0x5A4D).putInt(0x3C, 0x80).putInt(0x80, 0x4550).putInt(0x88, 0xF0000001.toInt())
        file.writeBytes(bytes.array())
        assertEquals(0xF0000001L, ProgramBuild.of(file))
        assertFalse(ProgramBuild.isX64(file))
        file.writeBytes(bytes.putShort(0x84, 0x8664.toShort()).array())
        assertTrue(ProgramBuild.isX64(file))
        file.writeBytes(bytes.putInt(0x3C, 0x7FFFFFF0).array())
        assertEquals(0, ProgramBuild.of(file))
        file.writeText("MZ")
        assertEquals(0, ProgramBuild.of(file))
    }
}
