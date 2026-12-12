package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Test

class FocusNavTest {
    private val nav = FocusNav(5)

    private fun move(s: FocusState, vararg dirs: Dir, items: Int = 13, shelf: Int = 3) =
        dirs.fold(s) { acc, d -> nav.move(acc, d, items, shelf) }

    @Test
    fun leftRightStopAtRowEnds() {
        val s = move(FocusState(), Dir.LEFT)
        assertEquals(0, s.index)
        val r = move(FocusState(), Dir.RIGHT, Dir.RIGHT, Dir.RIGHT, Dir.RIGHT, Dir.RIGHT)
        assertEquals(4, r.index)
    }

    @Test
    fun rightStopsAtLastItem() {
        val s =
            move(FocusState(index = 10, desiredCol = 0), Dir.RIGHT, Dir.RIGHT, Dir.RIGHT, Dir.RIGHT)
        assertEquals(12, s.index)
    }

    @Test
    fun downClampsToShortLastRowAndRemembersColumn() {
        // 13 items: rows of 5, 5, 3. Column 4 on row 0.
        var s = FocusState(index = 4, desiredCol = 4)
        s = move(s, Dir.DOWN)
        assertEquals(9, s.index)
        s = move(s, Dir.DOWN)
        assertEquals(12, s.index)
        s = move(s, Dir.UP)
        assertEquals(9, s.index)
    }

    @Test
    fun downAtLastRowStays() {
        val s = move(FocusState(index = 11, desiredCol = 1), Dir.DOWN)
        assertEquals(11, s.index)
    }

    @Test
    fun upFromFirstRowEntersShelfOrGoesStraightToThePill() {
        assertEquals(Zone.SHELF, move(FocusState(), Dir.UP).zone)
        assertEquals(Zone.PILL, move(FocusState(), Dir.UP, shelf = 0).zone)
    }

    @Test
    fun dockThenRowThenPillAndBack() {
        var s = move(FocusState(index = 3, desiredCol = 3), Dir.UP)
        assertEquals(Zone.SHELF, s.zone)
        s = move(s, Dir.UP)
        assertEquals(Zone.PILL, s.zone)
        // the pill goes nowhere sideways or further up
        assertEquals(s, move(s, Dir.LEFT, Dir.RIGHT, Dir.UP))
        s = move(s, Dir.DOWN)
        assertEquals(Zone.SHELF, s.zone)
        s = move(s, Dir.DOWN)
        assertEquals(Zone.GRID, s.zone)
        assertEquals(3, s.index)
    }

    @Test
    fun pillWithoutRowReturnsToDock() {
        val s = move(FocusState(), Dir.UP, Dir.DOWN, shelf = 0)
        assertEquals(Zone.GRID, s.zone)
    }

    @Test
    fun rowIsRevealedInRowAndOnPillOnlyWhenThereIsARow() {
        assertEquals(false, nav.revealed(FocusState(), 3))
        assertEquals(true, nav.revealed(FocusState(zone = Zone.SHELF), 3))
        assertEquals(true, nav.revealed(FocusState(zone = Zone.PILL), 3))
        assertEquals(false, nav.revealed(FocusState(zone = Zone.PILL), 0))
    }

    @Test
    fun upFromRowTwoOfTheGridDoesNotRevealTheRow() {
        val s = move(FocusState(index = 7, desiredCol = 2), Dir.UP)
        assertEquals(Zone.GRID, s.zone)
        assertEquals(2, s.index)
    }

    @Test
    fun shelfMovesWithinCardsAndDownReturnsToGrid() {
        var s = move(FocusState(index = 2, desiredCol = 2), Dir.UP, Dir.RIGHT, Dir.RIGHT, Dir.RIGHT)
        assertEquals(Zone.SHELF, s.zone)
        assertEquals(2, s.shelfIndex)
        s = move(s, Dir.LEFT, Dir.LEFT, Dir.LEFT)
        assertEquals(0, s.shelfIndex)
        s = move(s, Dir.DOWN)
        assertEquals(Zone.GRID, s.zone)
        assertEquals(2, s.index)
    }

    @Test
    fun changingAppResetsShelfIndex() {
        val s = FocusState(shelfIndex = 2)
        assertEquals(0, move(s, Dir.RIGHT).shelfIndex)
    }

    @Test
    fun clampAfterItemsShrink() {
        val s = nav.clamp(FocusState(index = 12, shelfIndex = 5, zone = Zone.SHELF), 8, 0)
        assertEquals(7, s.index)
        assertEquals(Zone.GRID, s.zone)
        assertEquals(2, s.desiredCol)
    }

    @Test
    fun emptyGridIsInert() {
        assertEquals(FocusState(), nav.move(FocusState(), Dir.DOWN, 0, 0))
    }
}
