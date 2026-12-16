package dev.ponytojas.couch.tmdb

/** A title an app offers on its own recommendation channel, with the link that opens it. */
class TitleLink(
    /** The app that published it (its links may have to run in another one, see LaunchPolicy). */
    val pkg: String,
    title: String,
    val link: String,
    /** Null when the app does not say. */
    type: MediaType?,
    val year: Int?,
) {
    /** "Los Serrano - Temporada 1" is the series "Los Serrano". */
    val name = title.replace(SEASON, "").trim()
    val type = if (name != title.trim()) MediaType.TV else type

    private companion object {
        val SEASON = Regex("\\s+-\\s+Temporada \\d+\\s*$", RegexOption.IGNORE_CASE)
    }
}

/**
 * Finds the link that opens a TMDB title in its app. Only the same title (normalised, Spanish or
 * original) with no contradicting type or year counts: opening the wrong film is worse than opening
 * just the app. [target] is the package that runs a publisher's links.
 */
class TitleLinks(links: List<TitleLink>, target: (String) -> String = { it }) {
    private val byTitle =
        links
            .filter { it.link.isNotBlank() && it.name.isNotBlank() }
            .groupBy { target(it.pkg) to Tmdb.normalize(it.name) }

    private val byApp = byTitle.entries.groupBy({ it.key.first }, { it.value.first() })

    /** The different titles [pkg] offers, as published. */
    fun of(pkg: String): List<TitleLink> = byApp[pkg].orEmpty()

    fun find(pkg: String, e: Enrichment): TitleLink? =
        listOfNotNull(e.title, e.original)
            .map { Tmdb.normalize(it) }
            .filter { it.isNotEmpty() }
            .flatMap { byTitle[pkg to it].orEmpty() }
            .filter { l ->
                (l.type == null || l.type == e.type) &&
                    (l.year == null || e.year == null || yearFits(l, e, l.year, e.year))
            }
            .maxByOrNull { (if (it.type != null) 2 else 0) + (if (it.year != null) 1 else 0) }

    /** A series' programme may carry the year of its latest season instead of the first. */
    private fun yearFits(l: TitleLink, e: Enrichment, linkYear: Int, year: Int) =
        if (e.type == MediaType.TV && l.type == MediaType.TV) linkYear >= year - 1
        else Math.abs(linkYear - year) <= 1
}
