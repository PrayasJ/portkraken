package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.SaveBackupRules
import io.github.prayasj.portkraken.core.library.Shelves
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.Test
import java.time.LocalDateTime

class LibraryRulesTest {
    private val at = LocalDateTime.of(2026, 12, 25, 18, 5, 9)

    @Test fun `a copy's name says the port and the moment`() {
        val name = SaveBackupRules.name("sonic_cd-rsdkv3.x", at)
        assertEquals("sonic_cd-rsdkv3.x_2026-12-25_18-05-09.zip", name)
        val copy = SaveBackupRules.parse(name)!!
        assertEquals("sonic_cd-rsdkv3.x", copy.portId)
        assertEquals(at, copy.at)
    }

    @Test fun `other files are not copies`() {
        listOf("notes.txt", "a.zip", "a_2026-13-40_00-00-00.zip", "a_2026-12-25_18-05-09.zip.part").forEach { assertNull(SaveBackupRules.parse(it), it) }
    }

    @Test fun `only the oldest copies of that port go`() {
        val mine = (1..7).map { SaveBackupRules.name("a", at.plusDays(it.toLong())) }
        val names = mine.shuffled() + SaveBackupRules.name("a_b", at) + "other.zip"
        assertEquals(mine.take(2).reversed(), SaveBackupRules.expired(names, "a").map { it.name })
        assertEquals(emptyList<String>(), SaveBackupRules.expired(names, "a_b").map { it.name })
    }

    @Test fun `nothing in a copy can land outside the save folder`() {
        listOf("", "/etc/x", "../x", "a/../../x", "a//b", "a/./b", "a\\b", "C:x", "dir/").forEach { assertNull(SaveBackupRules.safePath(it), it) }
        assertEquals("slot 1/save.dat", SaveBackupRules.safePath("slot 1/save.dat"))
        assertEquals("..hidden", SaveBackupRules.safePath("..hidden"))
    }

    @Test fun `continue shows installed games, the last played first`() {
        assertEquals(listOf("c", "a"), Shelves.recent(mapOf("a" to 1, "b" to 2, "c" to 3), setOf("a", "c")))
        assertEquals(1, Shelves.recent(mapOf("a" to 1, "c" to 3), setOf("a", "c"), max = 1).size)
    }

    @Test fun `owned games keep the library's order and leave out the installed`() {
        assertEquals(listOf("d", "a"), Shelves.owned(listOf("d", "c", "b", "a"), { it != "c" }, setOf("b")))
    }
}
