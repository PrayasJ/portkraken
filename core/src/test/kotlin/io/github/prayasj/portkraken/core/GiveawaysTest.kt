package io.github.prayasj.portkraken.core

import io.github.prayasj.portkraken.core.store.Giveaways
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test

class GiveawaysTest {
    private fun file(name: String) = javaClass.getResource("/giveaways/$name")!!.readText()
    private fun at(text: String) = Instant.parse(text).toEpochMilli()

    @Test fun `Epic's free game is found while it is free`() {
        val now = Giveaways.epic(file("epic.json"), at("2026-12-28T10:00:00Z"))
        assertEquals(listOf("Monument Valley 3"), now.map { it.title })
        val one = now.single()
        assertEquals("https://store.epicgames.com/en-US/p/monument-valley-3", one.claim.replace(Regex("-[0-9a-f]{6}$"), ""))
        assertEquals(at("2026-12-28T16:00:00Z"), one.until)
        assertEquals(emptyList(), Giveaways.epic(file("epic.json"), at("2026-12-28T16:00:00Z")))
    }

    @Test fun `Epic's page of a game, however it is listed`() {
        fun page(more: String) = Giveaways.epic("""{"data":{"Catalog":{"searchStore":{"elements":[{"title":"A","id":"i","namespace":"n",$more,"price":{"totalPrice":{"discountPrice":0}},
            "promotions":{"promotionalOffers":[{"promotionalOffers":[{"startDate":"2026-12-28T00:00:00Z","endDate":"2026-12-29T00:00:00Z","discountSetting":{"discountPercentage":0}}]}]}}]}}}}""",
            at("2026-12-28T10:00:00Z")).single().claim.removePrefix("https://store.epicgames.com/en-US/")
        assertEquals("p/a-game", page(""""productSlug":"a-game/home","urlSlug":"mysterygame-13""""))
        assertEquals("p/b-1f", page(""""productSlug":null,"offerMappings":[],"catalogNs":{"mappings":[{"pageSlug":"b-1f","pageType":"productHome"}]}"""))
        assertEquals("free-games", page(""""productSlug":"[]","urlSlug":"mysterygame-13""""))
        assertEquals("free-games", page(""""productSlug":"../x","offerMappings":null"""))
    }

    @Test fun `GOG's as well`() {
        val one = Giveaways.gog(file("gog.json"), at("2026-12-28T10:00:00Z"))!!
        assertEquals("Memoria" to "gog:1207659803", one.title to one.key)
        assertNull(Giveaways.gog(file("gog.json"), at("2026-12-29T10:00:00Z")))
        assertEquals("a-1", Giveaways.gogSection("""{"sections":[{"sectionType":"NEWS_SECTION","sectionId":"b"},{"sectionType":"GIVEAWAY_SECTION","sectionId":"a-1"}]}"""))
        assertNull(Giveaways.gogSection("""{"sections":[{"sectionType":"GIVEAWAY_SECTION","sectionId":"../x"}]}"""))
    }

    @Test fun `what isn't an answer is nothing`() {
        for (text in listOf("", "<html>", "[]", "{}", "{\"properties\":[]}")) {
            assertEquals(emptyList(), Giveaways.epic(text, 0))
            assertNull(Giveaways.gog(text, 0))
            assertNull(Giveaways.gogSection(text))
        }
    }

    @Test fun `each is told once and not when it is owned`() {
        val all = Giveaways.epic(file("epic.json"), at("2026-12-28T10:00:00Z"))
        assertEquals(1, Giveaways.news(all, emptySet()) { false }.size)
        assertEquals(0, Giveaways.news(all, setOf(all[0].key)) { false }.size)
        assertEquals(0, Giveaways.news(all, emptySet()) { true }.size)
    }
}
