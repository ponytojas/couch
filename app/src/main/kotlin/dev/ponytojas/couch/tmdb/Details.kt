package dev.ponytojas.couch.tmdb

import dev.ponytojas.couch.tmdb.Json.arr
import dev.ponytojas.couch.tmdb.Json.int
import dev.ponytojas.couch.tmdb.Json.num
import dev.ponytojas.couch.tmdb.Json.obj
import dev.ponytojas.couch.tmdb.Json.str

/** What the detail sheet shows about one title (TMDB `/3/{movie|tv}/{id}` with credits). */
data class TitleDetails(
    val id: Int,
    val type: MediaType,
    val title: String,
    /** Spanish when TMDB has one, else English, else null. */
    val overview: String?,
    val year: Int?,
    val genres: List<String>,
    /** Film length in minutes (films only). */
    val runtimeMin: Int?,
    /** Number of seasons (series only). */
    val seasons: Int?,
    val rating: Double?,
    /** The top billed cast, at most [CAST_COUNT]. */
    val cast: List<String>,
    /** YouTube id of the trailer, or null. */
    val trailer: String? = null,
) {
    /** "2019 · Drama, Suspense · 2 h 15 min · 8,1" (a series: "3 temporadas"); what is known. */
    val metaLine: String?
        get() =
            listOfNotNull(
                    year?.toString(),
                    genres.take(MAX_GENRES).joinToString(", ").ifEmpty { null },
                    runtimeMin?.let { formatRuntime(it) } ?: seasons?.let { formatSeasons(it) },
                    rating?.let { "%.1f".format(it).replace('.', ',') },
                )
                .joinToString(" · ")
                .ifEmpty { null }

    fun toMap(): Map<String, Any?> =
        mapOf(
            "id" to id,
            "type" to type.path,
            "title" to title,
            "overview" to overview,
            "year" to year,
            "genres" to genres,
            "runtime" to runtimeMin,
            "seasons" to seasons,
            "rating" to rating,
            "cast" to cast,
            "trailer" to trailer,
        )

    companion object {
        const val CAST_COUNT = 5
        private const val MAX_GENRES = 3

        fun formatRuntime(min: Int): String =
            when {
                min <= 0 -> ""
                min < 60 -> "$min min"
                min % 60 == 0 -> "${min / 60} h"
                else -> "${min / 60} h ${min % 60} min"
            }

        fun formatSeasons(n: Int) = if (n == 1) "1 temporada" else "$n temporadas"

        fun fromMap(m: Map<String, Any?>?): TitleDetails? {
            m ?: return null
            return TitleDetails(
                id = m["id"].int() ?: return null,
                type = MediaType.of(m["type"].str()) ?: return null,
                title = m["title"].str() ?: return null,
                overview = m["overview"].str(),
                year = m["year"].int(),
                genres = m["genres"].arr().mapNotNull { it.str() },
                runtimeMin = m["runtime"].int(),
                seasons = m["seasons"].int(),
                rating = m["rating"].num(),
                cast = m["cast"].arr().mapNotNull { it.str() },
                trailer = m["trailer"].str(),
            )
        }
    }
}

/** Paths and parsing of the detail call. */
object TmdbDetails {
    const val FALLBACK_LANGUAGE = "en-US"

    fun path(type: MediaType, id: Int) =
        "/3/${type.path}/$id?language=${Tmdb.LANGUAGE}&append_to_response=credits,videos" +
            "&include_video_language=es,en,null"

    /** Only the overview is wanted from this one (for titles TMDB has no Spanish synopsis for). */
    fun fallbackPath(type: MediaType, id: Int) = "/3/${type.path}/$id?language=$FALLBACK_LANGUAGE"

    fun parse(type: MediaType, body: String): TitleDetails? {
        val o = Json.parse(body).obj() ?: return null
        val voteCount = o["vote_count"].int() ?: 0
        val cast =
            o["credits"]
                .obj()
                ?.get("cast")
                .arr()
                .mapNotNull { c ->
                    val co = c.obj() ?: return@mapNotNull null
                    val name = co["name"].str()?.trim()?.takeIf { it.isNotEmpty() }
                    name?.let { it to (co["order"].int() ?: Int.MAX_VALUE) }
                }
                .sortedBy { it.second }
                .map { it.first }
                .distinct()
                .take(TitleDetails.CAST_COUNT)
        return TitleDetails(
            id = o["id"].int() ?: return null,
            type = type,
            title = (o["title"] ?: o["name"]).str() ?: return null,
            overview = overviewOf(o),
            year = (o["release_date"] ?: o["first_air_date"]).str()?.take(4)?.toIntOrNull(),
            genres = o["genres"].arr().mapNotNull { it.obj()?.get("name").str() },
            runtimeMin =
                if (type == MediaType.MOVIE) o["runtime"].int()?.takeIf { it > 0 } else null,
            seasons =
                if (type == MediaType.TV) o["number_of_seasons"].int()?.takeIf { it > 0 } else null,
            rating = o["vote_average"].num()?.takeIf { voteCount > 0 && it > 0.0 },
            cast = cast,
            trailer = pickTrailer(o["videos"].obj()?.get("results").arr()),
        )
    }

    /**
     * The YouTube trailer to offer: a trailer before a teaser, Spanish before English before any
     * other, official before not; null when there is neither.
     */
    fun pickTrailer(videos: List<Any?>): String? =
        videos
            .mapNotNull { it.obj() }
            .filter { it["site"].str() == "YouTube" && it["type"].str() in VIDEO_TYPES }
            .sortedWith(
                compareBy<Map<String, Any?>> { VIDEO_TYPES.indexOf(it["type"].str()) }
                    .thenBy { v ->
                        VIDEO_LANGUAGES.indexOf(v["iso_639_1"].str()).let {
                            if (it < 0) VIDEO_LANGUAGES.size else it
                        }
                    }
                    .thenBy { it["official"] != true }
            )
            .firstNotNullOfOrNull { v -> v["key"].str()?.takeIf { YOUTUBE_ID.matches(it) } }

    private val VIDEO_TYPES = listOf("Trailer", "Teaser")
    private val VIDEO_LANGUAGES = listOf("es", "en")
    private val YOUTUBE_ID = Regex("[A-Za-z0-9_-]{6,20}")

    /** The overview of a fallback-language body, or null. */
    fun parseOverview(body: String): String? = Json.parse(body).obj()?.let { overviewOf(it) }

    private fun overviewOf(o: Map<String, Any?>) =
        o["overview"].str()?.trim()?.takeIf { it.isNotEmpty() }
}
