package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.cloud.CloudFile
import io.github.prayasj.portkraken.core.cloud.SteamPlaces
import io.github.prayasj.portkraken.core.cloud.CloudPlan
import io.github.prayasj.portkraken.core.cloud.CloudPlan.State
import io.github.prayasj.portkraken.core.cloud.CloudRule
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CloudSavesTest {
    private val root = Files.createTempDirectory("cloud").toFile()
    private val user = File(root, "drive_c/users/steamuser").apply { mkdirs() }
    private val install = File(root, "game").apply { mkdirs() }
    private val rules = listOf(CloudRule("WinAppDataLocalLow", "Studio\\Game/{64BitSteamID}", "*.sav", true))
    private fun places(rules: List<CloudRule>) = SteamPlaces(install, user, 76561190000000001, 1, rules)
    private val places = places(rules)
    private val dir = File(user, "AppData/LocalLow/Studio/Game/76561190000000001")
    private val name = "%WinAppDataLocalLow%Studio/Game/76561190000000001/a.sav"

    @AfterTest fun clean() { root.deleteRecursively() }

    private fun put(path: String, text: String) = File(dir, path).apply { parentFile.mkdirs(); writeText(text) }
    private fun cloud(text: String, at: String = name) = CloudFile(at, CloudPlan.sha1(text.toByteArray()), text.length.toLong(), 0)
    private fun plan(cloud: List<CloudFile>, vararg met: Pair<String, String>) = CloudPlan.of(cloud, places, met.associate { it.first.lowercase() to CloudPlan.sha1(it.second.toByteArray()) })

    @Test fun `Steam's names stand for folders here`() {
        assertEquals(File(user, "Documents/My Game/s.dat"), places.file("%WinMyDocuments%My Game/s.dat"))
        assertEquals(File(install, "save/s.dat"), places.file("%GameInstall%save\\s.dat"))
        put("a.sav", "x")
        assertEquals(File(dir, "a.sav"), places.file("%winappdatalocallow%studio/GAME/76561190000000001/A.SAV"))
        for (bad in listOf("save.dat", "%GameInstall%../x", "%GameInstall%", "%Other%x", "%GameInstall%C:/x", "%GameInstall")) assertNull(places.file(bad), bad)
        Files.createSymbolicLink(File(install, "out").toPath(), root.toPath())
        assertNull(places.file("%GameInstall%out/x"))
    }

    @Test fun `the files a game keeps are found`() {
        put("a.sav", "1"); put("deep/B.SAV", "2"); put("log.txt", "3")
        assertEquals(setOf(name, name.replace("a.sav", "deep/B.SAV")), places.here()!!.keys)
        assertEquals(setOf(name), places(rules.map { it.copy(recursive = false) }).here()!!.keys)
        assertEquals(emptySet(), places(listOf(CloudRule("GameInstall", "..", "*", true), CloudRule("LinuxHome", "", "*", true))).here()!!.keys)
    }

    @Test fun `which side is newer is told by what both had`() {
        assertEquals(State.NOTHING, plan(emptyList()).state)
        assertEquals(State.CLOUD_NEWER, plan(listOf(cloud("1"))).state)
        put("a.sav", "1")
        assertEquals(State.HERE_NEWER, plan(emptyList()).state)
        assertEquals(State.SAME, plan(listOf(cloud("1"))).state)
        assertEquals(State.CLOUD_NEWER, plan(listOf(cloud("2")), name to "1").state)
        assertEquals(State.HERE_NEWER, plan(listOf(cloud("0")), name to "0").state)
        // Never met, or both went on.
        assertEquals(State.BOTH, plan(listOf(cloud("2"))).state)
        assertEquals(State.BOTH, plan(listOf(cloud("2")), name to "0").state)
    }

    @Test fun `both ways are laid out and a cloud name is kept`() {
        put("a.sav", "1"); put("new.sav", "n")
        val upper = name.replace("a.sav", "A.sav")
        val plan = plan(listOf(cloud("2", upper), cloud("3", name.replace("a.sav", "c.sav"))), upper to "2")
        assertEquals(setOf("A.sav", "c.sav"), plan.get.keys.map { it.name.substringAfterLast('/') }.toSet())
        assertEquals(setOf(upper, name.replace("a.sav", "new.sav")), plan.send.keys)
        assertEquals(State.BOTH, plan.state)
    }

    @Test fun `a save taken away here is not brought back`() {
        val met = mapOf(name.lowercase() to CloudPlan.sha1("one".toByteArray()))
        val gone = CloudPlan.of(listOf(cloud("one")), places, met) { true }
        assertTrue(gone.get.isEmpty() && gone.send.isEmpty())
        // One that was never here, and one that went on since elsewhere, are fetched all the same.
        assertEquals(1, CloudPlan.of(listOf(cloud("one")), places, met) { false }.get.size)
        assertEquals(1, CloudPlan.of(listOf(cloud("two")), places, met) { true }.get.size)
        assertEquals(1, CloudPlan.of(listOf(cloud("one")), places, emptyMap()) { true }.get.size)
    }

    @Test fun `the note of a sync is never a save`() {
        put(".portkraken-synced-1.sav", "")
        assertTrue(CloudPlan.of(emptyList(), places, emptyMap()).send.isEmpty())
    }

    @Test fun `what only Steam keeps is left to Steam`() {
        assertEquals(State.STORE_ONLY, plan(listOf(cloud("1", "save.dat"))).state)
        assertEquals(State.NOTHING, CloudPlan.of(emptyList(), places(emptyList()), emptyMap()).state)
        assertEquals("%GameInstall%a", CloudPlan.name("%GameInstall%", "a"))
        assertEquals("%GameInstall%d/a", CloudPlan.name("%GameInstall%d", "a"))
        assertEquals("a", CloudPlan.name("", "a"))
    }
}
