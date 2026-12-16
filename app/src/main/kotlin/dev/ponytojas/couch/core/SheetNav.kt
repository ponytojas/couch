package dev.ponytojas.couch.core

/** D-pad movement over buttons laid out in rows of different lengths. */
object SheetNav {
    fun <T> move(rows: List<List<T>>, current: T, dir: Dir): T {
        val r = rows.indexOfFirst { current in it }
        if (r < 0) return rows.firstOrNull()?.firstOrNull() ?: current
        val c = rows[r].indexOf(current)
        return when (dir) {
            Dir.LEFT -> rows[r].getOrNull(c - 1)
            Dir.RIGHT -> rows[r].getOrNull(c + 1)
            Dir.UP -> rows.getOrNull(r - 1)?.let { it[c.coerceAtMost(it.size - 1)] }
            Dir.DOWN -> rows.getOrNull(r + 1)?.let { it[c.coerceAtMost(it.size - 1)] }
        } ?: current
    }
}
