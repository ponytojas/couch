package dev.ponytojas.couch.tmdb

/**
 * TMDB watch-provider ids (region ES, flatrate) to the Android TV packages that play them. Ids are
 * the stable TMDB ones; to be re-checked against `/3/watch/providers/{movie,tv}?watch_region=ES`
 * once a key is available. A provider is only offered when one of its packages is installed.
 */
object ProviderMap {
    private val packages: Map<Int, List<String>> =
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

    /** First of [providers] (in TMDB order) whose package is in [installed]: that package. */
    fun resolve(providers: List<Int>, installed: Set<String>): String? =
        providers.firstNotNullOfOrNull { id ->
            packages[id]?.firstOrNull { it in installed }
        }
}
