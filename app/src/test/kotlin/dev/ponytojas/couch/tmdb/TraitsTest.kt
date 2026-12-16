package dev.ponytojas.couch.tmdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TraitsTest {
    private val film =
        """{"id":1,"title":"A","runtime":120,"vote_count":900,"vote_average":8,
          "genres":[{"id":18,"name":"Drama"}],"keywords":{"keywords":[{"id":5},{"id":6}]},
          "credits":{"crew":[{"id":70,"name":"Writer","job":"Writer"},{"id":71,"name":"Ana","job":"Director"}],
            "cast":[{"id":83,"order":2},{"id":81,"order":0},{"id":82,"order":1},{"id":84,"order":3}]}}"""

    private val series =
        """{"id":2,"name":"B","vote_count":3,"genres":[{"id":10765},{"id":18}],
          "keywords":{"results":[{"id":9}]},"created_by":[{"id":60,"name":"Eva"}],
          "last_episode_to_air":{"season_number":1,"episode_number":1,"air_date":"2026-01-01","runtime":47}}"""

    @Test
    fun aFilmHasItsDirectorThenTheTopOfTheCast() {
        val t = Tmdb.parseDetails(MediaType.MOVIE, film)!!.traits
        assertEquals(Traits(listOf(18), listOf(5, 6), listOf(71, 81, 82, 83), "Ana", 120, 900), t)
        assertEquals(71, t.makerId)
    }

    @Test
    fun aSeriesSpeaksTheSameGenresAndHasTheLengthOfAnEpisode() {
        val t = Tmdb.parseDetails(MediaType.TV, series)!!.traits
        assertEquals(Traits(listOf(878, 14, 18), listOf(9), listOf(60), "Eva", 47, 3), t)
    }

    @Test
    fun theySurviveTheCacheAndOldEntriesHaveNone() {
        val e = Tmdb.parseDetails(MediaType.MOVIE, film)!!
        @Suppress("UNCHECKED_CAST") val map = Json.parse(jsonWrite(e.toMap())) as Map<String, Any?>
        assertEquals(e, Enrichment.fromMap(map))
        val old = Enrichment.fromMap(map - "traits")!!
        assertEquals(Traits(), old.traits)
        assertNull(old.traits.makerId)
    }
}
