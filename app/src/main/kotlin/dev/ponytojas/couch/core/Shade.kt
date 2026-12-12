package dev.ponytojas.couch.core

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

    /** Opacity (0..1) of the page background over the pixel (x, y) of a w x h picture. */
    fun alpha(
        x: Int,
        y: Int,
        w: Int,
        h: Int,
        anchorX: Float,
        anchorY: Float,
        side: Boolean = false,
    ): Float {
        val fy = y.toFloat() / h
        val bottom =
            when {
                fy <= BOTTOM_FROM -> 0f
                fy <= BOTTOM_MID ->
                    BOTTOM_MID_ALPHA * (fy - BOTTOM_FROM) / (BOTTOM_MID - BOTTOM_FROM)
                else ->
                    BOTTOM_MID_ALPHA +
                        (BOTTOM_ALPHA - BOTTOM_MID_ALPHA) * (fy - BOTTOM_MID) / (1f - BOTTOM_MID)
            }
        val dx = x - anchorX * w
        val dy = y - anchorY * w
        val ex = dx / (TITLE_RX * w)
        val ey = dy / (TITLE_RY * w)
        val d = sqrt(ex * ex + ey * ey)
        val title =
            if (side) {
                val t = (1f - x.toFloat() / (SIDE_REACH * w)).coerceIn(0f, 1f)
                SIDE_ALPHA * t * t * (3f - 2f * t)
            } else
                when {
                    d >= 1f -> 0f
                    d <= TITLE_PLATEAU -> TITLE_ALPHA
                    else -> {
                        val t = (d - TITLE_PLATEAU) / (1f - TITLE_PLATEAU)
                        TITLE_ALPHA * (1f - t * t * (3f - 2f * t))
                    }
                }
        return 1f - (1f - bottom) * (1f - title)
    }

    /**
     * Shades row [y] of a w x h picture held in [px] (ARGB, one row, starting at index 0), towards
     * the opaque colour [bg]. Anchors are fractions of the width (x and y both).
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
    ) {
        val br = bg shr 16 and 0xFF
        val bgG = bg shr 8 and 0xFF
        val bb = bg and 0xFF
        for (x in 0 until w) {
            val a = alpha(x, y, w, h, anchorX, anchorY, side)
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
