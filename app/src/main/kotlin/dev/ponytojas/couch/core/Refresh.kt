package dev.ponytojas.couch.core

/**
 * When the TMDB lists are loaded again. Pure: callers pass a monotonic clock that keeps counting in
 * standby (the wall clock is wrong for a while after the TV boots).
 *
 * A complete load is only checked again after [CHECK_MS] (the disk cache decides whether that needs
 * the network). One that could not reach TMDB served old lists, typically because the TV woke up
 * before its Wi-Fi: it is retried after a few seconds, then less and less often.
 */
class RefreshPolicy {
    private var dueAt = NEVER
    private var failures = 0

    /** A load ended; [complete] = nothing it needed was out of reach. */
    fun loaded(complete: Boolean, now: Long) {
        if (complete) {
            failures = 0
            dueAt = now + CHECK_MS
        } else {
            dueAt = now + RETRY_MS[failures.coerceAtMost(RETRY_MS.size - 1)]
            failures++
        }
    }

    /** couch is on top again: an incomplete load starts over with the short retries. */
    fun resumed(now: Long) {
        if (failures == 0) return
        failures = 0
        dueAt = now
    }

    /** Nothing to refresh (no key, or a wrong one). */
    fun stop() {
        dueAt = NEVER
        failures = 0
    }

    /** Milliseconds until the next load (0 = now), or null when none is planned. */
    fun dueIn(now: Long): Long? = if (dueAt == NEVER) null else (dueAt - now).coerceAtLeast(0L)

    companion object {
        const val CHECK_MS = 30L * 60 * 1000
        val RETRY_MS = listOf(5_000L, 15_000L, 60_000L, 10L * 60 * 1000)
        private const val NEVER = Long.MIN_VALUE
    }
}

/** Which of the popular titles are shown today, and in what order. */
object DailyMix {
    /**
     * [ranked] (best first) reordered for [day]: first today's [count], spread evenly over the
     * whole ranking, then the rest by rank. A list of three times [count] repeats nothing for three
     * days; one too short for that at least starts with another title every day.
     */
    fun <T> order(ranked: List<T>, day: Long, count: Int): List<T> {
        if (ranked.size < 2 || count < 1) return ranked
        val groups = (ranked.size + count - 1) / count
        if (groups == 1) {
            val shift = Math.floorMod(day, ranked.size.toLong()).toInt()
            return ranked.drop(shift) + ranked.take(shift)
        }
        val today = Math.floorMod(day, groups.toLong()).toInt()
        val (picked, rest) = ranked.withIndex().partition { it.index % groups == today }
        return (picked + rest).map { it.value }
    }

    /** One from each list in turn, so no single app fills the start of the row. */
    fun <T> interleave(lists: List<List<T>>): List<T> {
        val longest = lists.maxOfOrNull { it.size } ?: 0
        return (0 until longest).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }
    }
}
