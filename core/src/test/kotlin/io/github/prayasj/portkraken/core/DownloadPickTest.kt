package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.download.DownloadPick
import io.github.prayasj.portkraken.core.epic.EpicContent
import io.github.prayasj.portkraken.core.epic.EpicFile
import io.github.prayasj.portkraken.core.epic.EpicPart
import io.github.prayasj.portkraken.core.gog.GogBuildManifest
import io.github.prayasj.portkraken.core.gog.GogContent
import io.github.prayasj.portkraken.core.gog.GogDepot
import io.github.prayasj.portkraken.core.steam.DepotChoice
import io.github.prayasj.portkraken.core.steam.SteamBranch
import io.github.prayasj.portkraken.core.steam.SteamDepot
import io.github.prayasj.portkraken.core.steam.SteamDepots
import kotlin.test.assertEquals
import org.junit.Test

class DownloadPickTest {
    @Test fun `Steam's languages and DLC`() {
        val m = mapOf("public" to 1L)
        val depots = listOf(
            SteamDepot(1, manifests = m), SteamDepot(2, language = "german", manifests = m), SteamDepot(3, language = "english", manifests = m),
            SteamDepot(4, language = "brazilian", manifests = m), SteamDepot(5, dlcAppId = 50, manifests = m, bytes = 7), SteamDepot(6, dlcAppId = 60, manifests = m),
            SteamDepot(7, language = "french", oslist = setOf("linux"), manifests = m),
        )
        assertEquals(listOf("de", "en", "pt-br") to mapOf(50 to 7L), SteamDepots.options(depots, setOf(50)))
        fun chosen(code: String, skip: Set<Int>) = (SteamDepots.choose(depots, listOf(SteamBranch("public")), null, SteamDepots.steamLanguage(code), "public", null, setOf(50), skip) as DepotChoice.Ok).depots.map { it.first.id }
        assertEquals(listOf(1, 5, 4), chosen("pt-br", emptySet()))
        assertEquals(listOf(1, 3), chosen("xx", setOf(50)))
    }

    @Test fun `GOG's languages and DLC`() {
        val manifest = GogBuildManifest("1", "x", listOf(
            GogDepot("1", "a", listOf("*"), emptyList(), 5), GogDepot("1", "b", listOf("de-de"), emptyList(), 1), GogDepot("1", "c", listOf("english"), emptyList(), 1),
            GogDepot("2", "d", listOf("*"), emptyList(), 9), GogDepot("3", "e", listOf("*"), emptyList(), 9),
        ))
        assertEquals(listOf("de", "en") to mapOf("2" to 9L), GogContent.options(manifest, setOf("1", "2")))
        assertEquals(listOf("a", "b"), GogContent.chooseDepots(manifest, "de", setOf("1")).map { it.manifest })
    }

    @Test fun `Epic's languages and other parts`() {
        fun file(path: String, size: Int, vararg tags: String) = EpicFile(path, "", listOf(EpicPart("g", 0, size)), tags.toList())
        val files = listOf(file("a", 1), file("b", 2, "de-DE"), file("c", 3, "hd_textures"), file("d", 4, "en-US"), file("e", 5, "hd_textures", "other"))
        assertEquals(listOf("de", "en") to mapOf("hd_textures" to 8L, "other" to 5L), EpicContent.options(files))
        assertEquals(listOf("a", "b", "d", "e"), EpicContent.leaveOut(files, setOf("hd_textures")).map { it.path })
    }

    @Test fun `a choice is read back and a broken one is the usual`() {
        val pick = DownloadPick("de", setOf("50"))
        assertEquals(pick, DownloadPick.read(pick.write()))
        assertEquals(DownloadPick(), DownloadPick.read("{"))
        assertEquals(DownloadPick(), DownloadPick.read(null))
    }
}
