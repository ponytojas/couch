package dev.ponytojas.couch.tmdb

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MOVIE_BODY =
    """{"id":42,"title":"Un completo desconocido","release_date":"2024-12-18","runtime":141,
      "overview":"  Un joven llega a Nueva York.  ","vote_average":7.14,"vote_count":900,
      "genres":[{"name":"Drama"},{"name":"Música"},{"name":"Historia"},{"name":"Otro"}],
      "credits":{"cast":[
        {"name":"F","order":5},{"name":"Timothée Chalamet","order":0},{"name":"Edward Norton","order":1},
        {"name":"Elle Fanning","order":2},{"name":"Monica Barbaro","order":3},{"name":"Boyd Holbrook","order":4}]}}"""

private const val TV_BODY =
    """{"id":7,"name":"The Studio","first_air_date":"2025-03-26","number_of_seasons":2,
      "overview":"","vote_average":0,"vote_count":0,"genres":[{"name":"Comedia"}],
      "credits":{"cast":[]}}"""

class TitleDetailsParsingTest {
    @Test
    fun movieFixture() {
        val d = TmdbDetails.parse(MediaType.MOVIE, MOVIE_BODY)!!
        assertEquals("Un joven llega a Nueva York.", d.overview)
        assertEquals(2024, d.year)
        assertEquals(141, d.runtimeMin)
        assertNull(d.seasons)
        assertEquals(
            listOf(
                "Timothée Chalamet",
                "Edward Norton",
                "Elle Fanning",
                "Monica Barbaro",
                "Boyd Holbrook",
            ),
            d.cast,
        )
        assertEquals("2024 · Drama, Música, Historia · 2 h 21 min · 7,1", d.metaLine)
    }

    @Test
    fun seriesShowsSeasonsAndNoRatingWithoutVotes() {
        val d = TmdbDetails.parse(MediaType.TV, TV_BODY)!!
        assertNull(d.overview)
        assertNull(d.rating)
        assertEquals(2, d.seasons)
        assertEquals("2025 · Comedia · 2 temporadas", d.metaLine)
        assertTrue(d.cast.isEmpty())
    }

    @Test
    fun theTrailerIsSpanishThenEnglishAndOnlyFromYouTube() {
        fun video(key: String, type: String, lang: String, site: String = "YouTube") =
            mapOf("key" to key, "type" to type, "iso_639_1" to lang, "site" to site)
        val english = video("english1", "Trailer", "en")
        val teaser = video("teaser_es", "Teaser", "es")
        val spanish = video("spanish1", "Trailer", "es")
        val official = video("official", "Trailer", "es") + ("official" to true)
        assertEquals("english1", TmdbDetails.pickTrailer(listOf(teaser, english)))
        assertEquals("official", TmdbDetails.pickTrailer(listOf(english, spanish, official)))
        assertEquals("teaser_es", TmdbDetails.pickTrailer(listOf(teaser)))
        assertNull(
            TmdbDetails.pickTrailer(
                listOf(
                    video("vimeo123", "Trailer", "es", site = "Vimeo"),
                    video("clip1234", "Clip", "es"),
                    video("a&b=c?", "Trailer", "es"),
                )
            )
        )
    }

    @Test
    fun theTrailerSurvivesTheCache() {
        val d = TmdbDetails.parse(MediaType.MOVIE, MOVIE_BODY)!!.copy(trailer = "abcdefgh")
        @Suppress("UNCHECKED_CAST")
        val back = TitleDetails.fromMap(Json.parse(jsonWrite(d.toMap())) as Map<String, Any?>)
        assertEquals("abcdefgh", back?.trailer)
    }

    @Test
    fun formats() {
        assertEquals("45 min", TitleDetails.formatRuntime(45))
        assertEquals("2 h", TitleDetails.formatRuntime(120))
        assertEquals("1 temporada", TitleDetails.formatSeasons(1))
    }

    @Test
    fun malformedIsNull() {
        assertNull(TmdbDetails.parse(MediaType.MOVIE, "{\"id\":"))
        assertNull(TmdbDetails.parse(MediaType.MOVIE, "{\"title\":\"x\"}"))
    }

    @Test
    fun mapRoundTrip() {
        val d = TmdbDetails.parse(MediaType.MOVIE, MOVIE_BODY)!!
        val back =
            TitleDetails.fromMap(Json.parse(jsonWrite(d.toMap())).let { it as Map<String, Any?> })
        assertEquals(d, back)
    }
}

class TitleDetailsServiceTest {
    private class Fake(val routes: MutableMap<String, String> = mutableMapOf()) : HttpGet {
        val calls = mutableListOf<String>()
        var offline = false

        override fun get(url: String, bearer: String?): HttpResponse {
            calls += url
            if (offline) throw IOException("down")
            val path = url.removePrefix(Tmdb.HOST).substringBefore("&api_key=")
            return routes[path]?.let { HttpResponse(200, it) } ?: HttpResponse(404, "{}")
        }
    }

    private fun service(http: Fake, key: String? = "k", now: () -> Long = { 0L }) =
        TmdbService(
            http,
            TmdbCache(
                File.createTempFile("det", "").also {
                    it.delete()
                    it.deleteOnExit()
                },
                clock = now,
            ),
        ) {
            key
        }

    @Test
    fun noKeyIsNullWithoutNetwork() {
        val http = Fake()
        assertNull(service(http, key = null).titleDetails(MediaType.MOVIE, 42))
        assertTrue(http.calls.isEmpty())
    }

    @Test
    fun fetchesOnceThenServesFromCache() {
        val http = Fake(mutableMapOf(TmdbDetails.path(MediaType.MOVIE, 42) to MOVIE_BODY))
        val svc = service(http)
        assertEquals(141, svc.titleDetails(MediaType.MOVIE, 42)?.runtimeMin)
        assertEquals(141, svc.titleDetails(MediaType.MOVIE, 42)?.runtimeMin)
        assertEquals(1, http.calls.size)
    }

    @Test
    fun missingSpanishOverviewFallsBackToEnglish() {
        val http =
            Fake(
                mutableMapOf(
                    TmdbDetails.path(MediaType.TV, 7) to TV_BODY,
                    TmdbDetails.fallbackPath(MediaType.TV, 7) to
                        """{"id":7,"overview":"A film studio comedy."}""",
                )
            )
        val d = service(http).titleDetails(MediaType.TV, 7)!!
        assertEquals("A film studio comedy.", d.overview)
        assertEquals(2, d.seasons)
    }

    @Test
    fun noOverviewAnywhereStaysNull() {
        val http = Fake(mutableMapOf(TmdbDetails.path(MediaType.TV, 7) to TV_BODY))
        assertNull(service(http).titleDetails(MediaType.TV, 7)!!.overview)
    }

    @Test
    fun offlineWithNothingCachedIsNullAndStaleIsServed() {
        val http = Fake(mutableMapOf(TmdbDetails.path(MediaType.MOVIE, 42) to MOVIE_BODY))
        var now = 0L
        val svc = service(http, now = { now })
        http.offline = true
        assertNull(svc.titleDetails(MediaType.MOVIE, 42))
        http.offline = false
        assertEquals(141, svc.titleDetails(MediaType.MOVIE, 42)?.runtimeMin)
        now = TmdbCache.TTL_MS + 1
        http.offline = true
        assertEquals(141, svc.titleDetails(MediaType.MOVIE, 42)?.runtimeMin)
    }

    @Test
    fun serverErrorIsNull() {
        assertNull(service(Fake()).titleDetails(MediaType.MOVIE, 1))
    }
}
