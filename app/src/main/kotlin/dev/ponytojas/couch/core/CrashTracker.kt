package dev.ponytojas.couch.core

/** Counts consecutive early crashes (within [WINDOW_MS] of process start); safe mode at [LIMIT]. */
object CrashTracker {
    const val WINDOW_MS = 60_000L
    const val LIMIT = 3

    fun afterCrash(count: Int, uptimeMs: Long): Int = if (uptimeMs <= WINDOW_MS) count + 1 else 0

    fun safeMode(count: Int): Boolean = count >= LIMIT
}
