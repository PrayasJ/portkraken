package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.*
import io.github.prayasj.portkraken.core.library.ModRules.Undo
import java.time.Duration
import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PlayerDataTest {
    @Test fun `a mod's wrapping folder goes, and so does litter`() {
        val zip = listOf("Mod-1/", "Mod-1/data/a.pak", "Mod-1/readme.txt", "__MACOSX/Mod-1/._a", "Mod-1/.DS_Store")
        assertEquals(mapOf("Mod-1/data/a.pak" to "data/a.pak", "Mod-1/readme.txt" to "readme.txt"), ModRules.layout(zip, unwrap = true))
        assertEquals("Mod-1/readme.txt", ModRules.layout(zip, unwrap = false)!!["Mod-1/readme.txt"])
        assertEquals(mapOf("x/a" to "x/a", "b" to "b"), ModRules.layout(listOf("x/a", "b"), unwrap = true))
        assertEquals(mapOf("d\\a" to "a"), ModRules.layout(listOf("d\\a"), unwrap = true))
    }

    @Test fun `an archive that reaches outside is refused whole`() {
        listOf("../a", "/a", "C:/a", "a/../../b", "a\\..\\..\\b").forEach { assertNull(ModRules.layout(listOf("ok", it), true), it) }
        assertNull(ModRules.layout(listOf("A.pak", "a.PAK"), true))
        assertNull(ModRules.layout(listOf("only/"), true))
    }

    @Test fun `turning a mod off only touches what is still the mod's`() {
        val added = ModFile("a", "11"); val over = ModFile("b", "22", replaced = true)
        assertEquals(Undo.DELETE, ModRules.undo(added, "11"))
        assertEquals(Undo.LEAVE, ModRules.undo(added, "99"))
        assertEquals(Undo.LEAVE, ModRules.undo(added, null))
        assertEquals(Undo.PUT_BACK, ModRules.undo(over, "22"))
        assertEquals(Undo.PUT_BACK, ModRules.undo(over, null))
        assertEquals(Undo.LEAVE, ModRules.undo(over, "99"))
    }

    @Test fun `mods that want the same file clash, whatever its case`() {
        val on = Mod("1", "One", on = true, files = listOf(ModFile("Data/A.pak", "1")))
        assertEquals(listOf(on), ModRules.clashes(listOf("data/a.PAK"), listOf(on)))
        assertEquals(emptyList(), ModRules.clashes(listOf("data/b.pak"), listOf(on)))
        assertEquals(listOf(on), ModRules.decode(ModRules.encode(listOf(on))))
    }

    @Test fun `workshop links and numbers`() {
        assertEquals(123L, ModRules.workshopId(" 123 "))
        assertEquals(456L, ModRules.workshopId("https://steamcommunity.com/sharedfiles/filedetails/?id=456&searchtext="))
        assertEquals(456L, ModRules.workshopId("https://steamcommunity.com/workshop/filedetails/?l=en&id=456"))
        listOf("", "0", "abc", "https://example.com/?id=4").forEach { assertNull(ModRules.workshopId(it), it) }
    }

    @Test fun `downloads wait for what the player asked`() {
        val noon = LocalDateTime.of(2026, 12, 25, 12, 0)
        fun now(wifi: Boolean = true, power: Boolean = true, at: LocalDateTime = noon) = DownloadRules.Now(wifi, power, at)
        assertNull(DownloadRules().waitsFor(now(false, false)))
        assertEquals(DownloadRules.Wait.WIFI, DownloadRules(wifiOnly = true).waitsFor(now(wifi = false)))
        assertEquals(DownloadRules.Wait.CHARGER, DownloadRules(charging = true).waitsFor(now(power = false)))
        val night = DownloadRules(overnight = true)
        assertEquals(DownloadRules.Wait.NIGHT, night.waitsFor(now()))
        assertEquals(Duration.ofHours(11), night.untilNight(noon))
        listOf(23, 0, 6).forEach { assertNull(night.waitsFor(now(at = noon.withHour(it)))); assertEquals(Duration.ZERO, night.untilNight(noon.withHour(it))) }
        assertEquals(DownloadRules.Wait.NIGHT, night.waitsFor(now(at = noon.withHour(7))))
    }

    @Test fun `collections keep names apart`() {
        val all = listOf(PlayerCollection("1", "Couch co-op", listOf("a")))
        assertNull(PlayerCollections.cleanName(" couch  CO-OP ", all)); assertNull(PlayerCollections.cleanName("  ", all))
        assertEquals("Couch CO-OP", PlayerCollections.cleanName("Couch  CO-OP", all, id = "1"))
        assertEquals(listOf("a", "b"), PlayerCollections.toggle(all, "1", "b")[0].ports)
        assertEquals(emptyList(), PlayerCollections.toggle(all, "1", "a")[0].ports)
    }

    @Test fun `a backup comes back whole, and other files are not backups`() {
        val b = AppBackup(favorites = setOf("a"), played = mapOf("a" to 5L), collections = listOf(PlayerCollection("1", "X", listOf("a"))),
            controls = listOf(ControlLayout("a", mapOf("a" to "Jump"))), installed = listOf(InstalledPort("a", "o/r")), settings = mapOf("style" to "console"))
        assertEquals(b, AppBackup.decode(AppBackup.encode(b)))
        listOf("", "{}", "[]", "{\"format\":2}", "hello").forEach { assertNull(AppBackup.decode(it), it) }
        val merged = AppBackup.merge(listOf(PlayerCollection("1", "X", listOf("b"))), b.collections + PlayerCollection("1", "Y"))
        assertEquals(listOf(listOf("b", "a"), emptyList()), merged.map { it.ports })
        assertEquals(2, merged.map { it.id }.toSet().size)
    }

    @Test fun `a control layout drops what it can't show`() {
        val l = ControlLayouts.decode("""{"port":"p","actions":{"a":" Jump ","zz":"x","b":"  "},"notes":"n"}""")
        assertEquals(mapOf("a" to "Jump"), l.actions)
        assertEquals(l, ControlLayouts.decode(ControlLayouts.encode(l)))
    }
}
