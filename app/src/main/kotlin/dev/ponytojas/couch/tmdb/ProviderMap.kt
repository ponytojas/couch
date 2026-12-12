package dev.ponytojas.couch.tmdb

import dev.ponytojas.couch.tmdb.Json.arr
import dev.ponytojas.couch.tmdb.Json.int
import dev.ponytojas.couch.tmdb.Json.obj
import dev.ponytojas.couch.tmdb.Json.str

/**
 * TMDB watch providers (region ES, flatrate) and the Android TV packages that play them. The ids
 * come from `/3/watch/providers/{movie,tv}?watch_region=ES` at runtime, matched by provider name to
 * [NAMES]; [FALLBACK] only covers the time before that list has been fetched. A provider is only
 * offered when one of its packages is installed.
 */
object ProviderMap {
    /** Package to the provider names TMDB uses for it (compared after [normalizeName]). */
    val NAMES: Map<String, List<String>> =
        mapOf(
            "com.netflix.ninja" to listOf("Netflix"),
            "com.amazon.amazonvideo.livingroom" to listOf("Amazon Prime Video", "Prime Video"),
            "com.disney.disneyplus" to listOf("Disney Plus", "Disney+"),
            "com.wbd.stream" to listOf("Max", "HBO Max"),
            "com.apple.atve.sony.appletv" to listOf("Apple TV", "Apple TV Plus", "Apple TV+"),
            "com.movistarplus.tv" to listOf("Movistar Plus+", "Movistar Plus"),
            "com.skyshowtime.skyshowtime.android" to listOf("SkyShowtime"),
            "com.crunchyroll.crunchyroid" to listOf("Crunchyroll"),
            "com.antena3.atresplayer.tv" to listOf("Atresplayer", "Atres Player", "ATRESplayer"),
            "rtve.tablet.android" to listOf("RTVE Play", "RTVE", "RTVEPlay"),
            "com.rtve.androidtv" to listOf("RTVE Play", "RTVE", "RTVEPlay"),
        )

    /** The ids TMDB used when this was written; replaced by the runtime table. */
    val FALLBACK: Map<Int, List<String>> =
        mapOf(
            8 to listOf("com.netflix.ninja"),
            119 to listOf("com.amazon.amazonvideo.livingroom"),
            337 to listOf("com.disney.disneyplus"),
            1899 to listOf("com.wbd.stream"),
            384 to listOf("com.wbd.stream"),
            350 to listOf("com.apple.atve.sony.appletv"),
            149 to listOf("com.movistarplus.tv"),
            1773 to listOf("com.skyshowtime.skyshowtime.android"),
            283 to listOf("com.crunchyroll.crunchyroid"),
        )

    /** Lower case, "+" read as "plus", everything else that is not a letter or digit as a gap. */
    fun normalizeName(s: String): String =
        s.lowercase().replace("+", " plus ").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /** The `results` of a `/watch/providers/{movie,tv}` answer as (id, name) pairs. */
    fun parseProviders(body: String): List<Pair<Int, String>> =
        Json.parse(body).obj()?.get("results").arr().mapNotNull { r ->
            val o = r.obj() ?: return@mapNotNull null
            (o["provider_id"].int() ?: return@mapNotNull null) to
                (o["provider_name"].str() ?: return@mapNotNull null)
        }

    /** Provider id to packages: [providers] matched by name to [NAMES], over the [FALLBACK]. */
    fun table(providers: List<Pair<Int, String>>): Map<Int, List<String>> {
        val byName = HashMap<String, MutableList<String>>()
        NAMES.forEach { (pkg, names) ->
            names.forEach { byName.getOrPut(normalizeName(it)) { ArrayList() }.add(pkg) }
        }
        val out = LinkedHashMap<Int, List<String>>(FALLBACK)
        providers.forEach { (id, name) ->
            val pkgs = byName[normalizeName(name)] ?: return@forEach
            out[id] = ((out[id] ?: emptyList()) + pkgs).distinct()
        }
        return out
    }

    /** First of [providers] (in TMDB order) whose package is in [installed]: that package. */
    fun resolve(
        providers: List<Int>,
        installed: Set<String>,
        table: Map<Int, List<String>> = FALLBACK,
    ): String? = providers.firstNotNullOfOrNull { id -> table[id]?.firstOrNull { it in installed } }

    /** Every TMDB provider id [pkg] plays, in id order. */
    fun idsOf(pkg: String, table: Map<Int, List<String>> = FALLBACK): List<Int> =
        table.filterValues { pkg in it }.keys.sorted()

    /** True when one of [providers] is played by [pkg]. */
    fun plays(providers: List<Int>, pkg: String, table: Map<Int, List<String>> = FALLBACK) =
        providers.any {
            pkg in table[it].orEmpty()
        }

    /** True when [pkg] is the app of some TMDB watch provider at all. */
    fun isProviderApp(pkg: String) = pkg in NAMES
}
