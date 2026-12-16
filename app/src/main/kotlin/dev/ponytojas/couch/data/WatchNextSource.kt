package dev.ponytojas.couch.data

import android.content.Context
import android.media.tv.TvContract.WatchNextPrograms as W
import dev.ponytojas.couch.core.WatchNextFilter
import dev.ponytojas.couch.core.WatchNextItem

object WatchNextSource {
    const val PERMISSION = "android.permission.READ_TV_LISTINGS"

    private val PROJECTION =
        arrayOf(
            W._ID,
            W.COLUMN_PACKAGE_NAME,
            W.COLUMN_TITLE,
            W.COLUMN_EPISODE_TITLE,
            W.COLUMN_SEASON_DISPLAY_NUMBER,
            W.COLUMN_EPISODE_DISPLAY_NUMBER,
            W.COLUMN_THUMBNAIL_URI,
            W.COLUMN_POSTER_ART_URI,
            W.COLUMN_INTENT_URI,
            W.COLUMN_DURATION_MILLIS,
            W.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            W.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
            W.COLUMN_TYPE,
            W.COLUMN_RELEASE_DATE,
        )

    /** Explicit projection, no selection: filtering and sorting happen in memory. */
    fun load(context: Context): Map<String, List<WatchNextItem>> {
        val items = ArrayList<WatchNextItem>()
        context.contentResolver.query(W.CONTENT_URI, PROJECTION, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val season = c.getString(4)
                val episode = c.getString(5)
                val episodeTitle = c.getString(3)
                items +=
                    WatchNextItem(
                        id = c.getLong(0),
                        pkg = c.getString(1).orEmpty(),
                        title = c.getString(2).orEmpty(),
                        episodeLine = episodeLine(season, episode, episodeTitle),
                        artUri = c.getString(6)?.takeIf { it.isNotBlank() } ?: c.getString(7),
                        link = c.getString(8),
                        durationMs = c.getLong(9),
                        positionMs = c.getLong(10),
                        engagedAt = c.getLong(11),
                        code = episodeCode(season, episode),
                        mediaType = if (c.isNull(12)) -1 else c.getInt(12),
                        year = c.getString(13)?.trim()?.take(4)?.toIntOrNull(),
                        season = season?.trim()?.toIntOrNull(),
                        episode = episode?.trim()?.toIntOrNull(),
                    )
            }
        }
        return WatchNextFilter.group(items)
    }

    fun observeUri() = W.CONTENT_URI

    private fun episodeCode(season: String?, episode: String?): String? =
        when {
            !season.isNullOrBlank() && !episode.isNullOrBlank() -> "T$season E$episode"
            !episode.isNullOrBlank() -> "E$episode"
            else -> null
        }

    private fun episodeLine(season: String?, episode: String?, title: String?): String? {
        val code = episodeCode(season, episode)
        return listOfNotNull(code, title?.takeIf { it.isNotBlank() }).joinToString(" · ").ifEmpty {
            null
        }
    }
}
