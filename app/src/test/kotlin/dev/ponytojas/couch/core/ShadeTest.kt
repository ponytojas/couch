package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ShadeTest {
    private val ax = 94f / 1920f
    private val ay = 50f / 1920f

    @Test
    fun middleOfPictureIsUntouched() {
        assertEquals(0f, Shade.alpha(1500, 300, 1920, 1080, ax, ay), 0.001f)
    }

    @Test
    fun bottomGetsDarkerTowardsTheEdge() {
        val mid = Shade.alpha(960, 800, 1920, 1080, ax, ay)
        val low = Shade.alpha(960, 1079, 1920, 1080, ax, ay)
        assertTrue(mid > 0.45f && mid < 0.6f)
        assertEquals(Shade.BOTTOM_ALPHA, low, 0.01f)
    }

    @Test
    fun titleCornerIsDarkestAtTheAnchorAndFadesOut() {
        val at = Shade.alpha(94, 50, 1920, 1080, ax, ay)
        val far = Shade.alpha(1500, 50, 1920, 1080, ax, ay)
        assertEquals(Shade.TITLE_ALPHA, at, 0.01f)
        assertEquals(0f, far, 0.001f)
    }

    @Test
    fun titleBlockAndTheSpaceAroundItStayDark() {
        // End of a long title line and its second line plus space.16 below.
        assertTrue(Shade.alpha(900, 50, 1920, 1080, ax, ay) > 0.9f * Shade.TITLE_ALPHA)
        assertEquals(Shade.TITLE_ALPHA, Shade.alpha(400, 250, 1920, 1080, ax, ay), 0.001f)
    }

    @Test
    fun rowBlendsTowardsTheBackground() {
        val px = IntArray(4) { 0xFFFFFFFF.toInt() }
        Shade.row(
            px,
            y = 1079,
            w = 4,
            h = 1080,
            bg = 0xFF000000.toInt(),
            anchorX = 0f,
            anchorY = 0f,
        )
        val r = px[3] shr 16 and 0xFF
        assertEquals(26f, r.toFloat(), 2f)
    }
}

class ShadeSideTest {
    @Test
    fun sideShadeIsStrongestAtTheLeftEdgeAndClearBeyondItsReach() {
        val w = 1280
        val h = 720
        val left = Shade.alpha(0, 100, w, h, 0f, 0f, side = true)
        val mid = Shade.alpha((w * 0.3f).toInt(), 100, w, h, 0f, 0f, side = true)
        val far = Shade.alpha((w * 0.7f).toInt(), 100, w, h, 0f, 0f, side = true)
        org.junit.Assert.assertEquals(Shade.SIDE_ALPHA, left, 0.001f)
        org.junit.Assert.assertTrue(mid in 0.05f..left)
        org.junit.Assert.assertEquals(0f, far, 0.001f)
    }

    @Test
    fun sideShadeKeepsTheBottomFade() {
        val a = Shade.alpha(900, 700, 1280, 720, 0f, 0f, side = true)
        org.junit.Assert.assertTrue(a > 0.5f)
    }

    @Test
    fun rowMatchesAlphaEverywhere() {
        // The row skips the clear part and hoists per-row maths: every pixel must still get
        // exactly what [Shade.alpha] says.
        val w = 320
        val h = 180
        val bg = 0xFF101418.toInt()
        val grey = 0xFF808080.toInt()
        for ((side, boost) in listOf(false to 0f, true to 0f, true to 0.6f, true to 1f)) {
            for (y in 0 until h) {
                val px = IntArray(w) { grey }
                Shade.row(px, y, w, h, bg, ANCHOR_X, ANCHOR_Y, side, boost)
                for (x in 0 until w) {
                    val a = Shade.alpha(x, y, w, h, ANCHOR_X, ANCHOR_Y, side, boost)
                    val want =
                        if (a <= 0f) 0x80 else ((0x80 * (1f - a)) + (0x10 * a) + 0.5f).toInt()
                    assertEquals("side=$side x=$x y=$y", want, px[x] shr 16 and 0xFF)
                }
            }
        }
    }

    @Test
    fun onlyAPaleTitleAreaGetsMoreShade() {
        assertEquals(0f, Shade.boost(40f), 0f)
        assertEquals(1f, Shade.boost(200f), 0f)
        assertEquals(255f, Shade.luma(0xFFFFFFFF.toInt()), 0.5f)
        // The right end of a logo, where the side shade alone has mostly faded.
        val plain = Shade.alpha(540, 100, 1920, 1080, ANCHOR_X, ANCHOR_Y, side = true)
        val pale = Shade.alpha(540, 100, 1920, 1080, ANCHOR_X, ANCHOR_Y, side = true, boost = 1f)
        assertTrue(plain < 0.5f)
        assertTrue(pale > 0.7f)
    }

    private companion object {
        const val ANCHOR_X = 94f / 1920f
        const val ANCHOR_Y = 50f / 1920f
    }
}
