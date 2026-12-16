package dev.ponytojas.couch.tmdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TitleLinksTest {
    private fun title(
        name: String,
        type: MediaType = MediaType.MOVIE,
        year: Int? = 2021,
        original: String? = null,
    ) = Enrichment(1, type, name, null, null, year, null, null, emptyList(), original)

    private fun link(title: String, type: MediaType?, year: Int?, uri: String, pkg: String = "a") =
        TitleLink(pkg, title, uri, type, year)

    @Test
    fun sameTitleInTheSameAppIgnoringAccentsOrInTheOriginalLanguage() {
        val l = TitleLinks(listOf(link("Anatomia de una caida", null, null, "x")))
        assertEquals("x", l.find("a", title("Anatomía de una caída"))?.link)
        assertEquals("x", l.find("a", title("Other", original = "Anatomia de una caida"))?.link)
        assertNull(l.find("b", title("Anatomía de una caída")))
        assertNull(l.find("a", title("Anatomía")))
    }

    @Test
    fun aContradictingTypeOrYearIsAnotherTitle() {
        val l =
            TitleLinks(
                listOf(
                    link("Dune", MediaType.MOVIE, 1984, "old"),
                    link("Dune", MediaType.MOVIE, 2021, "new"),
                    link("Fargo", MediaType.TV, 2023, "series"),
                )
            )
        assertEquals("new", l.find("a", title("Dune"))?.link)
        assertNull(l.find("a", title("Dune", MediaType.TV)))
        assertEquals("series", l.find("a", title("Fargo", MediaType.TV, 2014))?.link)
        assertNull(l.find("a", title("Fargo", MediaType.MOVIE, 1996)))
    }

    @Test
    fun aReplacedAppsLinksAreFoundUnderTheNewOne() {
        val l = TitleLinks(listOf(link("T", null, null, "x", pkg = "old"))) { "new" }
        assertEquals("old", l.find("new", title("T"))?.pkg)
    }

    @Test
    fun episodesAndOriginalTitleSurviveTheCache() {
        val body =
            """{"id":7,"name":"La casa","original_name":"The House",
               "last_episode_to_air":{"season_number":3,"episode_number":8,"air_date":"2026-12-08"},
               "next_episode_to_air":{"season_number":3,"episode_number":9,"air_date":""}}"""
        val e = Tmdb.parseDetails(MediaType.TV, body)!!
        assertEquals("The House", e.original)
        assertEquals(listOf("T3 E8"), e.episodes.map { it.code })
        assertEquals(
            e,
            Enrichment.fromMap(Json.parse(jsonWrite(e.toMap()))?.let { it as Map<String, Any?> }),
        )
    }
}
