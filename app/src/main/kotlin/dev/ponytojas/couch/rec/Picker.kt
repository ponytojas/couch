package dev.ponytojas.couch.rec

import dev.ponytojas.couch.data.TitleId
import dev.ponytojas.couch.tmdb.MediaType

/** Something already started, with the minutes it still needs (null = unknown). */
class Started(val id: TitleId, val minutes: Int?)

sealed interface Pick {
    data class Continue(val started: Started) : Pick

    data class New(val ranked: Ranked) : Pick
}

/**
 * "¿Qué vemos?": three things that fit the time there is. One to continue, the best new one and
 * something of another kind; what is missing is filled with the next best.
 */
object Picker {
    const val COUNT = 3

    /** A few minutes more than asked for do not matter. */
    private const val SLACK = 5
    private const val MIN_OBSERVED = 10
    private const val SLOT_BONUS = 0.10f

    /**
     * [minutes]: the time there is, null = no hurry (then unknown lengths fit too). [page] 0 is the
     * first answer, each next one offers others; empty when nothing is left.
     */
    fun pick(
        started: List<Started>,
        ranked: List<Ranked>,
        minutes: Int?,
        page: Int,
        history: Titles,
        hour: Int,
    ): List<Pick> {
        fun fits(m: Int?) = minutes == null || (m != null && m <= minutes + SLACK)
        val going = started.filter { fits(it.minutes) }.toMutableList()
        val fresh =
            ranked
                .filter { fits(it.candidate.e.traits.runtime) }
                .sortedByDescending { it.score + SLOT_BONUS * slotShare(history, hour, it) }
                .toMutableList()
        var out = emptyList<Pick>()
        repeat(page + 1) { out = three(going, fresh) }
        return out
    }

    private fun three(going: MutableList<Started>, fresh: MutableList<Ranked>): List<Pick> {
        val out = ArrayList<Pick>()
        going.removeFirstOrNull()?.let { out += Pick.Continue(it) }
        val best = fresh.removeFirstOrNull()?.also { out += Pick.New(it) }
        if (best != null) {
            val other = fresh.firstOrNull { differs(best, it) }
            if (other != null) {
                fresh.remove(other)
                out += Pick.New(other)
            }
        }
        while (out.size < COUNT) {
            val more =
                fresh.removeFirstOrNull()?.let { Pick.New(it) }
                    ?: going.removeFirstOrNull()?.let { Pick.Continue(it) }
                    ?: break
            out += more
        }
        return out
    }

    private fun differs(a: Ranked, b: Ranked): Boolean {
        val x = a.candidate.e
        val y = b.candidate.e
        return x.type != y.type || x.traits.genres.none { it in y.traits.genres }
    }

    /** 0..1: how often this part of the day goes to a film (or a series), once that is known. */
    private fun slotShare(history: Titles, hour: Int, r: Ranked): Float {
        val slot = History.slot(hour)
        fun days(type: MediaType) =
            history.values.filter { it.id.type == type }.sumOf { it.slots[slot] }
        val all = MediaType.entries.sumOf { days(it) }
        return if (all < MIN_OBSERVED) 0f else days(r.candidate.e.type) / all.toFloat()
    }
}
