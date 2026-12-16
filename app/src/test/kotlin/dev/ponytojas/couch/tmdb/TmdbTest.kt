package dev.ponytojas.couch.tmdb

import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun <T : Any> assertNotNull(v: T?): T {
    org.junit.Assert.assertNotNull(v)
    return v!!
}

class JsonTest {
    @Test
    fun roundTrip() {
        val v = mapOf("a" to listOf(1, 2.5, "x\"y\n", null, true), "b" to mapOf("c" to "é"))
        val back = Json.parse(jsonWrite(v)) as Map<*, *>
        assertEquals(listOf(1.0, 2.5, "x\"y\n", null, true), back["a"])
        assertEquals(mapOf("c" to "é"), back["b"])
    }

    @Test
    fun malformedIsNull() {
        assertNull(Json.parse("{\"a\":"))
        assertNull(Json.parse("[1,2"))
        assertNull(Json.parse("{} x"))
        assertNull(Json.parse(""))
    }
}

class TmdbParsingTest {
    private val tv = MediaType.TV

    @Test
    fun searchPathHasLanguageYearAndEncoding() {
        val p = Tmdb.searchPath(TmdbQuery("Pluribus & Co", 2025, tv))
        assertEquals(
            "/3/search/tv?language=es-ES&query=Pluribus+%26+Co&first_air_date_year=2025",
            p,
        )
        assertTrue(Tmdb.searchPath(TmdbQuery("Dune", 2021, MediaType.MOVIE)).endsWith("&year=2021"))
        assertTrue("year" !in Tmdb.searchPath(TmdbQuery("Dune", null, MediaType.MOVIE)))
    }

    private val searchBody =
        """{"results":[
          {"id":1,"name":"The Studio Show","original_name":"Other","first_air_date":"2020-01-01"},
          {"id":2,"name":"The Studio","original_name":"The Studio","first_air_date":"2025-03-26"},
          {"id":3,"title":"X","release_date":""}]}"""

    @Test
    fun searchParsesTitlesAndYears() {
        val hits = Tmdb.parseSearch(tv, searchBody)
        assertEquals(listOf(1, 2, 3), hits.map { it.id })
        assertEquals(2025, hits[1].year)
        assertNull(hits[2].year)
    }

    @Test
    fun matchPrefersExactTitleAndYear() {
        val hits = Tmdb.parseSearch(tv, searchBody)
        assertEquals(2, Tmdb.pickMatch(hits, TmdbQuery("the studio", 2025, tv))?.id)
        assertEquals(2, Tmdb.pickMatch(hits, TmdbQuery("The  Studio!", null, tv))?.id)
        // right title, wrong year: a miss is better than a wrong picture
        assertNull(Tmdb.pickMatch(hits, TmdbQuery("The Studio", 1999, tv)))
        assertNull(Tmdb.pickMatch(hits, TmdbQuery("Something else", 2025, tv)))
        assertNull(Tmdb.pickMatch(hits, TmdbQuery("", 2025, tv)))
    }

    @Test
    fun matchIgnoresAccentsAndCase() {
        val hits =
            Tmdb.parseSearch(
                MediaType.MOVIE,
                """{"results":[{"id":9,"title":"Amélie","release_date":"2001-04-25"}]}""",
            )
        assertEquals(9, Tmdb.pickMatch(hits, TmdbQuery("AMELIE", 2001, MediaType.MOVIE))?.id)
    }

    private fun img(path: String, lang: String?, w: Int, vote: Double) =
        mapOf(
            "file_path" to path,
            "iso_639_1" to lang,
            "width" to w.toDouble(),
            "vote_average" to vote,
        )

    @Test
    fun backdropIsTextFreeAndBestVoted() {
        val list =
            listOf(
                img("/es.jpg", "es", 3840, 9.0),
                img("/a.jpg", null, 1920, 5.0),
                img("/b.jpg", null, 1920, 6.5),
                img("/c.jpg", null, 3840, 6.5),
            )
        assertEquals("/c.jpg", Tmdb.pickBackdrop(list, "/default.jpg"))
        // nothing text-free: the title's own default backdrop
        assertEquals(
            "/default.jpg",
            Tmdb.pickBackdrop(listOf(img("/es.jpg", "es", 1, 1.0)), "/default.jpg"),
        )
        assertNull(Tmdb.pickBackdrop(emptyList(), null))
    }

    @Test
    fun logoPrefersSpanishThenEnglishThenAnyAndOnlyPng() {
        val logos =
            listOf(
                img("/de.png", "de", 500, 9.0),
                img("/en.png", "en", 500, 5.0),
                img("/es.svg", "es", 500, 9.0),
                img("/es2.png", "es", 500, 3.0),
                img("/en2.png", "en", 500, 8.0),
            )
        assertEquals("/es2.png", Tmdb.pickLogo(logos))
        assertEquals("/en2.png", Tmdb.pickLogo(logos.filter { it.get("iso_639_1") != "es" }))
        assertEquals("/de.png", Tmdb.pickLogo(logos.filter { it.get("iso_639_1") == "de" }))
        assertNull(Tmdb.pickLogo(listOf(img("/x.svg", "es", 1, 1.0))))
    }

    @Test
    fun logoWithoutLanguageComesLast() {
        val logos = listOf(img("/none.png", null, 500, 9.0), img("/fr.png", "fr", 500, 1.0))
        assertEquals("/fr.png", Tmdb.pickLogo(logos))
    }

    @Test
    fun detailsGiveMetadataImagesAndProviders() {
        val body =
            """{"id":42,"name":"Show","first_air_date":"2019-05-01","vote_average":8.14,"vote_count":120,
            "backdrop_path":"/d.jpg","genres":[{"id":1,"name":"Drama"},{"id":2,"name":"Comedia"}],
            "images":{"backdrops":[{"file_path":"/t.jpg","iso_639_1":null,"width":1920,"vote_average":5}],
                      "logos":[{"file_path":"/l.png","iso_639_1":"es","width":500,"vote_average":5}]},
            "watch/providers":{"results":{"ES":{"flatrate":[{"provider_id":1899},{"provider_id":8}]},
                                          "US":{"flatrate":[{"provider_id":337}]}}}}"""
        val e = assertNotNull(Tmdb.parseDetails(tv, body))
        assertEquals("/t.jpg", e.backdrop)
        assertEquals("/l.png", e.logo)
        assertEquals("2019 · Drama · 8,1", e.metaLine)
        assertEquals(listOf(1899, 8), e.providers)
        assertEquals(
            e,
            Enrichment.fromMap(Json.parse(jsonWrite(e.toMap())).let { it as Map<String, Any?> }),
        )
    }

    @Test
    fun detailsWithoutVotesHaveNoRating() {
        val e =
            assertNotNull(
                Tmdb.parseDetails(tv, """{"id":1,"name":"N","vote_average":0,"vote_count":0}""")
            )
        assertNull(e.rating)
        assertNull(e.metaLine)
        assertTrue(e.providers.isEmpty())
    }

    @Test
    fun trendingKeepsMoviesAndSeriesInOrderUpToTwenty() {
        val items =
            (1..30).joinToString(",") {
                """{"id":$it,"media_type":"${if (it == 3) "person" else if (it % 2 == 0) "tv" else "movie"}"}"""
            }
        val t = Tmdb.parseTrending("""{"results":[$items]}""")
        assertEquals(20, t.size)
        assertEquals(1, t.first().second)
        assertTrue(t.none { it.second == 3 })
        assertEquals(MediaType.TV, t[1].first)
    }
}

class ProviderMapTest {
    @Test
    fun firstProviderWithAnInstalledAppWins() {
        val installed = setOf("com.wbd.stream", "com.other")
        assertEquals("com.wbd.stream", ProviderMap.resolve(listOf(8, 1899), installed))
        assertNull(ProviderMap.resolve(listOf(8, 119), installed))
        assertNull(ProviderMap.resolve(emptyList(), installed))
    }

    private val body =
        """{"results":[{"provider_id":8,"provider_name":"Netflix"},
           {"provider_id":9999,"provider_name":"Amazon Prime Video"},
           {"provider_id":1,"provider_name":"Disney+"},
           {"provider_id":2,"provider_name":"Movistar Plus+"},
           {"provider_id":3,"provider_name":"Filmin"}]}"""

    @Test
    fun runtimeTableMatchesByNameOverTheFallback() {
        val table = ProviderMap.table(ProviderMap.parseProviders(body))
        assertEquals(listOf("com.amazon.amazonvideo.livingroom"), table[9999])
        assertEquals(listOf("com.disney.disneyplus"), table[1])
        assertEquals(listOf("com.movistarplus.tv"), table[2])
        assertNull(table[3])
        // The fallback ids stay for providers the list did not mention.
        assertEquals(listOf("com.wbd.stream"), table[1899])
        val installed = setOf("com.amazon.amazonvideo.livingroom")
        assertEquals(
            "com.amazon.amazonvideo.livingroom",
            ProviderMap.resolve(listOf(9999), installed, table),
        )
        assertNull(ProviderMap.resolve(listOf(9999), installed))
    }

    @Test
    fun playsAndNormalisedNames() {
        val table = ProviderMap.table(ProviderMap.parseProviders(body))
        assertTrue(ProviderMap.plays(listOf(3, 8), "com.netflix.ninja", table))
        assertTrue(!ProviderMap.plays(listOf(3), "com.netflix.ninja", table))
        assertEquals(ProviderMap.normalizeName("Disney Plus"), ProviderMap.normalizeName("Disney+"))
        assertTrue(ProviderMap.isProviderApp("com.netflix.ninja"))
        assertTrue(!ProviderMap.isProviderApp("com.google.android.youtube.tv"))
    }
}

class ProviderTopTest {
    @Test
    fun appleTvPlusRenamedOrNotStillMapsToTheAppleApp() {
        val pkg = "com.apple.atve.sony.appletv"
        for (name in listOf("Apple TV Plus", "Apple TV+", "Apple TV")) {
            val table =
                ProviderMap.table(
                    ProviderMap.parseProviders(
                        """{"results":[{"provider_id":350,"provider_name":"$name"}]}"""
                    )
                )
            assertEquals(listOf(pkg), table[350])
            assertEquals(listOf(350), ProviderMap.idsOf(pkg, table))
        }
    }

    @Test
    fun spanishStreamingAppsAreNamed() {
        val table =
            ProviderMap.table(
                ProviderMap.parseProviders(
                    """{"results":[{"provider_id":62,"provider_name":"Atresplayer"},
                       {"provider_id":541,"provider_name":"RTVE Play"}]}"""
                )
            )
        assertEquals(listOf("com.antena3.atresplayer.tv"), table[62])
        assertTrue("rtve.tablet.android" in table.getValue(541))
    }

    @Test
    fun discoverIsMergedByPopularity() {
        val tv = """{"results":[{"id":1,"popularity":50.5},{"id":2,"popularity":10.0}]}"""
        val movie = """{"results":[{"id":3,"popularity":70.0},{"id":4,"popularity":1.0}]}"""
        val top =
            Tmdb.mergeTop(
                listOf(
                    Tmdb.parseDiscover(MediaType.TV, tv),
                    Tmdb.parseDiscover(MediaType.MOVIE, movie),
                )
            )
        assertEquals(
            listOf(
                MediaType.MOVIE to 3,
                MediaType.TV to 1,
                MediaType.TV to 2,
                MediaType.MOVIE to 4,
            ),
            top,
        )
        val path = Tmdb.discoverPath(MediaType.TV, listOf(350, 2))
        assertTrue("with_watch_providers=350%7C2" in path && "watch_region=ES" in path)
    }
}

class TmdbCacheTest {
    private fun dir() =
        File.createTempFile("tmdb", "").let {
            it.delete()
            it.also { d -> d.deleteOnExit() }
        }

    @Test
    fun freshWithinTtlThenExpired() {
        var now = 1_000L
        val c = TmdbCache(dir(), ttlMs = 100, clock = { now })
        assertNull(c.read("k"))
        c.write("k", mapOf("id" to 5))
        assertEquals(mapOf("id" to 5.0), c.fresh("k")?.value)
        now += 99
        assertNotNull(c.fresh("k"))
        now += 1
        assertNull(c.fresh("k"))
        // expired entries stay readable (served stale when the network is down)
        assertNotNull(c.read("k"))
    }

    @Test
    fun twelveHoursByDefault() {
        assertEquals(12 * 60 * 60 * 1000L, TmdbCache.TTL_MS)
    }

    @Test
    fun corruptFileIsDropped() {
        val d = dir()
        val c = TmdbCache(d)
        c.write("k", "v")
        d.listFiles()!!.single().writeText("not json")
        assertNull(c.read("k"))
        assertTrue(d.listFiles()!!.isEmpty())
    }
}

class TmdbServiceTest {
    private class Fake(val routes: MutableMap<String, HttpResponse> = mutableMapOf()) : HttpGet {
        // Details are fetched on several threads at once.
        val calls: MutableList<String> = java.util.Collections.synchronizedList(mutableListOf())
        @Volatile var offline = false

        override fun get(url: String, bearer: String?): HttpResponse {
            calls += url
            if (offline) throw IOException("down")
            val path =
                url.removePrefix(Tmdb.HOST)
                    .substringBefore("?api_key=")
                    .substringBefore("&api_key=")
            return routes[path] ?: HttpResponse(404, "{}")
        }
    }

    private val q = TmdbQuery("The Studio", 2025, MediaType.TV)
    private val search = Tmdb.searchPath(q)
    private val details = Tmdb.detailsPath(MediaType.TV, 7)
    private val detailsBody =
        """{"id":7,"name":"The Studio","first_air_date":"2025-03-26","backdrop_path":"/b.jpg",
           "genres":[{"name":"Comedia"}],"vote_average":8.0,"vote_count":10}"""

    private fun service(http: Fake, key: String?, now: () -> Long = { 0L }) =
        TmdbService(
            http,
            TmdbCache(
                File.createTempFile("svc", "")
                    .let {
                        it.delete()
                        it
                    }
                    .also { it.deleteOnExit() },
                clock = now,
            ),
        ) {
            key
        }

    @Test
    fun noKeyMeansNoNetworkAndNoResult() {
        val http = Fake()
        val s = service(http, null)
        assertNull(s.enrich(q))
        assertTrue(s.trending().isEmpty())
        assertEquals(KeyState.NONE, s.validate())
        assertTrue(http.calls.isEmpty())
    }

    @Test
    fun enrichSearchesOnceThenServesFromCache() {
        val http =
            Fake(
                mutableMapOf(
                    search to
                        HttpResponse(
                            200,
                            """{"results":[{"id":7,"name":"The Studio","first_air_date":"2025-03-26"}]}""",
                        ),
                    details to HttpResponse(200, detailsBody),
                )
            )
        val s = service(http, "abc")
        assertEquals("/b.jpg", s.enrich(q)?.backdrop)
        val n = http.calls.size
        assertEquals(2, n)
        assertEquals("/b.jpg", s.enrich(q)?.backdrop)
        assertEquals(n, http.calls.size) // fresh: no network
        assertTrue(http.calls.all { it.contains("api_key=abc") })
    }

    @Test
    fun missesAreCachedToo() {
        val http = Fake(mutableMapOf(search to HttpResponse(200, """{"results":[]}""")))
        val s = service(http, "abc")
        assertNull(s.enrich(q))
        assertNull(s.enrich(q))
        assertEquals(1, http.calls.size)
    }

    @Test
    fun staleEntriesRefreshAfterTtl() {
        var now = 0L
        val http = Fake(mutableMapOf(search to HttpResponse(200, """{"results":[]}""")))
        val s = service(http, "abc") { now }
        s.enrich(q)
        now += TmdbCache.DETAILS_TTL_MS
        s.enrich(q)
        assertEquals(2, http.calls.size)
    }

    @Test
    fun offlineServesStaleAndNeverCachesFailures() {
        var now = 0L
        val http =
            Fake(
                mutableMapOf(
                    search to
                        HttpResponse(
                            200,
                            """{"results":[{"id":7,"name":"The Studio","first_air_date":"2025-03-26"}]}""",
                        ),
                    details to HttpResponse(200, detailsBody),
                )
            )
        val s = service(http, "abc") { now }
        assertNotNull(s.enrich(q))
        now += TmdbCache.DETAILS_TTL_MS * 2
        http.offline = true
        assertEquals("/b.jpg", s.enrich(q)?.backdrop) // stale beats nothing
        val other = TmdbQuery("Never seen", null, MediaType.MOVIE)
        assertNull(s.enrich(other))
        http.offline = false
        http.routes[Tmdb.searchPath(other)] = HttpResponse(200, """{"results":[]}""")
        assertNull(s.enrich(other)) // fetched (and cached as a miss) now, offline was not cached
    }

    @Test
    fun validateStates() {
        val ok = Fake(mutableMapOf(Tmdb.CONFIGURATION_PATH to HttpResponse(200, "{}")))
        assertEquals(KeyState.VALID, service(ok, "k").validate())
        val bad = Fake(mutableMapOf(Tmdb.CONFIGURATION_PATH to HttpResponse(401, "{}")))
        assertEquals(KeyState.INVALID, service(bad, "k").validate())
        val off = Fake().also { it.offline = true }
        assertEquals(KeyState.OFFLINE, service(off, "k").validate())
        val flaky = Fake(mutableMapOf(Tmdb.CONFIGURATION_PATH to HttpResponse(503, "{}")))
        assertEquals(KeyState.OFFLINE, service(flaky, "k").validate())
    }

    @Test
    fun v4TokenGoesInTheHeaderNotTheUrl() {
        var bearer: String? = "unset"
        var url = ""
        val s =
            TmdbService(
                { u, b ->
                    url = u
                    bearer = b
                    HttpResponse(200, "{}")
                },
                TmdbCache(
                    File.createTempFile("v4tok", "").let {
                        it.delete()
                        it
                    }
                ),
            ) {
                "aaa.bbb.ccc"
            }
        s.validate()
        assertEquals("aaa.bbb.ccc", bearer)
        assertTrue("api_key" !in url && "aaa" !in url)
    }

    @Test
    fun trendingFetchesDetailsAndCaches() {
        val http =
            Fake(
                mutableMapOf(
                    Tmdb.TRENDING_PATH to
                        HttpResponse(200, """{"results":[{"id":7,"media_type":"tv"}]}"""),
                    details to HttpResponse(200, detailsBody),
                )
            )
        val s = service(http, "abc")
        assertEquals(listOf(7), s.trending().map { it.id })
        val n = http.calls.size
        assertEquals(listOf(7), s.trending().map { it.id })
        assertEquals(n, http.calls.size)
    }

    /** Twelve series on provider 350, most popular first, each with details. */
    private fun providerRoutes(): MutableMap<String, HttpResponse> {
        val results = (1..12).joinToString(",") { """{"id":$it,"popularity":${100 - it}}""" }
        val routes =
            (1..12).associateTo(mutableMapOf()) {
                Tmdb.detailsPath(MediaType.TV, it) to
                    HttpResponse(200, """{"id":$it,"name":"S$it","backdrop_path":"/$it.jpg"}""")
            }
        routes[Tmdb.discoverPath(MediaType.TV, listOf(350))] =
            HttpResponse(200, """{"results":[$results]}""")
        routes[Tmdb.discoverPath(MediaType.MOVIE, listOf(350))] =
            HttpResponse(200, """{"results":[]}""")
        return routes
    }

    @Test
    fun providerTopChangesFromOneDayToTheNext() {
        val s = service(Fake(providerRoutes()), "abc")
        val first = s.providerTop(listOf(350), day = 20).map { it.id }
        val second = s.providerTop(listOf(350), day = 21).map { it.id }
        assertTrue(first.first() != second.first())
        assertTrue(first.take(6).none { it in second.take(6) })
    }

    @Test
    fun staleListsServedOfflineAreReportedAsOutOfReach() {
        var now = 0L
        val http = Fake(providerRoutes())
        val s = service(http, "abc") { now }
        val ids = s.providerTop(listOf(350), day = 20).map { it.id }
        assertEquals(0, s.unreachable)
        // The TV wakes the next evening and its Wi-Fi is not up yet.
        now += 24L * 60 * 60 * 1000
        http.offline = true
        assertEquals(ids, s.providerTop(listOf(350), day = 20).map { it.id })
        assertTrue(s.unreachable > 0)
        // Wi-Fi is back: only the lists are asked for again, the titles' details are still good.
        val before = s.unreachable
        http.offline = false
        http.calls.clear()
        s.providerTop(listOf(350), day = 20)
        assertEquals(before, s.unreachable)
        assertEquals(2, http.calls.size)
    }

    @Test
    fun titlesOutOfReachAreReplacedByStoredOnes() {
        val http = Fake(providerRoutes())
        val s = service(http, "abc")
        val stored = s.providerTop(listOf(350), day = 20).map { it.id }
        http.offline = true
        val next = s.providerTop(listOf(350), day = 21).map { it.id }
        assertTrue(next.isNotEmpty() && next.all { it in stored })
    }

    @Test
    fun publishedTitlesKeepTheirLinkAndMustPlayInTheApp() {
        val film = TmdbQuery("Dune", null, MediaType.MOVIE)
        val none = HttpResponse(200, """{"results":[]}""")
        val hit = HttpResponse(200, """{"results":[{"id":7,"name":"The Studio"}]}""")
        val http =
            Fake(
                mutableMapOf(
                    Tmdb.searchPath(film) to none,
                    Tmdb.searchPath(film.copy(type = MediaType.TV)) to none,
                    Tmdb.searchPath(TmdbQuery("The Studio", null, MediaType.TV)) to hit,
                    details to HttpResponse(200, detailsBody),
                )
            )
        val links =
            listOf(
                TitleLink("a", "Dune", "x", null, null),
                TitleLink("a", "The Studio - Temporada 1", "y", null, null),
            )
        val s = service(http, "abc")
        assertEquals(
            listOf(7 to "y"),
            s.published(links, 0) { true }.map { it.first.id to it.second.link },
        )
        assertTrue(s.published(links, 0) { false }.isEmpty())
    }

    @Test
    fun forYouPrefersSharedTitlesPlayableHereAndSkipsTheSeeds() {
        val routes =
            (1..5).associateTo(mutableMapOf()) {
                Tmdb.detailsPath(MediaType.TV, it) to
                    HttpResponse(200, """{"id":$it,"name":"S$it","backdrop_path":"/$it.jpg"}""")
            }
        routes[Tmdb.similarPath(MediaType.TV, 1)] =
            HttpResponse(200, """{"results":[{"id":2},{"id":3},{"id":4}]}""")
        routes[Tmdb.similarPath(MediaType.TV, 2)] =
            HttpResponse(200, """{"results":[{"id":5,"media_type":"tv"},{"id":4},{"id":1}]}""")
        val s = service(Fake(routes), "abc")
        val seeds =
            listOf(1, 2).map {
                Enrichment(it, MediaType.TV, "S$it", null, null, null, null, null, emptyList())
            }
        val picks = s.forYou(seeds, day = 0) { it.id != 3 }
        assertEquals(listOf(4 to "S2", 5 to "S2"), picks.map { it.first.id to it.second })
        assertTrue(service(Fake(), null).forYou(seeds, 0) { true }.isEmpty())
    }

    @Test
    fun providersAreFetchedOnceMergedAndCached() {
        val http =
            Fake(
                mutableMapOf(
                    Tmdb.PROVIDERS_MOVIE_PATH to
                        HttpResponse(
                            200,
                            """{"results":[{"provider_id":8,"provider_name":"Netflix"}]}""",
                        ),
                    Tmdb.PROVIDERS_TV_PATH to
                        HttpResponse(
                            200,
                            """{"results":[{"provider_id":8,"provider_name":"Netflix"},
                               {"provider_id":5,"provider_name":"Filmin"}]}""",
                        ),
                )
            )
        val s = service(http, "abc")
        assertEquals(listOf(8, 5), s.providers().map { it.first })
        val n = http.calls.size
        assertEquals(2, s.providers().size)
        assertEquals(n, http.calls.size)
        assertTrue(service(Fake(), null).providers().isEmpty())
    }

    @Test
    fun validationIsRememberedForTheTtlButOfflineIsNot() {
        var now = 0L
        val ok = Fake(mutableMapOf(Tmdb.CONFIGURATION_PATH to HttpResponse(200, "{}")))
        val s = service(ok, "k") { now }
        assertEquals(KeyState.VALID, s.validateCached())
        assertEquals(KeyState.VALID, s.validateCached())
        assertEquals(1, ok.calls.size)
        now += TmdbCache.TTL_MS
        s.validateCached()
        assertEquals(2, ok.calls.size)
        val off = Fake().also { it.offline = true }
        val s2 = service(off, "k")
        assertEquals(KeyState.OFFLINE, s2.validateCached())
        s2.validateCached()
        assertEquals(2, off.calls.size)
    }

    @Test
    fun errorStatusesTimeoutsAndGarbageNeverThrowOrGetCached() {
        for (status in listOf(401, 429, 500, 503)) {
            val http = Fake(mutableMapOf(search to HttpResponse(status, "{}")))
            val s = service(http, "abc")
            assertNull(s.enrich(q))
        }
        val bad = Fake(mutableMapOf(search to HttpResponse(200, "<html>not json")))
        assertNull(service(bad, "abc").enrich(q))
        val truncated = Fake(mutableMapOf(search to HttpResponse(200, "{\"results\":[{\"id\":")))
        assertNull(service(truncated, "abc").enrich(q))
        val timeout =
            object : HttpGet {
                override fun get(url: String, bearer: String?): HttpResponse =
                    throw java.net.SocketTimeoutException("slow")
            }
        assertNull(
            TmdbService(timeout, TmdbCache(File.createTempFile("tmp", "").also { it.delete() })) {
                    "abc"
                }
                .enrich(q)
        )
        val odd =
            object : HttpGet {
                override fun get(url: String, bearer: String?): HttpResponse =
                    throw IllegalStateException("odd")
            }
        val svc =
            TmdbService(odd, TmdbCache(File.createTempFile("tmp", "").also { it.delete() })) {
                "abc"
            }
        assertNull(svc.enrich(q))
        assertEquals(KeyState.OFFLINE, svc.validate())
    }
}
