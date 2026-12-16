package dev.ponytojas.couch.core

import java.time.LocalDate

data class Episode(val season: Int, val number: Int, val airDate: LocalDate) : Comparable<Episode> {
    /** "T5 E2", as the Continue Watching items write it. */
    val code: String
        get() = "T$season E$number"

    override fun compareTo(other: Episode): Int =
        compareValuesBy(this, other, Episode::season, Episode::number)
}

/** What a series' last and next episodes (TMDB) say about a Continue Watching item. */
object Episodes {
    /** An episode counts as new for this long after it aired. */
    const val NEW_DAYS = 14L

    /**
     * The newest of [known] that has aired. Only from the day after its date: most air in the
     * American evening. Specials (season 0) do not count.
     */
    fun latestAired(known: List<Episode>, today: LocalDate): Episode? =
        known.filter { it.season > 0 && it.airDate < today }.maxOrNull()

    /** The next episode still to come, or null; one that airs today is not out here yet. */
    fun next(known: List<Episode>, today: LocalDate): Episode? =
        known.filter { it.season > 0 && it.airDate >= today }.minByOrNull { it.airDate }

    /** "hoy", "mañana", "21 dic" or, in another year, "3 ene 2027". */
    fun day(date: LocalDate, today: LocalDate): String =
        when (date) {
            today -> "hoy"
            today.plusDays(1) -> "mañana"
            else ->
                "${date.dayOfMonth} ${MONTHS[date.monthValue - 1]}" +
                    if (date.year == today.year) "" else " ${date.year}"
        }

    /** True when [item] is at (or past) the latest episode that has aired. */
    fun upToDate(item: WatchNextItem, latest: Episode?): Boolean =
        item.season != null && item.episode != null && latest != null && !isAfter(latest, item)

    /** The episode to announce on [item]: later than the one being watched, aired recently. */
    fun newSince(item: WatchNextItem, latest: Episode?, today: LocalDate): Episode? =
        latest?.takeIf {
            isAfter(it, item) && it.airDate >= today.minusDays(NEW_DAYS)
        }

    /**
     * Nothing left to continue: a film at its credits, or the end of the last episode that has
     * aired. A finished episode with more after it, or of a series TMDB does not know, stays.
     */
    fun finished(item: WatchNextItem, latest: Episode?): Boolean {
        if ((item.progress ?: 0f) < FINISHED) return false
        if (!item.isSeries) return true
        if (item.season == null || item.episode == null || latest == null) return false
        return !isAfter(latest, item)
    }

    private fun isAfter(e: Episode, item: WatchNextItem): Boolean {
        val season = item.season ?: return false
        val episode = item.episode ?: return false
        return e.season > season || (e.season == season && e.number > episode)
    }

    private const val FINISHED = 0.95f

    private val MONTHS =
        listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
}
