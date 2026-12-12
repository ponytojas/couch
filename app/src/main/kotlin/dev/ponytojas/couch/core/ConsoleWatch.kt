package dev.ponytojas.couch.core

/** A "device turned on" card: the input it is for and when it was first seen on. */
data class ConsoleCard(val inputId: String, val since: Long)

/**
 * Which HDMI inputs just powered on, for the card at the head of the content row. Only transitions
 * seen while couch runs count (STANDBY, DISCONNECTED or absent to CONNECTED): the first list is the
 * baseline, so a console that is already on at start never gets a card. A card goes when the device
 * stops being on, the input is hidden or gone, it was switched to ([dismiss]) or [ttlMs] passed.
 * Pure; times come from the caller (a monotonic clock).
 */
class ConsoleWatch(private val ttlMs: Long = TTL_MS) {
    private var last: Map<String, InputSignal>? = null
    private var cards: List<ConsoleCard> = emptyList()

    /** The inputs as listed now; returns the cards that stand (newest first). */
    fun update(inputs: List<TvInput>, now: Long): List<ConsoleCard> {
        // An empty list is a failed read, not a TV without inputs: it neither starts the baseline
        // nor wipes it (the next real list would turn every input on).
        if (inputs.isEmpty()) return cards
        val prev = last
        val byId = inputs.associateBy { it.id }
        var next = cards.filter { c ->
            val i = byId[c.inputId]
            i != null && !i.hidden && i.power == InputSignal.CONNECTED && now - c.since < ttlMs
        }
        if (prev != null) {
            for (i in inputs) {
                val before = prev[i.id]
                val turnedOn =
                    i.kind == InputKind.HDMI &&
                        !i.hidden &&
                        i.power == InputSignal.CONNECTED &&
                        (before == null ||
                            before == InputSignal.STANDBY ||
                            before == InputSignal.DISCONNECTED)
                if (turnedOn)
                    next = listOf(ConsoleCard(i.id, now)) + next.filter { it.inputId != i.id }
            }
        }
        last = inputs.associate { it.id to it.power }
        cards = next
        return next
    }

    /** Drops cards older than the time to live. */
    fun expire(now: Long): List<ConsoleCard> {
        cards = cards.filter { now - it.since < ttlMs }
        return cards
    }

    /** The card was used (the TV switched to the input): it goes until the next power-on. */
    fun dismiss(inputId: String): List<ConsoleCard> {
        cards = cards.filter { it.inputId != inputId }
        return cards
    }

    /** When the oldest card expires, or null without cards. */
    fun deadline(): Long? = cards.minOfOrNull { it.since + ttlMs }

    /** The cards with their inputs as listed now (so a renamed input shows its new name). */
    fun visible(inputs: List<TvInput>): List<Pair<ConsoleCard, TvInput>> = cards.mapNotNull { c ->
        inputs.firstOrNull { it.id == c.inputId }?.let { c to it }
    }

    companion object {
        const val TTL_MS = 10L * 60 * 1000
    }
}
