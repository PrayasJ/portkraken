package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.library.GameInfo
import io.github.prayasj.portkraken.core.library.PcAge
import io.github.prayasj.portkraken.core.library.PcEntry
import io.github.prayasj.portkraken.core.library.PcFilter
import io.github.prayasj.portkraken.core.library.PcSize
import io.github.prayasj.portkraken.core.library.PcSort
import io.github.prayasj.portkraken.core.library.SavedInfos
import io.github.prayasj.portkraken.core.library.StoreInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GameInfoTest {
    private val names = StoreInfo.tagNames("""[{"tagid":19,"name":"Action"},{"tagid":1663,"name":"FPS"},{"tagid":3942,"name":"Sci-fi"}]""")

    @Test
    fun readsASteamGame() {
        val body = """{"response":{"store_items":[{"appid":7,"success":1,"tags":[{"tagid":1663,"weight":9},{"tagid":3942,"weight":5},{"tagid":1,"weight":1}],
            "categories":{"supported_player_categoryids":[2,38],"controller_categoryids":[18]},
            "reviews":{"summary_filtered":{"review_count":50,"percent_positive":91}},
            "basic_info":{"short_description":"A &amp; B","developers":[{"name":"Dev"}],"publishers":[{"name":"Pub"}]},
            "assets":{"asset_url_format":"steam/apps/7/${'$'}{FILENAME}?t=1","library_hero":"h.jpg"},
            "release":{"steam_release_date":1303186800},
            "screenshots":{"all_ages_screenshots":[{"filename":"steam/apps/7/a.jpg","ordinal":1}]},
            "trailers":{"highlights":[{"trailer_name":"T","trailer_url_format":"steam/apps/${'$'}{FILENAME}?t=2","screenshot_medium":"57/movie.jpg",
              "adaptive_trailers":[{"cdn_path":"7/x/hls.m3u8","encoding":"hls_h264"}],"all_ages":true},
              {"trailer_name":"M","screenshot_medium":"58/m.jpg","all_ages":false}]}},
            {"appid":8,"success":15}]}}"""
        val all = StoreInfo.steam(body, names)
        assertEquals(setOf(7), all.keys)
        val g = all.getValue(7)
        assertEquals("A & B", g.about)
        assertEquals(listOf("FPS", "Sci-fi"), g.tags)
        assertEquals(listOf("Shooter"), g.genres)
        assertEquals(listOf("Single-player", "Online co-op"), g.modes)
        assertEquals(1, g.controller)
        assertEquals(91 to 50, g.score to g.reviews)
        assertEquals("https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/7/h.jpg?t=1", g.hero)
        val t = g.trailers.single()
        assertEquals("https://cdn.akamai.steamstatic.com/steam/apps/57/movie480.mp4", t.video)
        assertEquals("https://video.akamai.steamstatic.com/store_trailers/7/x/hls.m3u8", t.stream)
        assertEquals("https://shared.akamai.steamstatic.com/store_item_assets/steam/apps/57/movie.jpg?t=2", t.image)
    }

    @Test
    fun findsTheSameGameByItsWholeName() {
        val body = """{"items":[{"type":"app","name":"Fox Tale: Hats","id":1},{"type":"app","name":"FOX TALE®","id":2}]}"""
        assertEquals(2, StoreInfo.sameGame("Fox Tale", body))
        assertNull(StoreInfo.sameGame("Fox", body))
        assertNull(StoreInfo.sameGame("Fox", """{"total":0,"items":[]}"""))
    }

    @Test
    fun readsAGogGame() {
        val g = StoreInfo.gog("""{"size":100,"description":"<p>Hi<br>there</p>","_embedded":{"product":{"globalReleaseDate":"2007-10-26T00:00:00+02:00"},
            "tags":[{"name":"Role-playing"}],"properties":[{"name":"Fantasy"}],"features":[{"id":"single"}],"publisher":{"name":"P"},"developers":[{"name":"D"}],
            "screenshots":[{"_links":{"self":{"href":"https://i/x_{formatter}.jpg","formatters":["a_112","a_748"]}}}],
            "videos":[{"_links":{"self":{"href":"https://www.youtube.com/embed/z"},"thumbnail":{"href":"https://t"}}}]}}""")
        assertEquals(listOf("RPG"), g.genres)
        assertEquals("https://i/x_a_748.jpg", g.shots.single())
        assertEquals("https://www.youtube.com/embed/z", g.trailers.single().page)
        assertEquals(2007, PcFilter.yearOf(g.released))
        assertEquals(100L * 1024 * 1024, g.bytes)
    }

    @Test
    fun descriptionsBecomePlainText() {
        assertEquals("Title\n\nText bold\n\n• one\n• two", StoreInfo.plain("[h2]Title[/h2][p]Text [b]bold[/b][/p][list][*]one[*]two[/list][img]{X}/a.png[/img]"))
        assertEquals("A\nB [1] c", StoreInfo.plain("<h1 class=\"x\">A</h1>B [1] <a href=\"u\">c</a>").replace("\n\n", "\n"))
    }

    @Test
    fun sizesReadTheOldWayAreAskedAgain() {
        val old = SavedInfos.decode("""{"infos":{"steam:1":{"steam":1,"bytes":35496196000000},"gog:2":{"bytes":5}}}""")!!
        assertEquals(listOf(0L, 5L), old.infos.values.map { it.bytes })
        val now = SavedInfos(infos = mapOf("steam:1" to GameInfo(steam = 1, bytes = 7)), sizesRead = SavedInfos.SIZES)
        assertEquals(7L, SavedInfos.decode(now.encode())!!.infos.values.single().bytes)
    }

    private fun game(key: String, store: String = "steam", installed: Boolean = false, info: GameInfo? = GameInfo()) = PcEntry(key, key, store, installed, info)

    @Test
    fun filtersAndSorts() {
        val a = game("a", info = GameInfo(genres = listOf("RPG"), tags = listOf("RPG", "Fantasy"), bytes = 3_000_000_000, released = 1303186800, score = 95, reviews = 500, controller = 2))
        val b = game("b", store = "epic", info = GameInfo(genres = listOf("RPG", "Horror"), tags = listOf("Dark"), bytes = 500_000_000, score = 99, reviews = 3))
        val c = game("c", installed = true, info = null)
        val all = listOf(c, b, a)
        fun keys(f: PcFilter) = f.apply(all).joinToString("") { it.key }
        assertEquals("abc", keys(PcFilter()))
        assertEquals("ab", keys(PcFilter(with = setOf("RPG"))))
        assertEquals("a", keys(PcFilter(with = setOf("RPG", "Fantasy"))))
        assertEquals("a", keys(PcFilter(without = setOf("Horror"))))
        assertEquals("b", keys(PcFilter(stores = setOf("epic"))))
        assertEquals("c", keys(PcFilter(installed = true)))
        assertEquals("b", keys(PcFilter(sizes = setOf(PcSize.TINY))))
        assertEquals("ab", keys(PcFilter(sizes = setOf(PcSize.TINY, PcSize.SMALL))))
        assertEquals("a", keys(PcFilter(ages = setOf(PcAge.Y2010))))
        // Three reviews are not enough to be the best.
        assertEquals("a", keys(PcFilter(score = 90)))
        assertEquals("abc", keys(PcFilter(sort = PcSort.SCORE)))
        assertEquals("bac", keys(PcFilter(sort = PcSort.SMALLEST)))
        assertEquals("abc", keys(PcFilter(sort = PcSort.BIGGEST)))
        // A store that was asked and doesn't say (-1) is no small size.
        val unknown = game("0", info = GameInfo(bytes = -1))
        assertEquals("ba0c", PcFilter(sort = PcSort.SMALLEST).apply(all + unknown).joinToString("") { it.key })
        assertEquals("ab0c", PcFilter(sort = PcSort.BIGGEST).apply(all + unknown).joinToString("") { it.key })
        assertEquals("RPG" to 2, PcFilter.genres(all).first())
        assertTrue(PcFilter.tags(all).none { it.first == "RPG" })
    }

    @Test
    fun aGameSteamDoesNotSellIsFoundOnGog() {
        val body = """{"products":[{"id":"1207659101","title":"Legacy of Kain: Blood Omen 2"},{"id":"1837805079","title":"Blood Omen: Legacy of Kain","coverHorizontal":"https://images.example/wide.png"}]}"""
        assertEquals("1837805079", StoreInfo.sameGogGame("Blood Omen Legacy Of Kain", body))
        assertEquals(null, StoreInfo.sameGogGame("Blood Omen", body))
        assertEquals("https://images.example/wide.png", StoreInfo.gogSearched(body)[1].image)
        val page = StoreInfo.gog("""{"_embedded":{"product":{"title":"Blood Omen: Legacy of Kain"}},"_links":{"boxArtImage":{"href":"https://images.example/box.png"}}}""")
        assertEquals("Blood Omen: Legacy of Kain", page.name)
        assertEquals("https://images.example/box.png", page.cover)
    }
}
