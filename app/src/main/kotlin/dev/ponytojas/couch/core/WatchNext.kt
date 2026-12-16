package dev.ponytojas.couch.core

import kotlin.math.roundToInt

data class WatchNextItem(
    val id: Long,
    val pkg: String,
    val title: String,
    val episodeLine: String?,
    /** 16:9 art when the provider gives it, else poster art. */
    val artUri: String?,
    val link: String?,
    val durationMs: Long,
    val positionMs: Long,
    val engagedAt: Long,
    /** "T5 E2" (or "E2") for episodes, else null. */
    val code: String? = null,
    /** `TvContract.WatchNextPrograms.COLUMN_TYPE`, -1 when unknown. */
    val mediaType: Int = -1,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
) {
    /** A series (type series, season or episode, or an episode code), else a film. */
    val isSeries: Boolean
        get() = mediaType in TYPE_TV_SERIES..TYPE_TV_EPISODE || code != null

    /** [progress] once it is worth showing (a bar under 1 % only looks like a glitch). */
    val started: Float?
        get() = progress?.takeIf { it >= MIN_SHOWN }

    /** "56 %" once started. */
    val percentLine: String?
        get() = started?.let { "${(it * 100).roundToInt()} %" }

    /** "T5 E2 · 56 %": the episode and how far in, whatever is known. */
    val progressLine: String?
        get() = listOfNotNull(code, percentLine).joinToString(" · ").ifEmpty { null }

    /** 0..1, or null when there is no known progress. */
    val progress: Float?
        get() =
            if (durationMs > 0 && positionMs > 0) {
                (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            } else null
}

private const val MIN_SHOWN = 0.01f
private const val TYPE_TV_SERIES = 1
private const val TYPE_TV_EPISODE = 3

object ContinueWatching {
    /** Items looked at (and looked up): some turn out to be finished. */
    const val LIMIT = 16

    /** Cards shown, so the recommendations behind them stay within reach. */
    const val SHOWN = 8

    /**
     * Continue Watching across apps: the items of every package [keep] accepts, most recently
     * engaged first (id breaks ties), at most [limit].
     */
    fun merge(
        byPkg: Map<String, List<WatchNextItem>>,
        keep: (String) -> Boolean,
        limit: Int = LIMIT,
    ): List<WatchNextItem> =
        byPkg
            .filterKeys(keep)
            .values
            .flatten()
            .sortedWith(
                compareByDescending<WatchNextItem> { it.engagedAt }.thenByDescending { it.id }
            )
            .take(limit)
}

object WatchNextFilter {
    const val PER_APP = 10

    /**
     * Drops untitled rows and duplicates, newest engagement first, at most [perApp] per package.
     */
    fun group(items: List<WatchNextItem>, perApp: Int = PER_APP): Map<String, List<WatchNextItem>> =
        items
            .filter { it.title.isNotBlank() }
            .distinctBy { it.id }
            .sortedWith(
                compareByDescending<WatchNextItem> { it.engagedAt }.thenByDescending { it.id }
            )
            .groupBy { it.pkg }
            .mapValues { (_, v) -> v.take(perApp) }
}
