package dev.ponytojas.couch.core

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
) {
    /** 0..1, or null when there is no known progress. */
    val progress: Float?
        get() =
            if (durationMs > 0 && positionMs > 0) {
                (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
            } else null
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
