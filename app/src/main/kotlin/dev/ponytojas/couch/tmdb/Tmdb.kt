package dev.ponytojas.couch.tmdb

import dev.ponytojas.couch.core.Episode
import dev.ponytojas.couch.core.WatchNextItem
import dev.ponytojas.couch.tmdb.Json.arr
import dev.ponytojas.couch.tmdb.Json.int
import dev.ponytojas.couch.tmdb.Json.num
import dev.ponytojas.couch.tmdb.Json.obj
import dev.ponytojas.couch.tmdb.Json.str
import java.text.Normalizer
import java.time.LocalDate
import java.time.format.DateTimeParseException

enum class MediaType(val path: String) {
    MOVIE("movie"),
    TV("tv");

    companion object {
        fun of(path: String?) = entries.firstOrNull { it.path == path }
    }
}

/** What to look up: the title (and year when known) of a Continue Watching item. */
data class TmdbQuery(val title: String, val year: Int?, val type: MediaType)

data class SearchHit(
    val id: Int,
    val title: String,
    val originalTitle: String?,
    val year: Int?,
)

/** The lookup for a Continue Watching item: its title, year when known, series or film. */
fun queryFor(item: WatchNextItem) =
    TmdbQuery(item.title.trim(), item.year, if (item.isSeries) MediaType.TV else MediaType.MOVIE)

/** What a title is like, for the recommendations: TMDB ids, plus the maker's name to show. */
data class Traits(
    /** Film genre ids; a series' own genres are mapped to them. */
    val genres: List<Int> = emptyList(),
    val keywords: List<Int> = emptyList(),
    /** Director or creators first, then the top of the cast. */
    val people: List<Int> = emptyList(),
    /** The director's or first creator's name. */
    val maker: String? = null,
    /** Minutes: the film, or one episode. */
    val runtime: Int? = null,
    val votes: Int = 0,
) {
    /** Whether the first of [people] is [maker]. */
    val makerId: Int?
        get() = if (maker != null) people.firstOrNull() else null

    fun toMap(): Map<String, Any?> =
        mapOf(
            "g" to genres,
            "k" to keywords,
            "p" to people,
            "m" to maker,
            "r" to runtime,
            "v" to votes,
        )

    companion object {
        fun fromMap(m: Map<String, Any?>?): Traits {
            m ?: return Traits()
            fun ids(key: String) = m[key].arr().mapNotNull { it.int() }
            return Traits(
                ids("g"),
                ids("k"),
                ids("p"),
                m["m"].str(),
                m["r"].int(),
                m["v"].int() ?: 0,
            )
        }
    }
}

/** Everything the hero and the recommendation cards need about one title. */
data class Enrichment(
    val id: Int,
    val type: MediaType,
    val title: String,
    /** TMDB file path of the text-free backdrop (w1280), or null. */
    val backdrop: String?,
    /** TMDB file path of the title logo (PNG, w500), or null. */
    val logo: String?,
    val year: Int?,
    val genre: String?,
    val rating: Double?,
    /** `watch/providers.results.ES.flatrate` provider ids. */
    val providers: List<Int>,
    /** The title in its own language, when it is another one. */
    val original: String? = null,
    /** A series' last and next episodes. */
    val episodes: List<Episode> = emptyList(),
    val traits: Traits = Traits(),
) {
    /** "2019 · Drama · 8,1": year, first genre and rating, whatever is known. */
    val metaLine: String?
        get() =
            listOfNotNull(
                    year?.toString(),
                    genre,
                    rating?.let { "%.1f".format(it).replace('.', ',') },
                )
                .joinToString(" · ")
                .ifEmpty { null }

    fun toMap(): Map<String, Any?> =
        mapOf(
            "id" to id,
            "type" to type.path,
            "title" to title,
            "backdrop" to backdrop,
            "logo" to logo,
            "year" to year,
            "genre" to genre,
            "rating" to rating,
            "providers" to providers,
            "original" to original,
            "episodes" to
                episodes.map {
                    mapOf("s" to it.season, "n" to it.number, "d" to it.airDate.toString())
                },
            "traits" to traits.toMap(),
        )

    companion object {
        fun fromMap(m: Map<String, Any?>?): Enrichment? {
            m ?: return null
            val id = m["id"].int() ?: return null
            val type = MediaType.of(m["type"].str()) ?: return null
            return Enrichment(
                id,
                type,
                m["title"].str() ?: return null,
                m["backdrop"].str(),
                m["logo"].str(),
                m["year"].int(),
                m["genre"].str(),
                m["rating"].num(),
                m["providers"].arr().mapNotNull { it.int() },
                m["original"].str(),
                m["episodes"].arr().mapNotNull {
                    Tmdb.episode(it.obj(), season = "s", number = "n", date = "d")
                },
                Traits.fromMap(m["traits"].obj()),
            )
        }
    }
}

private data class Image(
    val path: String,
    val lang: String?,
    val width: Int,
    val vote: Double,
)

object Tmdb {
    const val HOST = "https://api.themoviedb.org"
    const val IMAGES = "https://image.tmdb.org/t/p"
    const val LANGUAGE = "es-ES"
    const val REGION = "ES"
    const val TRENDING_COUNT = 20

    fun backdropUrl(path: String) = "$IMAGES/w1280$path"

    fun logoUrl(path: String) = "$IMAGES/w500$path"

    /** Card-sized backdrop (the row cards are 400 px wide, so 780 is plenty). */
    fun cardUrl(path: String) = "$IMAGES/w780$path"

    /** List-sized backdrop. */
    fun thumbUrl(path: String) = "$IMAGES/w300$path"

    /** Films, series and people by name, best match first. */
    fun searchAllPath(text: String) = "/3/search/multi?language=$LANGUAGE&query=${encode(text)}"

    fun searchPath(q: TmdbQuery): String {
        val year =
            q.year?.let {
                "&" + (if (q.type == MediaType.MOVIE) "year=" else "first_air_date_year=") + it
            }
        return "/3/search/${q.type.path}?language=$LANGUAGE&query=${encode(q.title)}${year.orEmpty()}"
    }

    fun detailsPath(type: MediaType, id: Int) =
        "/3/${type.path}/$id?language=$LANGUAGE&append_to_response=images,watch/providers," +
            "keywords,credits" +
            "&include_image_language=null,es,en"

    /** Titles people who liked this one also like. */
    fun similarPath(type: MediaType, id: Int) =
        "/3/${type.path}/$id/recommendations?language=$LANGUAGE"

    const val CONFIGURATION_PATH = "/3/configuration"
    const val PROVIDERS_MOVIE_PATH =
        "/3/watch/providers/movie?language=$LANGUAGE&watch_region=$REGION"
    const val PROVIDERS_TV_PATH = "/3/watch/providers/tv?language=$LANGUAGE&watch_region=$REGION"

    /** Most popular titles of Spain on the given providers (flatrate), TMDB's popularity order. */
    fun discoverPath(type: MediaType, providerIds: List<Int>) =
        "/3/discover/${type.path}?language=$LANGUAGE&watch_region=$REGION" +
            "&with_watch_monetization_types=flatrate&sort_by=popularity.desc" +
            "&with_watch_providers=${providerIds.joinToString("%7C")}"

    /** Titles of one provider shown on a day. */
    const val PROVIDER_TOP_COUNT = 8

    /** Popular titles kept per provider; each day shows another part of them (`DailyMix`). */
    const val PROVIDER_POOL_COUNT = PROVIDER_TOP_COUNT * 3

    /** Today's trending list: the weekly one barely moves from one evening to the next. */
    const val TRENDING_PATH = "/3/trending/all/day?language=$LANGUAGE"

    private fun encode(s: String) = java.net.URLEncoder.encode(s, "UTF-8")

    // ---- search -----------------------------------------------------------------------------

    fun parseSearch(type: MediaType, body: String): List<SearchHit> =
        Json.parse(body).obj()?.get("results").arr().mapNotNull { r ->
            val o = r.obj() ?: return@mapNotNull null
            SearchHit(
                id = o["id"].int() ?: return@mapNotNull null,
                title = (o["title"] ?: o["name"]).str() ?: return@mapNotNull null,
                originalTitle = (o["original_title"] ?: o["original_name"]).str(),
                year = yearOf((o["release_date"] ?: o["first_air_date"]).str()),
            )
        }

    private fun yearOf(date: String?): Int? = date?.take(4)?.toIntOrNull()

    fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).filter { it.isLetterOrDigit() }

    /**
     * The hit that is the queried title: an exact (normalised) title match, preferring the year
     * when known; failing that a title that contains or is contained by the query with the same
     * year. A wrong picture is worse than none, so anything else is a miss.
     */
    fun pickMatch(hits: List<SearchHit>, q: TmdbQuery): SearchHit? {
        val want = normalize(q.title)
        if (want.isEmpty()) return null
        val top = hits.take(MATCH_WINDOW)
        fun named(h: SearchHit) =
            normalize(h.title) == want || h.originalTitle?.let { normalize(it) } == want
        val exact = top.filter { named(it) }
        if (exact.isNotEmpty()) {
            if (q.year == null) return exact.first()
            return exact.firstOrNull { it.year != null && Math.abs(it.year - q.year) <= 1 }
                ?: exact.firstOrNull { it.year == null }
        }
        if (q.year == null) return null
        return top.firstOrNull { h ->
            h.year == q.year &&
                normalize(h.title).let { t -> t.contains(want) || want.contains(t) } &&
                minOf(normalize(h.title).length, want.length) >= MIN_CONTAINED
        }
    }

    private const val MATCH_WINDOW = 5
    private const val MIN_CONTAINED = 4

    // ---- details ----------------------------------------------------------------------------

    private fun images(list: List<Any?>): List<Image> = list.mapNotNull { r ->
        val o = r.obj() ?: return@mapNotNull null
        Image(
            path = o["file_path"].str() ?: return@mapNotNull null,
            lang = o["iso_639_1"].str(),
            width = o["width"].int() ?: 0,
            vote = o["vote_average"].num() ?: 0.0,
        )
    }

    private val BY_QUALITY = compareByDescending<Image> { it.vote }.thenByDescending { it.width }

    /**
     * The text-free backdrop: `iso_639_1 == null` first (best voted, then widest); the title's own
     * default backdrop when there is none.
     */
    fun pickBackdrop(backdrops: List<Any?>, defaultPath: String?): String? =
        images(backdrops).filter { it.lang == null }.minWithOrNull(BY_QUALITY)?.path ?: defaultPath

    /** The title logo, PNG only: Spanish, then English, then any language, best voted first. */
    fun pickLogo(logos: List<Any?>): String? {
        val png = images(logos).filter { it.path.endsWith(".png", ignoreCase = true) }
        for (lang in listOf("es", "en")) {
            png.filter { it.lang == lang }
                .minWithOrNull(BY_QUALITY)
                ?.let {
                    return it.path
                }
        }
        return png.minWithOrNull(compareBy<Image> { it.lang == null }.then(BY_QUALITY))?.path
    }

    fun parseDetails(type: MediaType, body: String): Enrichment? {
        val o = Json.parse(body).obj() ?: return null
        val id = o["id"].int() ?: return null
        val imgs = o["images"].obj()
        val voteCount = o["vote_count"].int() ?: 0
        val flat =
            o["watch/providers"]
                .obj()
                ?.get("results")
                .obj()
                ?.get(REGION)
                .obj()
                ?.get("flatrate")
                .arr()
        val title = (o["title"] ?: o["name"]).str() ?: return null
        return Enrichment(
            id = id,
            type = type,
            title = title,
            backdrop = pickBackdrop(imgs?.get("backdrops").arr(), o["backdrop_path"].str()),
            logo = pickLogo(imgs?.get("logos").arr()),
            year = yearOf((o["release_date"] ?: o["first_air_date"]).str()),
            genre = o["genres"].arr().firstNotNullOfOrNull { it.obj()?.get("name").str() },
            rating = o["vote_average"].num()?.takeIf { voteCount > 0 && it > 0.0 },
            providers = flat.mapNotNull { it.obj()?.get("provider_id").int() },
            original = (o["original_title"] ?: o["original_name"]).str()?.takeIf { it != title },
            episodes =
                listOf("last_episode_to_air", "next_episode_to_air").mapNotNull {
                    episode(o[it].obj(), "season_number", "episode_number", "air_date")
                },
            traits = parseTraits(type, o),
        )
    }

    private fun parseTraits(type: MediaType, o: Map<String, Any?>): Traits {
        val credits = o["credits"].obj()
        val makers =
            if (type == MediaType.TV) o["created_by"].arr().mapNotNull { it.obj() }
            else
                credits
                    ?.get("crew")
                    .arr()
                    .mapNotNull { it.obj() }
                    .filter {
                        it["job"].str() == "Director"
                    }
        val cast =
            credits
                ?.get("cast")
                .arr()
                .mapNotNull { it.obj() }
                .sortedBy { it["order"].int() ?: Int.MAX_VALUE }
        // Series list theirs as "results", films as "keywords".
        val words = o["keywords"].obj()?.let { it["keywords"] ?: it["results"] }.arr()
        fun ids(list: List<Any?>) = list.mapNotNull { it.obj()?.get("id").int() }
        val lead = makers.firstOrNull { it["id"].int() != null }
        return Traits(
            genres = ids(o["genres"].arr()).flatMap { SERIES_GENRES[it] ?: listOf(it) }.distinct(),
            keywords = ids(words).take(MAX_KEYWORDS),
            people =
                (listOfNotNull(lead?.get("id").int()) +
                        ids(makers).take(MAX_MAKERS) +
                        ids(cast).take(MAX_CAST))
                    .distinct(),
            maker = lead?.get("name").str(),
            runtime =
                (if (type == MediaType.MOVIE) o["runtime"].int()
                    else
                        o["last_episode_to_air"].obj()?.get("runtime").int()
                            ?: o["episode_run_time"].arr().firstNotNullOfOrNull { it.int() })
                    ?.takeIf { it > 0 },
            votes = o["vote_count"].int() ?: 0,
        )
    }

    private const val MAX_KEYWORDS = 12
    private const val MAX_MAKERS = 2
    private const val MAX_CAST = 3

    /** Series genres as film ones: action and adventure, science fiction and fantasy, war. */
    private val SERIES_GENRES =
        mapOf(10759 to listOf(28, 12), 10765 to listOf(878, 14), 10768 to listOf(10752))

    internal fun episode(
        o: Map<String, Any?>?,
        season: String,
        number: String,
        date: String,
    ): Episode? {
        o ?: return null
        val aired =
            try {
                LocalDate.parse(o[date].str() ?: return null)
            } catch (_: DateTimeParseException) {
                return null
            }
        return Episode(o[season].int() ?: return null, o[number].int() ?: return null, aired)
    }

    // ---- trending ---------------------------------------------------------------------------

    /** Movies and series only, in TMDB's order, at most [TRENDING_COUNT]. */
    fun parseTrending(body: String): List<Pair<MediaType, Int>> =
        Json.parse(body)
            .obj()
            ?.get("results")
            .arr()
            .mapNotNull { r ->
                val o = r.obj() ?: return@mapNotNull null
                val type = MediaType.of(o["media_type"].str()) ?: return@mapNotNull null
                val id = o["id"].int() ?: return@mapNotNull null
                type to id
            }
            .take(TRENDING_COUNT)

    /** `/recommendations` results for a [type] title, best first. */
    fun parseSimilar(type: MediaType, body: String): List<Pair<MediaType, Int>> =
        Json.parse(body).obj()?.get("results").arr().mapNotNull { r ->
            val o = r.obj() ?: return@mapNotNull null
            val kind = o["media_type"].str()
            val of = if (kind == null) type else MediaType.of(kind) ?: return@mapNotNull null
            of to (o["id"].int() ?: return@mapNotNull null)
        }

    /** `/discover` results as (type, id, popularity); the caller merges movies and series. */
    fun parseDiscover(type: MediaType, body: String): List<Triple<MediaType, Int, Double>> =
        Json.parse(body).obj()?.get("results").arr().mapNotNull { r ->
            val o = r.obj() ?: return@mapNotNull null
            Triple(
                type,
                o["id"].int() ?: return@mapNotNull null,
                o["popularity"].num() ?: 0.0,
            )
        }

    /** Movies and series merged by popularity, at most [PROVIDER_POOL_COUNT]. */
    fun mergeTop(lists: List<List<Triple<MediaType, Int, Double>>>) =
        lists
            .flatten()
            .sortedByDescending { it.third }
            .take(PROVIDER_POOL_COUNT)
            .map { it.first to it.second }
}
