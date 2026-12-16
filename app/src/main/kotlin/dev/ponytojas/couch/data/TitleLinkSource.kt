package dev.ponytojas.couch.data

import android.content.Context
import android.media.tv.TvContract.PreviewPrograms as P
import dev.ponytojas.couch.tmdb.MediaType
import dev.ponytojas.couch.tmdb.TitleLink

/** The titles apps publish on their own recommendation channels (same permission as Watch Next). */
object TitleLinkSource {
    private val PROJECTION =
        arrayOf(
            P.COLUMN_PACKAGE_NAME,
            P.COLUMN_TITLE,
            P.COLUMN_INTENT_URI,
            P.COLUMN_TYPE,
            P.COLUMN_RELEASE_DATE,
        )

    /** Explicit projection, no selection (the provider refuses one from other apps). */
    fun load(context: Context): List<TitleLink> {
        val out = ArrayList<TitleLink>()
        context.contentResolver.query(P.CONTENT_URI, PROJECTION, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                out +=
                    TitleLink(
                        pkg = c.getString(0) ?: continue,
                        title = c.getString(1) ?: continue,
                        link = c.getString(2) ?: continue,
                        type =
                            when (if (c.isNull(3)) -1 else c.getInt(3)) {
                                P.TYPE_MOVIE -> MediaType.MOVIE
                                P.TYPE_TV_SERIES,
                                P.TYPE_TV_SEASON,
                                P.TYPE_TV_EPISODE -> MediaType.TV
                                else -> null
                            },
                        year = c.getString(4)?.trim()?.take(4)?.toIntOrNull(),
                    )
            }
        }
        return out
    }
}
