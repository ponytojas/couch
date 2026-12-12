package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridScrollTest {
    private val g = GridGeometry(512f, 180f, 80f, 60f, 1020f, 9f, 52f)

    @Test
    fun firstRowsDoNotScroll() {
        assertEquals(2, GridScroll.unscrolledRows(g))
        assertEquals(0f, GridScroll.scroll(0, 6, g), 0.01f)
        assertEquals(0f, GridScroll.scroll(1, 6, g), 0.01f)
        assertEquals(0..1, GridScroll.visibleRows(0f, 6, g))
    }

    @Test
    fun scrollPutsPreviousRowAtTopOfSafeArea() {
        val s = GridScroll.scroll(3, 8, g)
        assertEquals(69f, GridScroll.rowTop(2, s, g), 0.01f)
        assertEquals(329f, GridScroll.rowTop(3, s, g), 0.01f)
    }

    @Test
    fun visibleRowsStayInsideSafeArea() {
        for (rows in 1..9) {
            for (row in 0 until rows) {
                val s = GridScroll.scroll(row, rows, g)
                val vis = GridScroll.visibleRows(s, rows, g)
                assertTrue("row $row of $rows not visible", row in vis)
                for (r in vis) {
                    val top = GridScroll.rowTop(r, s, g)
                    assertTrue("row $r top $top", top >= g.safeTop)
                    assertTrue("row $r bottom", top + g.rowExtent <= g.safeBottom)
                }
                // the focus label slot of the focused row stays inside too
                assertTrue(GridScroll.rowTop(row, s, g) + g.rowExtent <= g.safeBottom + 0.5f)
            }
        }
    }

    @Test
    fun scrollStopsWhenLastRowIsFullyVisible() {
        val s = GridScroll.scroll(5, 6, g)
        assertEquals(g.safeBottom, GridScroll.rowTop(5, s, g) + g.rowExtent, 0.01f)
        assertEquals(s, GridScroll.scroll(5, 6, g), 0.01f)
        assertTrue(GridScroll.scroll(4, 6, g) <= s)
    }

    @Test
    fun edgeAlphaFadesOutsideSafeArea() {
        assertEquals(1f, GridScroll.edgeAlpha(60f, g), 0.01f)
        assertEquals(1f, GridScroll.edgeAlpha(840f, g), 0.01f)
        assertEquals(0f, GridScroll.edgeAlpha(-30f, g), 0.01f)
        assertEquals(0f, GridScroll.edgeAlpha(930f, g), 0.01f)
        assertEquals(0.5f, GridScroll.edgeAlpha(15f, g), 0.01f)
    }
}
