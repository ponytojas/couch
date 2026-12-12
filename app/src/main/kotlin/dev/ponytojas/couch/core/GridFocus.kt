package dev.ponytojas.couch.core

enum class Dir {
    UP,
    DOWN,
    LEFT,
    RIGHT,
}

enum class Zone {
    /** The dock (first row, the rest state) and the rows of apps under it. */
    GRID,
    /** The content row above the dock (Continue Watching, recommendations). */
    SHELF,
    /** The glass pill top-right (time and avatar). */
    PILL,
}

/**
 * Logical focus of the home screen: the app grid (row-major, [index]) or the Top Shelf cards above
 * it ([shelfIndex]). [desiredCol] is the column remembered while moving through rows, so a short
 * last row does not lose the column.
 */
data class FocusState(
    val zone: Zone = Zone.GRID,
    val index: Int = 0,
    val shelfIndex: Int = 0,
    val desiredCol: Int = 0,
)

class FocusNav(private val columns: Int) {
    fun row(index: Int) = index / columns

    fun col(index: Int) = index % columns

    /** Keeps [s] valid after the item or card counts changed. */
    fun clamp(s: FocusState, itemCount: Int, shelfCount: Int): FocusState {
        val index = s.index.coerceIn(0, maxOf(itemCount - 1, 0))
        val shelf = s.shelfIndex.coerceIn(0, maxOf(shelfCount - 1, 0))
        val zone = if (s.zone == Zone.SHELF && shelfCount == 0) Zone.GRID else s.zone
        return s.copy(zone = zone, index = index, shelfIndex = shelf, desiredCol = col(index))
    }

    fun move(s: FocusState, dir: Dir, itemCount: Int, shelfCount: Int): FocusState {
        if (itemCount == 0) return s
        return when (s.zone) {
            Zone.PILL -> movePill(s, dir, shelfCount)
            Zone.SHELF -> moveShelf(s, dir, shelfCount)
            Zone.GRID -> moveGrid(s, dir, itemCount, shelfCount)
        }
    }

    /**
     * The content row is out (and the dock one row down) while focus is in it or on the pill above.
     */
    fun revealed(s: FocusState, shelfCount: Int) =
        s.zone == Zone.SHELF || (s.zone == Zone.PILL && shelfCount > 0)

    private fun movePill(s: FocusState, dir: Dir, shelfCount: Int): FocusState =
        if (dir == Dir.DOWN) s.copy(zone = if (shelfCount > 0) Zone.SHELF else Zone.GRID) else s

    private fun moveShelf(s: FocusState, dir: Dir, shelfCount: Int): FocusState =
        when (dir) {
            Dir.LEFT -> s.copy(shelfIndex = maxOf(s.shelfIndex - 1, 0))
            Dir.RIGHT -> s.copy(shelfIndex = minOf(s.shelfIndex + 1, maxOf(shelfCount - 1, 0)))
            Dir.DOWN -> s.copy(zone = Zone.GRID)
            Dir.UP -> s.copy(zone = Zone.PILL)
        }

    private fun moveGrid(s: FocusState, dir: Dir, itemCount: Int, shelfCount: Int): FocusState {
        val row = row(s.index)
        val col = col(s.index)
        return when (dir) {
            Dir.LEFT -> if (col > 0) changed(s, s.index - 1).copy(desiredCol = col - 1) else s
            Dir.RIGHT ->
                if (col < columns - 1 && s.index + 1 < itemCount) {
                    changed(s, s.index + 1).copy(desiredCol = col + 1)
                } else s
            Dir.DOWN -> {
                val start = (row + 1) * columns
                if (start >= itemCount) s
                else changed(s, minOf(start + s.desiredCol, itemCount - 1))
            }
            Dir.UP ->
                when {
                    row > 0 -> changed(s, (row - 1) * columns + s.desiredCol)
                    shelfCount > 0 -> s.copy(zone = Zone.SHELF)
                    else -> s.copy(zone = Zone.PILL)
                }
        }
    }

    /** Moving to another app resets the shelf position: the shelf now shows a different app. */
    private fun changed(s: FocusState, index: Int) =
        if (index == s.index) s else s.copy(index = index, shelfIndex = 0)
}
