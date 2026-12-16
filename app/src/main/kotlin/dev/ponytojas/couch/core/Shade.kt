package dev.ponytojas.couch.core

import kotlin.math.ceil
import kotlin.math.sqrt

/**
 * The legibility gradients over the full-bleed art, baked into the art's pixels once (on a worker)
 * instead of being drawn as two more full-screen layers on every frame: a soft one over the lower
 * part (cards and dock) and a local one behind the title (top-left corner). Geometry is relative to
 * the picture, so it matches the 1920x1080 canvas at any size.
 */
object Shade {
    /**
     * Bottom gradient: clear until [BOTTOM_FROM], [BOTTOM_MID_ALPHA] at [BOTTOM_MID], then to
     * [BOTTOM_ALPHA].
     */
    const val BOTTOM_FROM = 0.38f
    const val BOTTOM_MID = 0.74f
    const val BOTTOM_MID_ALPHA = 0.5f
    const val BOTTOM_ALPHA = 0.9f

    /**
     * Title gradient: an ellipse from the title anchor, [TITLE_ALPHA] flat up to [TITLE_PLATEAU] of
     * its radii, then a smooth fall to clear. The radii (x width) cover the title block (two lines
     * of 2xl, the metadata line) and `space.16` around it, so the text stays AA even over light art
     * or a title baked into the picture.
     */
    const val TITLE_ALPHA = 0.55f
    const val TITLE_RX = 1300f / 1920f
    const val TITLE_RY = 440f / 1920f
    const val TITLE_PLATEAU = 0.55f

    /**
     * Left-side shade of a text-free backdrop (TMDB), in place of the title ellipse: [SIDE_ALPHA]
     * at the left edge, smoothly clear at [SIDE_REACH] of the width. The title logo or name, the
     * metadata and the progress bar sit on it.
     */
    const val SIDE_ALPHA = 0.8f
    const val SIDE_REACH = 0.6f

    /**
     * The part of the picture the title block sits on (fractions of width and height), and the mean
     * brightness (0..255) there from which a text-free backdrop gets the title ellipse on top of
     * the side shade, in full at [BRIGHT_FULL]: thin logos vanish over a pale sky otherwise.
     */
    const val BLOCK_W = 0.4f
    const val BLOCK_H = 0.3f
    const val BRIGHT_FROM = 70f
    const val BRIGHT_FULL = 150f

    /** How much of the title ellipse a picture needs, 0..1, for the [luma] under its title. */
    fun boost(luma: Float) = ((luma - BRIGHT_FROM) / (BRIGHT_FULL - BRIGHT_FROM)).coerceIn(0f, 1f)

    /** Brightness (0..255) of an ARGB colour. */
    fun luma(c: Int) =
        0.299f * (c shr 16 and 0xFF) + 0.587f * (c shr 8 and 0xFF) + 0.114f * (c and 0xFF)

    /** Opacity (0..1) of the page background over the pixel (x, y) of a w x h picture. */
    fun alpha(
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        anchorX: Float,
        anchorY: Float,
        side: Boolean = false,
        boost: Float = 0f,
    ): Float {
        val bottom = bottom(y.toFloat() / h)
        val ey = (y - anchorY * w) / (TITLE_RY * w)
        val title =
            if (side) sideAndTitle(x, w, (x - anchorX * w) / (TITLE_RX * w), ey * ey, boost)
            else titleShade((x - anchorX * w) / (TITLE_RX * w), ey * ey)
        return 1f - (1f - bottom) * (1f - title)
    }

    private fun bottom(fy: Float): Float =
        when {
            fy <= BOTTOM_FROM -> 0f
            fy <= BOTTOM_MID -> BOTTOM_MID_ALPHA * (fy - BOTTOM_FROM) / (BOTTOM_MID - BOTTOM_FROM)
            else ->
                BOTTOM_MID_ALPHA +
                    (BOTTOM_ALPHA - BOTTOM_MID_ALPHA) * (fy - BOTTOM_MID) / (1f - BOTTOM_MID)
        }

    private fun sideShade(x: Int, w: Int): Float {
        val t = (1f - x.toFloat() / (SIDE_REACH * w)).coerceIn(0f, 1f)
        return SIDE_ALPHA * t * t * (3f - 2f * t)
    }

    private fun sideAndTitle(x: Int, w: Int, ex: Float, ey2: Float, boost: Float): Float {
        val side = sideShade(x, w)
        if (boost <= 0f || ey2 >= 1f) return side
        return 1f - (1f - side) * (1f - boost * titleShade(ex, ey2))
    }

    /** The title ellipse at normalised offsets (ex, ey squared); no square root outside it. */
    private fun titleShade(ex: Float, ey2: Float): Float {
        val d2 = ex * ex + ey2
        if (d2 >= 1f) return 0f
        val d = sqrt(d2)
        if (d <= TITLE_PLATEAU) return TITLE_ALPHA
        val t = (d - TITLE_PLATEAU) / (1f - TITLE_PLATEAU)
        return TITLE_ALPHA * (1f - t * t * (3f - 2f * t))
    }

    /**
     * Shades row [y] of a w x h picture held in [px] (ARGB, one row, starting at index 0), towards
     * the opaque colour [bg]. Anchors are fractions of the width (x and y both). Same values as
     * [alpha], with the per-row parts computed once and the clear part of the row skipped.
     */
    fun row(
        px: IntArray,
        y: Int,
        w: Int,
        h: Int,
        bg: Int,
        anchorX: Float,
        anchorY: Float,
        side: Boolean = false,
        boost: Float = 0f,
    ) {
        val br = bg shr 16 and 0xFF
        val bgG = bg shr 8 and 0xFF
        val bb = bg and 0xFF
        val keepBottom = 1f - bottom(y.toFloat() / h)
        val ax = anchorX * w
        val rx = TITLE_RX * w
        val ey = (y - anchorY * w) / (TITLE_RY * w)
        val ey2 = ey * ey
        // With the bottom gradient clear here, nothing right of the title shade changes.
        val end =
            when {
                keepBottom < 1f -> w
                side && (boost <= 0f || ey2 >= 1f) -> minOf(w, ceil(SIDE_REACH * w).toInt() + 1)
                side -> minOf(w, ceil(maxOf(SIDE_REACH * w, ax + rx)).toInt() + 1)
                ey2 >= 1f -> 0
                else -> minOf(w, ceil(ax + rx).toInt() + 1)
            }
        for (x in 0 until end) {
            val title =
                if (side) sideAndTitle(x, w, (x - ax) / rx, ey2, boost)
                else if (ey2 >= 1f) 0f else titleShade((x - ax) / rx, ey2)
            val a = 1f - keepBottom * (1f - title)
            if (a <= 0f) continue
            val c = px[x]
            val keep = 1f - a
            val r = ((c shr 16 and 0xFF) * keep + br * a + 0.5f).toInt()
            val g = ((c shr 8 and 0xFF) * keep + bgG * a + 0.5f).toInt()
            val b = ((c and 0xFF) * keep + bb * a + 0.5f).toInt()
            px[x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }
}
