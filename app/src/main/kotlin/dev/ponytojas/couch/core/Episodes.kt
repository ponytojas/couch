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
}
