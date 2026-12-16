package dev.ponytojas.couch.data

import dev.ponytojas.couch.tmdb.MediaType

enum class MarkKind {
    /** On "Mi lista". */
    SAVED,
    SEEN,
    DISMISSED,
}

data class TitleId(val type: MediaType, val id: Int)

/** What the user said about one title; a title has one mark at most. */
data class Mark(
    val title: String,
    val kind: MarkKind,
    /** Wall clock, ms. */
    val at: Long,
    /** A saved title: whether one of the user's apps played it when last checked. */
    val available: Boolean = false,
    /** When a saved title that was nowhere became available, 0 = not news. */
    val newAt: Long = 0L,
) {
    fun isNews(now: Long) = kind == MarkKind.SAVED && newAt > 0L && now - newAt < NEWS_MS

    companion object {
        const val NEWS_MS = 7L * 24 * 60 * 60 * 1000
    }
}

typealias Marks = Map<TitleId, Mark>

object MarkBook {
    /** The same mark again takes it back; another kind replaces it. */
    fun toggle(marks: Marks, id: TitleId, mark: Mark): Marks =
        if (marks[id]?.kind == mark.kind) marks - id else marks + (id to mark)

    /** True when the title must not be recommended. */
    fun rejected(marks: Marks, id: TitleId) =
        marks[id]?.kind.let { it == MarkKind.SEEN || it == MarkKind.DISMISSED }

    /** A started title leaves Continue Watching once rejected, until it is watched again. */
    fun hidesWatching(marks: Marks, id: TitleId, engagedAt: Long) =
        rejected(marks, id) && engagedAt <= marks.getValue(id).at

    /**
     * [marks] with where saved titles play now; [news]: one that was nowhere and now is somewhere
     * is announced. Titles missing from [available] could not be checked and stay as they were.
     */
    fun settle(marks: Marks, available: Map<TitleId, Boolean>, now: Long, news: Boolean): Marks =
        marks.mapValues { (id, m) ->
            val plays = available[id]
            when {
                m.kind != MarkKind.SAVED || plays == null || plays == m.available -> m
                !plays -> m.copy(available = false, newAt = 0L)
                else -> m.copy(available = true, newAt = if (news) now else 0L)
            }
        }

    /** The news was seen: the title is an ordinary saved one again. */
    fun read(marks: Marks, id: TitleId): Marks =
        marks[id]?.takeIf { it.newAt > 0L }?.let { marks + (id to it.copy(newAt = 0L)) } ?: marks

    /** One title per line. */
    fun encode(marks: Marks): String =
        marks.entries.joinToString("\n") { (id, m) ->
            listOf(id.type.path, id.id, m.kind.name, m.at, m.available, m.newAt, clean(m.title))
                .joinToString(SEP)
        }

    /** Unreadable lines are skipped: one bad entry never costs the whole list. */
    fun decode(text: String): Marks =
        text
            .split('\n')
            .mapNotNull { line ->
                val f = line.split(SEP)
                if (f.size != FIELDS) return@mapNotNull null
                val id =
                    TitleId(
                        MediaType.of(f[0]) ?: return@mapNotNull null,
                        f[1].toIntOrNull() ?: return@mapNotNull null,
                    )
                val kind =
                    MarkKind.entries.firstOrNull { it.name == f[2] } ?: return@mapNotNull null
                val at = f[3].toLongOrNull() ?: return@mapNotNull null
                id to Mark(f[6], kind, at, f[4].toBoolean(), f[5].toLongOrNull() ?: 0L)
            }
            .toMap()

    private fun clean(s: String) = s.replace('\n', ' ').replace(SEP, " ")

    private const val SEP = "\u001f"
    private const val FIELDS = 7
}
