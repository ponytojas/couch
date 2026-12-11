package dev.ponytojas.couch.core

object DockOrder {
    /** Saved order restricted to installed packages, new packages appended in system order. */
    fun merge(saved: List<String>, installed: List<String>): List<String> {
        val present = installed.toSet()
        val kept = saved.filter { it in present }.distinct()
        val known = kept.toSet()
        return kept + installed.filter { it !in known }
    }

    /**
     * Moves the item at [index] by [delta] positions, clamped to the first [limit] entries. Returns
     * the new list and the item's new index.
     */
    fun moveBy(
        list: List<String>,
        index: Int,
        delta: Int,
        limit: Int = list.size,
    ): Pair<List<String>, Int> {
        if (index !in list.indices || limit <= 0) return list to index
        val target = (index + delta).coerceIn(0, minOf(limit, list.size) - 1)
        if (target == index) return list to index
        val out = list.toMutableList()
        out.add(target, out.removeAt(index))
        return out to target
    }

    /** Saved order after editing the visible list: hidden packages keep their order at the end. */
    fun withHidden(
        visible: List<String>,
        previous: List<String>,
        hidden: Set<String>,
    ): List<String> = visible + previous.filter { it in hidden && it !in visible }
}
