package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.cloud.CloudPlan
import io.github.prayasj.portkraken.core.epic.EpicFormatException
import io.github.prayasj.portkraken.core.epic.EpicGame
import io.github.prayasj.portkraken.core.epic.EpicItem
import io.github.prayasj.portkraken.core.epic.EpicManifest
import io.github.prayasj.portkraken.core.epic.EpicPlaces
import io.github.prayasj.portkraken.core.epic.EpicPlaytime
import io.github.prayasj.portkraken.core.epic.EpicSaves
import io.github.prayasj.portkraken.core.epic.EpicStart
import java.io.File
import java.nio.file.Files
import java.time.Instant
import kotlin.random.Random
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EpicPlayTest {
    private val root = Files.createTempDirectory("epic").toFile()
    private val user = File(root, "drive_c/users/steamuser").apply { mkdirs() }
    private val install = File(root, "game").apply { mkdirs() }

    @AfterTest fun clean() { root.deleteRecursively() }

    private fun places(saves: String, include: String = "", exclude: String = "") = EpicPlaces(EpicItem(saves = saves, include = include, exclude = exclude), install, user, "abc")

    @Test fun `what Epic says of a game is read`() {
        val item = EpicItem.of(
            "i1",
            """{"i1":{"title":"T","customAttributes":{"CloudSaveFolder":{"type":"STRING","value":"{AppData}/T"},"CloudIncludeList":{"value":"*.sav"},"OwnershipToken":{"value":"True"},"AdditionalCommandLine":{"value":"-b"}}}}""",
            """{"elements":[{"sidecar":{"config":"{\"deploymentId\":\"d1\"}","rvn":3}}]}""", "-a \"x y\"",
        )
        assertEquals(EpicItem("-a \"x y\" -b", true, "d1", "{AppData}/T", "*.sav", ""), item)
        assertEquals(item, EpicItem.read(item.write()))
        // Little said, or a broken quote, which would spoil all the options.
        assertEquals(EpicItem(), EpicItem.of("i1", """{"i1":{}}""", """{"elements":[{"sidecar":{"config":"no"}}]}""", "-a \"x"))
        assertNull(EpicItem.read("x"))
    }

    @Test fun `a game is told who plays it`() {
        val game = EpicGame("App", "ns", "i1", "1")
        val text = EpicStart.options(EpicItem("-a", deployment = "d1"), game, "Jo \"x\" O'Neil", "abc", "code1", "C:\\p.ovt")
        assertEquals(
            "-a -AUTH_LOGIN=unused -AUTH_PASSWORD=code1 -AUTH_TYPE=exchangecode -epicapp=App -epicenv=Prod -epicovt=C:\\p.ovt " +
                "-EpicPortal \"-epicusername=Jo x O'Neil\" -epicuserid=abc -epiclocale=en -epicsandboxid=ns -epicdeploymentid=d1", text,
        )
        assertFalse("epicovt" in EpicStart.options(EpicItem(), game, "Jo", "abc", "", null))
    }

    @Test fun `the folder of the saves is found and never one of many games`() {
        assertEquals(File(user, "AppData/Local/T/abc"), places("{AppData}\\T/{EpicID}").dir)
        assertEquals(File(user, "AppData/Roaming/T"), places("{AppData}/../Roaming/T").dir)
        assertEquals(File(user, "Documents/My Games/T"), places("{UserDir}/My Games/T/").dir)
        assertEquals(File(install, "Saves"), places("{InstallDir}/Saves").dir)
        assertEquals(install, places("{InstallDir}", "*.sav").dir)
        for (bad in listOf("", "{InstallDir}", "{InstallDir}/../x", "{UserDir}", "{AppData}/..", "{UserProfile}", "{UserDir}/My Games", "{AppData}/../../../../x", "{Other}/x", "C:/x", "{AppData}/C:/x")) assertNull(places(bad).dir, bad)
        Files.createSymbolicLink(File(install, "out").toPath(), root.toPath())
        assertNull(places("{InstallDir}/out").dir)
        assertNull(places("{InstallDir}/Saves").file("../x"))
    }

    @Test fun `only the files Epic wants are taken`() {
        val dir = File(install, "S").apply { mkdirs() }
        for (name in listOf("a.sav", "b.log", "deep/c.SAV", "cache/d.sav")) File(dir, name).apply { parentFile.mkdirs(); writeText(name) }
        assertEquals(setOf("a.sav", "deep/c.SAV"), places("{InstallDir}/S", "*.sav", "cache/").here()!!.keys)
        assertEquals(setOf("a.sav", "deep/c.SAV", "cache/d.sav"), places("{InstallDir}/S", "", ".log").here()!!.keys)
        assertEquals(emptyMap(), places("{InstallDir}/None").here())
        assertNull(places("").here())
        assertEquals(CloudPlan.State.HERE_NEWER, CloudPlan.of(emptyList(), places("{InstallDir}/S"), emptyMap()).state)
        assertEquals(CloudPlan.State.NOTHING, CloudPlan.of(emptyList(), places(""), emptyMap()).state)
    }

    @Test fun `a packed save reads as Epic's own`() {
        val files = mapOf("b/big.sav" to Random(1).nextBytes((5 shl 19) + 7), "a.sav" to "hello".toByteArray(), "\u00fcber.sav" to ByteArray(3) { 7 }, "empty.sav" to ByteArray(0))
        val at = Instant.parse("2026-12-28T10:20:30Z")
        val pack = EpicSaves.pack("App", "abc", "{AppData}/T", files, at)
        val last = pack.keys.last()
        assertEquals("manifests/2026.12.28-10.20.30.manifest", last)
        assertEquals(at.toEpochMilli(), EpicSaves.time("abc/App/$last"))
        // What another program (Legendary) makes of it is looked at by hand.
        System.getenv("EPIC_SAVE_OUT")?.let { out -> pack.forEach { (name, bytes) -> File(out, name).apply { parentFile.mkdirs(); writeBytes(bytes) } } }
        val manifest = EpicManifest.parse(pack.getValue(last))
        assertEquals("2026.12.28-10.20.30", manifest.buildVersion)
        assertEquals(files.keys, manifest.files.map { it.path }.toSet())
        for (file in manifest.files) {
            val whole = file.parts.map { part ->
                val chunk = manifest.chunks.getValue(part.guid)
                EpicManifest.openChunk(pack.getValue(manifest.chunkPath(chunk)), chunk).copyOfRange(part.offset, part.offset + part.size)
            }.fold(ByteArray(0)) { a, b -> a + b }
            assertContentEquals(files.getValue(file.path), whole, file.path)
            assertEquals(CloudPlan.sha1(whole), file.sha1)
        }
        assertEquals(manifest.chunks.size + 1, pack.size)
    }

    @Test fun `the newest save is picked, and an error isn't an empty cloud`() {
        val links = EpicSaves.links("""{"files":{"abc/App/manifests/2026.01.02-00.00.00.manifest":{"readLink":"https://x/1"},"abc/App/manifests/2025.12.31-00.00.00.manifest":{"readLink":"https://x/2"},"abc/App/ChunksV4/01/a.chunk":{"readLink":"https://x/3"},"q":{}}}""")
        assertEquals(3, links.size)
        assertEquals("abc/App/manifests/2026.01.02-00.00.00.manifest", EpicSaves.newest(links))
        assertNull(EpicSaves.newest(EpicSaves.links("""{"files":{}}""")))
        assertFailsWith<EpicFormatException> { EpicSaves.links("""{"errorCode":"x"}""") }
        assertEquals("""{"files":["a","b"]}""", EpicSaves.ask(listOf("a", "b")))
        assertEquals(0, EpicSaves.time("x.manifest"))
    }

    @Test fun `playtime is read and told`() {
        assertEquals(mapOf("App" to 2, "B" to 0), EpicPlaytime.read("""[{"artifactId":"App","totalTime":179},{"artifactId":"B","totalTime":0},{"artifactId":"C"},{"artifactId":"D","totalTime":-5},3]"""))
        val body = EpicPlaytime.session("App", 0, 61_000, "m1")
        assertTrue("\"startTime\":\"1970-01-01T00:00:00Z\"" in body && "\"endTime\":\"1970-01-01T00:01:01Z\"" in body && "\"artifactId\":\"App\"" in body)
    }
}
