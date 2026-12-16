package dev.ponytojas.couch.tmdb

import dev.ponytojas.couch.core.DailyMix
import dev.ponytojas.couch.tmdb.Json.int
import dev.ponytojas.couch.tmdb.Json.obj
import dev.ponytojas.couch.tmdb.Json.str
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

class HttpResponse(val code: Int, val body: String)

/** One GET; throws [IOException] when the network is unreachable. [bearer] is a v4 token. */
fun interface HttpGet {
    fun get(url: String, bearer: String?): HttpResponse
}

enum class KeyState {
    NONE,
    VALID,
    INVALID,
    OFFLINE,
}

/**
 * TMDB lookups behind the disk cache: fresh entries never touch the network, expired ones are
 * refreshed and, when the network is down, served stale. Blocking; call from a worker thread. The
 * key is only ever sent as `api_key` (v3) or a bearer header (v4 token) and never logged.
 */
class TmdbService(
    private val http: HttpGet,
    private val cache: TmdbCache,
    private val key: () -> String?,
) {
    private val misses = AtomicInteger()

    /**
     * Calls that got no usable answer so far (no network, a timeout, TMDB busy or down). When it
     * grew during a load, that load served old or missing data and is worth repeating soon.
     */
    val unreachable: Int
        get() = misses.get()

    /** `/3/configuration`: the cheapest authenticated call. */
    fun validate(): KeyState {
        val k = key()?.takeIf { it.isNotBlank() } ?: return KeyState.NONE
        return try {
            val r = call(Tmdb.CONFIGURATION_PATH, k)
            when {
                r.code == HTTP_OK -> KeyState.VALID
                r.code == HTTP_UNAUTHORIZED || r.code == HTTP_FORBIDDEN -> KeyState.INVALID
                else -> KeyState.OFFLINE
            }
        } catch (_: Exception) {
            KeyState.OFFLINE
        }
    }

    /**
     * [validate], remembered for the cache's time to live per key (by fingerprint, never the key):
     * a started launcher does not call TMDB again within 12 h. Offline answers are not kept.
     */
    fun validateCached(): KeyState {
        val k = key()?.takeIf { it.isNotBlank() } ?: return KeyState.NONE
        val cacheKey = "valid:" + fingerprint(k)
        cache.fresh(cacheKey)?.value?.str()?.let { name ->
            KeyState.entries
                .firstOrNull { it.name == name }
                ?.let {
                    return it
                }
        }
        return validate().also {
            if (it == KeyState.VALID || it == KeyState.INVALID) cache.write(cacheKey, it.name)
        }
    }

    private fun fingerprint(k: String) =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(k.toByteArray())
            .take(FINGERPRINT_BYTES)
            .joinToString("") { "%02x".format(it) }

    /** The title behind [q], or null (no key, no match, nothing reachable). */
    fun enrich(q: TmdbQuery): Enrichment? {
        val k = key()?.takeIf { it.isNotBlank() } ?: return null
        val qKey = "q:${q.type.path}|${Tmdb.normalize(q.title)}|${q.year}"
        val hit = cache.fresh(qKey, TmdbCache.DETAILS_TTL_MS) ?: lookup(qKey, q, k) ?: return null
        val id = hit.value.obj()?.get("id").int() ?: return null // a cached miss
        return details(q.type, id, k)
    }

    /** Today's trending titles, with their details; empty without key or network. */
    fun trending(): List<Enrichment> {
        val k = key()?.takeIf { it.isNotBlank() } ?: return emptyList()
        val tKey = "trending:day"
        val ids: List<Pair<MediaType, Int>> =
            cache.fresh(tKey)?.value?.let { readIds(it) }
                ?: run {
                    val body = fetch(Tmdb.TRENDING_PATH, k)
                    if (body != null) {
                        val parsed = Tmdb.parseTrending(body)
                        cache.write(
                            tKey,
                            parsed.map { mapOf("t" to it.first.path, "id" to it.second) },
                        )
                        parsed
                    } else cache.read(tKey)?.value?.let { readIds(it) }.orEmpty()
                }
        return ids.parallelMapNotNull { (type, id) -> details(type, id, k) }
    }

    /**
     * [day]'s share of the most popular titles of Spain on the provider ids (movies and series
     * merged), with their details; the list is cached with the TTL. Titles whose details are out of
     * reach are replaced by others already on disk; [skip] ones never show. Empty without key, ids
     * or network.
     */
    fun providerTop(
        ids: List<Int>,
        day: Long,
        skip: (MediaType, Int) -> Boolean = { _, _ -> false },
    ): List<Enrichment> {
        val k = key()?.takeIf { it.isNotBlank() } ?: return emptyList()
        if (ids.isEmpty()) return emptyList()
        val tKey = "pool:" + ids.joinToString(",")
        val found: List<Pair<MediaType, Int>> =
            cache.fresh(tKey)?.value?.let { readIds(it) }
                ?: run {
                    val bodies =
                        MediaType.entries.map { t -> t to fetch(Tmdb.discoverPath(t, ids), k) }
                    if (bodies.all { it.second == null }) {
                        cache.read(tKey)?.value?.let { readIds(it) }.orEmpty()
                    } else {
                        val top =
                            Tmdb.mergeTop(
                                bodies.mapNotNull { (t, b) -> b?.let { Tmdb.parseDiscover(t, it) } }
                            )
                        cache.write(
                            tKey,
                            top.map { mapOf("t" to it.first.path, "id" to it.second) },
                        )
                        top
                    }
                }
        val count = Tmdb.PROVIDER_TOP_COUNT
        val mix = DailyMix.order(found, day, count).filterNot { (type, id) -> skip(type, id) }
        val today = mix.take(count).parallelMapNotNull { (type, id) -> details(type, id, k) }
        if (today.size >= count) return today
        val spare =
            mix.drop(count).asSequence().mapNotNull { (type, id) -> storedDetails(type, id) }
        return today + spare.take(count - today.size)
    }

    /**
     * [day]'s picks from what TMDB recommends for [seeds] (what is being watched, most recent
     * first), each with the seed's title. Titles several seeds lead to come first; only those
     * [playable] here. The seeds themselves are left out. Empty without key or network.
     */
    fun forYou(
        seeds: List<Enrichment>,
        day: Long,
        playable: (Enrichment) -> Boolean,
    ): List<Pair<Enrichment, String>> =
        related(seeds, playable)
            .map { (e, because) -> e to because.first().title }
            .let { DailyMix.order(it, day, FOR_YOU_COUNT) }
            .take(FOR_YOU_COUNT)

    /** Every title TMDB recommends for [seeds] and [playable] here, each with the seeds behind. */
    fun related(
        seeds: List<Enrichment>,
        playable: (Enrichment) -> Boolean,
    ): List<Pair<Enrichment, List<Enrichment>>> {
        val k = key()?.takeIf { it.isNotBlank() } ?: return emptyList()
        val lists = seeds.parallelMapNotNull { s ->
            similar(s.type, s.id, k).map { it to s }
        }
        val own = seeds.mapTo(HashSet()) { it.type to it.id }
        val pool =
            DailyMix.interleave(lists)
                .filter { it.first !in own }
                .groupBy({ it.first }, { it.second })
                .entries
                .sortedByDescending { it.value.size } // stable: equal ones keep their turn
                .take(FOR_YOU_POOL)
        return pool.parallelMapNotNull { (title, because) ->
            details(title.first, title.second, k)
                ?.takeIf { it.backdrop != null && playable(it) }
                ?.let { it to because }
        }
    }

    /**
     * [day]'s share of the titles an app publishes itself ([links]), looked up on TMDB, each with
     * its link. Those TMDB does not know, or does not place in this app ([playable]), are left out:
     * the link would open something other than the picture shows.
     */
    fun published(
        links: List<TitleLink>,
        day: Long,
        playable: (Enrichment) -> Boolean,
    ): List<Pair<Enrichment, TitleLink>> =
        DailyMix.order(links, day, PUBLISHED_COUNT)
            .take(PUBLISHED_COUNT)
            .parallelMapNotNull { l ->
                val types = l.type?.let { listOf(it) } ?: MediaType.entries
                types.firstNotNullOfOrNull { t ->
                    enrich(TmdbQuery(l.name, l.year, t))
                        ?.takeIf { it.backdrop != null && playable(it) }
                        ?.let { it to l }
                }
            }
            .distinctBy { it.first.type to it.first.id }

    private fun similar(type: MediaType, id: Int, k: String): List<Pair<MediaType, Int>> {
        val sKey = "similar:${type.path}:$id"
        cache.fresh(sKey, TmdbCache.DETAILS_TTL_MS)?.let {
            return readIds(it.value).orEmpty()
        }
        val body =
            fetch(Tmdb.similarPath(type, id), k)
                ?: return cache.read(sKey)?.value?.let { readIds(it) }.orEmpty()
        val parsed = Tmdb.parseSimilar(type, body)
        cache.write(sKey, parsed.map { mapOf("t" to it.first.path, "id" to it.second) })
        return parsed
    }

    /**
     * Watch providers of Spain (movie and tv lists merged), cached for the TTL: the runtime source
     * of the provider ids. Empty without key or network (the fallback ids then apply).
     */
    fun providers(): List<Pair<Int, String>> {
        val k = key()?.takeIf { it.isNotBlank() } ?: return emptyList()
        val pKey = "providers"
        fun read(v: Any?): List<Pair<Int, String>> =
            (v as? List<*>)
                ?.mapNotNull { e ->
                    val o = e.obj() ?: return@mapNotNull null
                    (o["id"].int() ?: return@mapNotNull null) to
                        (o["n"].str() ?: return@mapNotNull null)
                }
                .orEmpty()
        cache.fresh(pKey)?.let {
            return read(it.value)
        }
        val bodies = listOf(Tmdb.PROVIDERS_MOVIE_PATH, Tmdb.PROVIDERS_TV_PATH).map { fetch(it, k) }
        if (bodies.all { it == null }) return read(cache.read(pKey)?.value)
        val merged =
            bodies
                .filterNotNull()
                .flatMap { ProviderMap.parseProviders(it) }
                .distinctBy { it.first }
        cache.write(pKey, merged.map { mapOf("id" to it.first, "n" to it.second) })
        return merged
    }

    /**
     * [f] over the list on a few worker threads, order kept: a cold cache means one details call
     * per title, and in a row they took tens of seconds. A failing element counts as null.
     */
    private fun <T, R : Any> List<T>.parallelMapNotNull(f: (T) -> R?): List<R> {
        if (size < 2) return mapNotNull(f)
        val tasks = map { e -> java.util.concurrent.Callable { f(e) } }
        return workers.invokeAll(tasks).mapNotNull { future ->
            try {
                future.get()
            } catch (_: java.util.concurrent.ExecutionException) {
                null
            }
        }
    }

    private fun readIds(v: Any?): List<Pair<MediaType, Int>>? =
        (v as? List<*>)?.mapNotNull { e ->
            val o = e.obj() ?: return@mapNotNull null
            val t = MediaType.of(o["t"].str()) ?: return@mapNotNull null
            t to (o["id"].int() ?: return@mapNotNull null)
        }

    private fun lookup(qKey: String, q: TmdbQuery, k: String): Stored? {
        val body = fetch(Tmdb.searchPath(q), k) ?: return cache.read(qKey)
        val pick = Tmdb.pickMatch(Tmdb.parseSearch(q.type, body), q)
        cache.write(qKey, if (pick != null) mapOf("id" to pick.id) else mapOf("miss" to true))
        return cache.read(qKey)
    }

    /** One title, its providers no older than the lists'; null when never seen and out of reach. */
    fun title(type: MediaType, id: Int): Enrichment? {
        val k = key()?.takeIf { it.isNotBlank() } ?: return null
        return details(type, id, k, TmdbCache.TTL_MS)
    }

    /** Films and series called [text], best match first; null when TMDB is out of reach. */
    fun search(text: String): List<Enrichment>? {
        val k = key()?.takeIf { it.isNotBlank() } ?: return null
        val body = fetch(Tmdb.searchAllPath(text), k) ?: return null
        return Tmdb.parseSimilar(MediaType.MOVIE, body).take(SEARCH_COUNT).parallelMapNotNull {
            (type, id) ->
            details(type, id, k)
        }
    }

    /** The details on disk, however old; never the network. */
    private fun storedDetails(type: MediaType, id: Int): Enrichment? =
        (cache.read(detailsKey(type, id)) ?: cache.read("d2:${type.path}:$id"))?.let {
            Enrichment.fromMap(it.value.obj())
        }

    /** d2 was the same without [Traits]: still good when there is no network. */
    private fun detailsKey(type: MediaType, id: Int) = "d3:${type.path}:$id"

    private fun details(
        type: MediaType,
        id: Int,
        k: String,
        ttl: Long = TmdbCache.DETAILS_TTL_MS,
    ): Enrichment? {
        val dKey = detailsKey(type, id)
        cache.fresh(dKey, ttl)?.let {
            return Enrichment.fromMap(it.value.obj())
        }
        val body = fetch(Tmdb.detailsPath(type, id), k)
        val parsed = body?.let { Tmdb.parseDetails(type, it) }
        if (parsed != null) {
            cache.write(dKey, parsed.toMap())
            return parsed
        }
        return storedDetails(type, id)
    }

    /**
     * Everything the detail sheet shows about one title: Spanish details with the cast, the
     * overview from English when Spanish has none; cached for the TTL, stale when offline. Null
     * without key, network or cache.
     */
    fun titleDetails(type: MediaType, id: Int): TitleDetails? {
        val k = key()?.takeIf { it.isNotBlank() } ?: return null
        val dKey = "full2:${type.path}:$id"
        cache.fresh(dKey)?.let {
            return TitleDetails.fromMap(it.value.obj())
        }
        val parsed = fetch(TmdbDetails.path(type, id), k)?.let { TmdbDetails.parse(type, it) }
        if (parsed == null) return cache.read(dKey)?.let { TitleDetails.fromMap(it.value.obj()) }
        val full =
            if (parsed.overview != null) parsed
            else {
                val en =
                    fetch(TmdbDetails.fallbackPath(type, id), k)?.let(TmdbDetails::parseOverview)
                parsed.copy(overview = en)
            }
        cache.write(dKey, full.toMap())
        return full
    }

    /** The body of a successful call, or null (offline or an error status). */
    private fun fetch(path: String, k: String): String? =
        try {
            val r = call(path, k)
            if (r.code == HTTP_TOO_MANY || r.code >= HTTP_SERVER_ERROR) misses.incrementAndGet()
            r.takeIf { it.code == HTTP_OK }?.body
        } catch (_: Exception) {
            misses.incrementAndGet()
            null // IOException (offline, timeout) or anything else odd: never crash the launcher
        }

    private fun call(path: String, k: String): HttpResponse {
        val bearer = k.takeIf { it.contains('.') }
        val url =
            Tmdb.HOST +
                path +
                if (bearer == null) (if ('?' in path) "&" else "?") + "api_key=$k" else ""
        return http.get(url, bearer)
    }

    private companion object {
        const val PARALLEL_CALLS = 4
        const val FOR_YOU_COUNT = 8

        /** A few more than are shown: some have no match. */
        const val PUBLISHED_COUNT = 10
        const val FOR_YOU_POOL = 30
        const val SEARCH_COUNT = 10

        /** Shared by every service: TMDB calls never run more than [PARALLEL_CALLS] at once. */
        val workers: java.util.concurrent.ExecutorService =
            java.util.concurrent.Executors.newFixedThreadPool(PARALLEL_CALLS) { r ->
                Thread(r, "couch-tmdb").apply { isDaemon = true }
            }

        const val FINGERPRINT_BYTES = 8
        const val HTTP_OK = 200
        const val HTTP_UNAUTHORIZED = 401
        const val HTTP_FORBIDDEN = 403
        const val HTTP_TOO_MANY = 429
        const val HTTP_SERVER_ERROR = 500
    }
}
