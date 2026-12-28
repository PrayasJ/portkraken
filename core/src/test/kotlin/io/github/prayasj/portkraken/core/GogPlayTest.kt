package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.cloud.CloudFile
import io.github.prayasj.portkraken.core.cloud.CloudPlan
import io.github.prayasj.portkraken.core.gog.GogClient
import io.github.prayasj.portkraken.core.gog.GogFolder
import io.github.prayasj.portkraken.core.gog.GogPlaces
import io.github.prayasj.portkraken.core.gog.GogPlaytime
import io.github.prayasj.portkraken.core.gog.GogSaves
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class GogPlayTest {
    @get:Rule val temp = TemporaryFolder()

    private fun settings(cloud: String) = """{"version":1,"content":{"Windows":{"overlay":{"supported":true},"cloudStorage":$cloud}}}"""

    @Test fun `folders as GOG gives them`() {
        assertEquals(listOf(GogFolder("saves", "<?DOCUMENTS?>\\The Witcher\\saves")), GogSaves.folders(settings("""{"enabled":true,"locations":[{"name":"saves","location":"<?DOCUMENTS?>\\The Witcher\\saves"}]}"""), "5"))
        assertEquals(emptyList(), GogSaves.folders(settings("""{"enabled":false,"locations":[]}"""), "5"))
        assertEquals("__default", GogSaves.folders(settings("""{"enabled":true,"locations":[]}"""), "5").single().name)
        assertEquals(emptyList(), GogSaves.folders("""{"content":{}}""", "5"))
    }

    @Test fun `files have their places and none is outside`() {
        val user = temp.newFolder("user")
        val saves = File(user, "Documents/The Witcher 3").apply { mkdirs() }
        File(saves, "GameSaves").mkdir()
        File(saves, "GameSaves/one.sav").writeText("a")
        val places = GogPlaces(listOf(GogFolder("saves", "<?DOCUMENTS?>\\\\The Witcher 3")), temp.newFolder("game"), user)
        assertEquals(setOf("saves/GameSaves/one.sav"), places.here()!!.keys)
        assertEquals(File(saves, "GameSaves/ONE.sav").path.lowercase(), places.file("saves/gamesaves/one.sav")!!.path.lowercase())
        assertNull(places.file("saves/../../x"))
        assertNull(places.file("other/one.sav"))
        assertNull(places.file("saves"))
    }

    @Test fun `a whole folder of Windows is never taken`() {
        val user = temp.newFolder("user")
        assertNull(GogPlaces(listOf(GogFolder("saves", "<?DOCUMENTS?>"), GogFolder("b", "<?INSTALL?>/"), GogFolder("c", "<?OTHER?>/x"), GogFolder("d", "C:/x"), GogFolder("e", "<?DOCUMENTS?>/../..")), user, user).here())
    }

    @Test fun `the same save packed by someone else is the same`() {
        val user = temp.newFolder("user")
        val file = File(user, "Saved Games/G/s").apply { parentFile.mkdirs(); writeText("save") }
        val places = GogPlaces(listOf(GogFolder("saves", "<?SAVED_GAMES?>/G")), user, user)
        assertEquals(CloudPlan.State.SAME, CloudPlan.of(listOf(CloudFile("saves/s", CloudPlan.sha1(file), 4, 0)), places, emptyMap()).state)
    }

    @Test fun `the list without what was deleted`() {
        val list = GogSaves.list("""[{"bytes":5,"last_modified":"2026-01-02T03:04:05.123456+00:00","hash":"ab","name":"saves/a","content_type":"x"},{"bytes":0,"hash":"aadd86936a80ee8a369579c3926f1b3c","name":"saves/b","last_modified":"x"}]""")
        assertEquals("saves/a", list.single().name)
        assertEquals("2026-01-02T03:04:05+00:00", GogSaves.time(list.single().time))
    }

    @Test fun `packed and unpacked`() {
        val bytes = ByteArray(5000) { (it % 7).toByte() }
        assertContentEquals(bytes, GogSaves.unpack(GogSaves.pack(bytes), 5000))
        assertFailsWith<IOException> { GogSaves.unpack(GogSaves.pack(bytes), 4999) }
        assertFailsWith<IOException> { GogSaves.unpack(GogSaves.pack(bytes).copyOf(20), 5000) }
    }

    @Test fun `client and playtime`() {
        assertEquals(GogClient("12", "ab"), GogClient.of("""{"clientId":"12","clientSecret":"ab"}"""))
        assertNull(GogClient.of("""{"clientId":"1/2","clientSecret":"ab"}"""))
        assertNull(GogClient.of("""{}"""))
        assertEquals(90, GogPlaytime.read("""{"time_sum":90,"last_session_date":5}"""))
        assertEquals(0, GogPlaytime.read("[]"))
        assertEquals("""{"session_date":60,"time":2}""", GogPlaytime.session(60_000, 200_000))
    }
}
