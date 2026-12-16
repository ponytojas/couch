package dev.ponytojas.couch.rec

import dev.ponytojas.couch.data.Marks

/**
 * Whether the taste earns its place: each title the user chose lately is ranked among today's
 * candidates by a taste made only from what came before it, and by quality and popularity alone.
 * Only these sums are ever logged, never a title.
 */
class Evaluation(
    val events: Int,
    /** Mean of 1 / position, 1 = always first; with the taste and without it. */
    val taste: Float,
    val plain: Float,
    /** Share that came among the first ten. */
    val tasteTop: Float,
    val plainTop: Float,
) {
    /** Too few events say nothing either way. */
    val conclusive: Boolean
        get() = events >= MIN_EVENTS

    companion object {
        const val MIN_EVENTS = 20
        private const val TOP = 10

        /** [played]: the chosen titles as candidates (without what makes them known as chosen). */
        fun run(history: Titles, played: List<Candidate>, pool: List<Candidate>): Evaluation {
            val events =
                played
                    .mapNotNull { c -> history[c.id]?.takeIf { it.first > 0L }?.let { it to c } }
                    .sortedByDescending { it.first.first }
                    .take(MIN_EVENTS)
            val others = pool.filter { c -> events.none { it.second.id == c.id } }
            val positions = events.map { (seen, c) ->
                val before = history.filterValues { it.first in 1 until seen.first }
                val none: Marks = emptyMap()
                fun place(h: Titles) =
                    Ranker.score(
                            others + c,
                            Taste.of(h, none, seen.first, (others + c).map { it.e.traits }),
                        )
                        .indexOfFirst { it.candidate.id == c.id } + 1
                place(before) to place(emptyMap())
            }
            fun mean(of: (Pair<Int, Int>) -> Float) =
                if (positions.isEmpty()) 0f else positions.map(of).average().toFloat()
            return Evaluation(
                positions.size,
                mean { 1f / it.first },
                mean { 1f / it.second },
                mean { if (it.first <= TOP) 1f else 0f },
                mean { if (it.second <= TOP) 1f else 0f },
            )
        }
    }
}
