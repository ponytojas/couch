package dev.ponytojas.couch.core

/** Rest-hero rotation: which items rotate, how often, and the pure timer that decides when. */
object HeroRotation {
    /** Seconds offered in "Ajustes de couch"; 0 = off. */
    val OPTIONS = listOf(30, 45, 60, 0)
    const val DEFAULT_SECONDS = 45

    /** Most items in one rotation (Continue Watching first, then the provider's top titles). */
    const val MAX_ITEMS = 10

    /** The next option after [seconds] (unknown values count as the default). */
    fun next(seconds: Int): Int {
        val i = OPTIONS.indexOf(seconds).takeIf { it >= 0 } ?: OPTIONS.indexOf(DEFAULT_SECONDS)
        return OPTIONS[(i + 1) % OPTIONS.size]
    }

    fun sanitize(seconds: Int): Int = if (seconds in OPTIONS) seconds else DEFAULT_SECONDS

    /**
     * Candidates in rotation order: [first] (what the hero shows now), then [continueWatching],
     * then [tops]; the first occurrence of a key wins; at most [MAX_ITEMS].
     */
    fun <T> candidates(
        first: List<T>,
        continueWatching: List<T>,
        tops: List<T>,
        key: (T) -> String,
    ): List<T> = (first + continueWatching + tops).distinctBy(key).take(MAX_ITEMS)

    /** A rotation needs at least two items; a single one stays put. */
    fun rotates(count: Int, seconds: Int) = seconds > 0 && count >= 2
}

/**
 * Decides when the rest hero advances. Pure: callers pass a monotonic clock. Time only runs while
 * [setActive] is true (couch resumed, focus resting on a dock app, no ↑ row or panel); every key
 * press [reset]s the interval, and so does becoming active again.
 */
class RotationTimer(private val leadMs: Long = PREFETCH_LEAD_MS) {
    private var intervalMs = 0L
    private var active = false
    private var deadline = NONE
    private var prefetched = false

    fun setIntervalSeconds(seconds: Int, now: Long) {
        intervalMs = seconds * 1_000L
        restart(now)
    }

    fun setActive(on: Boolean, now: Long) {
        if (on == active) return
        active = on
        restart(now)
    }

    /** Any key press. */
    fun reset(now: Long) = restart(now)

    /** True once per interval, a little before the switch: time to prepare the next item. */
    fun prefetchDue(now: Long): Boolean {
        if (deadline == NONE || prefetched || now < deadline - leadMs) return false
        prefetched = true
        return true
    }

    /** True when the hero should advance now; starts the next interval. */
    fun due(now: Long): Boolean {
        if (deadline == NONE || now < deadline) return false
        restart(now)
        return true
    }

    private fun restart(now: Long) {
        prefetched = false
        deadline = if (active && intervalMs > 0) now + intervalMs else NONE
    }

    companion object {
        const val PREFETCH_LEAD_MS = 5_000L
        private const val NONE = Long.MIN_VALUE
    }
}

/**
 * Per dock app: the rotation item last shown, so moving away and back resumes there. The item is
 * remembered by key; if the list changed meanwhile it is found again by key, else the old index is
 * clamped.
 */
class RotationMemory {
    private val saved = HashMap<String, Pair<Int, String>>()

    fun remember(scope: String, index: Int, key: String) {
        saved[scope] = index to key
    }

    fun resolve(scope: String, keys: List<String>): Int {
        val (index, key) = saved[scope] ?: return 0
        val found = keys.indexOf(key)
        return if (found >= 0) found else index.coerceIn(0, (keys.size - 1).coerceAtLeast(0))
    }

    fun clear() = saved.clear()
}

/** What an OK press does, decided by where focus is (never by what the hero shows). */
enum class OkAction {
    PANEL_ITEM,
    SETTINGS_ROW,
    CONFIRM_EDIT,
    OPEN_PANEL,
    OPEN_CARD,
    SHEET_BUTTON,
    LAUNCH_APP,
}

object OkRoute {
    fun route(
        panelOpen: Boolean,
        settings: Boolean,
        editing: Boolean,
        zone: Zone,
        sheetOpen: Boolean = false,
    ): OkAction =
        when {
            sheetOpen -> OkAction.SHEET_BUTTON
            panelOpen -> OkAction.PANEL_ITEM
            settings -> OkAction.SETTINGS_ROW
            editing -> OkAction.CONFIRM_EDIT
            zone == Zone.PILL -> OkAction.OPEN_PANEL
            // Only a card in the content row opens an item; dock and grid tiles are plain launches.
            zone == Zone.SHELF -> OkAction.OPEN_CARD
            else -> OkAction.LAUNCH_APP
        }
}
