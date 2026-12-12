package dev.ponytojas.couch.core

import kotlin.math.max
import kotlin.math.min

/**
 * Vertical geometry of the app grid in canvas px (1920x1080 design canvas). A row is [tileH] tall
 * with [rowGap] under it; the focus label of the row lives in that gap and takes [labelSlot].
 */
class GridGeometry(
    val gridTop: Float,
    val tileH: Float,
    val rowGap: Float,
    val safeTop: Float,
    val safeBottom: Float,
    /** How far the focused tile grows past its box (scale 1.1 on a 180 px tile: 9 px). */
    val overhang: Float,
    /** Space under a tile that its focus label needs (overhang + gap + text line). */
    val labelSlot: Float,
) {
    val pitch: Float
        get() = tileH + rowGap

    /** Height from the top of a row to the bottom of its focus label. */
    val rowExtent: Float
        get() = tileH + labelSlot
}

/**
 * Scrolls the grid by whole rows and keeps every visible row inside the safe area. The focused row
 * sits second from the top when scrolled (one row of context above); the scroll stops once the last
 * row (with its label) ends at the bottom of the safe area, so the last rows sit low.
 */
object GridScroll {
    /** Rows that fit under the shelf without scrolling. */
    fun unscrolledRows(g: GridGeometry): Int =
        max(0, ((g.safeBottom - g.gridTop - g.rowExtent) / g.pitch).toInt() + 1)

    /** Scroll offset (canvas px, >= 0) for the focus on [row] of [rowCount] rows. */
    fun scroll(row: Int, rowCount: Int, g: GridGeometry): Float {
        if (rowCount <= 0 || row < unscrolledRows(g)) return 0f
        val wanted = g.gridTop + (row - 1) * g.pitch - (g.safeTop + g.overhang)
        val last = g.gridTop + (rowCount - 1) * g.pitch + g.rowExtent - g.safeBottom
        return max(0f, min(wanted, last))
    }

    /** Top of [row] on screen at the given [scroll]. */
    fun rowTop(row: Int, scroll: Float, g: GridGeometry): Float = g.gridTop + row * g.pitch - scroll

    /** Rows whose tile and focus label lie fully inside the safe area at [scroll]. */
    fun visibleRows(scroll: Float, rowCount: Int, g: GridGeometry): IntRange {
        val rows =
            (0 until rowCount).filter {
                val top = rowTop(it, scroll, g)
                top >= g.safeTop - EPS && top + g.rowExtent <= g.safeBottom + EPS
            }
        return if (rows.isEmpty()) IntRange.EMPTY else rows.first()..rows.last()
    }

    /** Opacity 0..1 for a tile at [top]: fades over half a tile height outside the safe area. */
    fun edgeAlpha(top: Float, g: GridGeometry): Float {
        val fade = g.tileH / 2f
        val above = (top - (g.safeTop - fade)) / fade
        val below = (g.safeBottom + fade - (top + g.tileH)) / fade
        return min(above, below).coerceIn(0f, 1f)
    }

    private const val EPS = 0.5f
}
