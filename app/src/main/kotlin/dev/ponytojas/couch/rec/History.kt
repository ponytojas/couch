package dev.ponytojas.couch.rec

import dev.ponytojas.couch.data.TitleId
import dev.ponytojas.couch.tmdb.MediaType
import dev.ponytojas.couch.tmdb.Traits

/**
 * What happened with one title on this TV. Watch Next only holds the recent ones, so couch keeps
 * this itself; it never leaves the TV except in the user's own backup.
 */
data class Seen(
    val id: TitleId,
    val title: String,
    /** Wall clock, ms: first and last time it was watched, 0 = never. */
    val first: Long = 0L,
    val last: Long = 0L,
    /** Furthest point reached (of the film, or of the last episode), 0..1. */
    val progress: Float = 0f,
    /** Different days it was watched on. */
    val days: Int = 0,
    /** Times it was opened from couch's recommendations. */
    val opened: Int = 0,
    /** Different days its card was looked at without being opened since, and the last of them. */
    val ignored: Int = 0,
    val ignoredDay: Long = 0L,
    /** Watching days by part of the day (see [History.slot]). */
    val slots: List<Int> = List(History.SLOTS) { 0 },
    val traits: Traits = Traits(),
) {
    /** The last time anything is known about it, to drop the oldest. */
    val touched: Long
        get() = maxOf(last, ignoredDay * History.DAY_MS)
}

typealias Titles = Map<TitleId, Seen>

/** Changes to the history. Pure; every [watched] call may be repeated without counting twice. */
object History {
    const val SLOTS = 4
    const val DAY_MS = 24L * 60 * 60 * 1000
    const val MAX_TITLES = 400
    const val KEEP_MS = 548 * DAY_MS

    /** Night, morning, afternoon, evening. */
    fun slot(hour: Int): Int =
        when {
            hour < 6 -> 0
            hour < 13 -> 1
            hour < 20 -> 2
            else -> 3
        }

    /**
     * [id] was last watched at [at] (its local [day] and [hour]) and stands at [progress]. An
     * earlier or equal moment than the one known only completes what was missing.
     */
    fun watched(
        all: Titles,
        id: TitleId,
        title: String,
        traits: Traits,
        at: Long,
        day: Long,
        hour: Int,
        progress: Float,
        lastDay: (Long) -> Long,
    ): Titles {
        val old = all[id] ?: Seen(id, title)
        val known = if (traits.genres.isEmpty()) old.traits else traits
        if (at <= old.last) {
            return if (known == old.traits) all else all + (id to old.copy(traits = known))
        }
        val newDay = old.last == 0L || lastDay(old.last) != day
        return all +
            (id to
                old.copy(
                    title = title,
                    first = if (old.first == 0L) at else old.first,
                    last = at,
                    progress =
                        if (id.type == MediaType.TV) progress else maxOf(progress, old.progress),
                    days = old.days + if (newDay) 1 else 0,
                    ignored = 0,
                    slots =
                        if (!newDay) old.slots
                        else old.slots.mapIndexed { i, n -> if (i == slot(hour)) n + 1 else n },
                    traits = known,
                ))
    }

    /** Opened from a recommendation: whatever was ignored before no longer counts. */
    fun opened(all: Titles, id: TitleId, title: String, traits: Traits): Titles {
        val old = all[id] ?: Seen(id, title, traits = traits)
        return all + (id to old.copy(opened = old.opened + 1, ignored = 0))
    }

    /** Its card had the focus for a while and was left; counted once a [day]. */
    fun ignored(all: Titles, id: TitleId, title: String, traits: Traits, day: Long): Titles {
        val old = all[id] ?: Seen(id, title, traits = traits)
        if (old.ignoredDay == day) return all
        return all + (id to old.copy(ignored = old.ignored + 1, ignoredDay = day))
    }

    /** Remembers what a marked title is like, so the mark says something about the taste. */
    fun known(all: Titles, id: TitleId, title: String, traits: Traits, day: Long): Titles =
        if (id in all) all else all + (id to Seen(id, title, ignoredDay = day, traits = traits))

    /** At most [MAX_TITLES], none older than [KEEP_MS]. */
    fun trim(all: Titles, now: Long): Titles {
        val fresh = all.values.filter { now - it.touched <= KEEP_MS }
        if (fresh.size == all.size && fresh.size <= MAX_TITLES) return all
        return fresh.sortedByDescending { it.touched }.take(MAX_TITLES).associateBy { it.id }
    }

    /** One title per line, the version first. */
    fun encode(all: Titles): String =
        all.values.joinToString("") { s ->
            listOf(
                    VERSION,
                    s.id.type.path,
                    s.id.id,
                    s.first,
                    s.last,
                    s.progress,
                    s.days,
                    s.opened,
                    s.ignored,
                    s.ignoredDay,
                    s.slots.joinToString(","),
                    s.traits.genres.joinToString(","),
                    s.traits.keywords.joinToString(","),
                    s.traits.people.joinToString(","),
                    s.traits.runtime ?: 0,
                    s.traits.votes,
                    clean(s.traits.maker.orEmpty()),
                    clean(s.title),
                )
                .joinToString(SEP) + "\n"
        }

    /** Unreadable lines are skipped: one bad entry never costs the whole history. */
    fun decode(text: String): Titles =
        text.split('\n').mapNotNull { line(it) }.associateBy { it.id }

    private fun line(text: String): Seen? {
        val f = text.split(SEP)
        if (f.size != FIELDS || f[0] != VERSION) return null
        fun ids(i: Int) = f[i].split(',').mapNotNull { it.toIntOrNull() }
        return Seen(
            id = TitleId(MediaType.of(f[1]) ?: return null, f[2].toIntOrNull() ?: return null),
            title = f[17],
            first = f[3].toLongOrNull() ?: return null,
            last = f[4].toLongOrNull() ?: return null,
            progress = f[5].toFloatOrNull()?.takeIf { it in 0f..1f } ?: return null,
            days = f[6].toIntOrNull() ?: return null,
            opened = f[7].toIntOrNull() ?: return null,
            ignored = f[8].toIntOrNull() ?: return null,
            ignoredDay = f[9].toLongOrNull() ?: return null,
            slots = ids(10).takeIf { it.size == SLOTS } ?: return null,
            traits =
                Traits(
                    ids(11),
                    ids(12),
                    ids(13),
                    f[16].ifEmpty { null },
                    f[14].toIntOrNull()?.takeIf { it > 0 },
                    f[15].toIntOrNull() ?: 0,
                ),
        )
    }

    private fun clean(s: String) = s.replace('\n', ' ').replace(SEP, " ")

    private const val VERSION = "1"
    private const val SEP = "\u001f"
    private const val FIELDS = 18
}
