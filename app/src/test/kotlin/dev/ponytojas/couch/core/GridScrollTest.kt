package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridScrollTest {
    // Dock layout: first row at 830 (dock top 790 + padding 40), 142 px icons, 72 px row gap.
    private val g = GridGeometry(830f, 142f, 72f, 50f, 1030f, 1080f, 14f, 58f)

    @Test
    fun firstRowDoesNotScrollAndSecondRowPeeks() {
        assertEquals(1, GridScroll.unscrolledRows(g))
        assertEquals(0f, GridScroll.scroll(0, 6, g), 0.01f)
        // Row 1 starts at 1044: it shows (peeks) at the bottom edge, row 2 is off screen.
        assertEquals(0..1, GridScroll.visibleRows(0f, 6, g))
        assertEquals(0..0, GridScroll.visibleRows(0f, 1, g))
    }

    @Test
    fun scrollPutsPreviousRowAtTopOfSafeArea() {
        val s = GridScroll.scroll(3, 8, g)
        assertEquals(64f, GridScroll.rowTop(2, s, g), 0.01f)
        assertEquals(278f, GridScroll.rowTop(3, s, g), 0.01f)
    }

    @Test
    fun focusedRowAndItsLabelStayInsideSafeArea() {
        for (rows in 1..9) {
            for (row in 0 until rows) {
                val s = GridScroll.scroll(row, rows, g)
                val vis = GridScroll.visibleRows(s, rows, g)
                assertTrue("row $row of $rows not visible", row in vis)
                val top = GridScroll.rowTop(row, s, g)
                assertTrue("row $row top $top", top >= g.safeTop)
                assertTrue("row $row bottom", top + g.rowExtent <= g.safeBottom + 0.5f)
            }
        }
    }

    @Test
    fun twoRowsScrollTheDockRowUpByOneRow() {
        val s = GridScroll.scroll(1, 2, g)
        assertEquals(g.safeBottom, GridScroll.rowTop(1, s, g) + g.rowExtent, 0.01f)
        assertEquals(830f - s, GridScroll.rowTop(0, s, g), 0.01f)
    }

    @Test
    fun scrollStopsWhenLastRowIsFullyVisible() {
        val s = GridScroll.scroll(5, 6, g)
        assertEquals(g.safeBottom, GridScroll.rowTop(5, s, g) + g.rowExtent, 0.01f)
        assertEquals(s, GridScroll.scroll(5, 6, g), 0.01f)
        assertTrue(GridScroll.scroll(4, 6, g) <= s)
    }

    @Test
    fun edgeAlphaFadesAboveSafeAreaOnly() {
        assertEquals(1f, GridScroll.edgeAlpha(60f, g), 0.01f)
        assertEquals(1f, GridScroll.edgeAlpha(1044f, g), 0.01f)
        assertEquals(0f, GridScroll.edgeAlpha(-93f, g), 0.01f)
        assertEquals(0.5f, GridScroll.edgeAlpha(-57f, g), 0.01f)
    }
}
