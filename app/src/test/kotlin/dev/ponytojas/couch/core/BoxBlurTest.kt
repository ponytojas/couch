package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoxBlurTest {
    private fun gray(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    @Test
    fun flatImageStaysFlat() {
        val px = IntArray(12 * 7) { gray(100) }
        BoxBlur.apply(px, 12, 7, 3)
        assertTrue(px.all { it == gray(100) })
    }

    @Test
    fun brightPixelSpreadsAndKeepsEnergy() {
        val w = 21
        val h = 21
        val px = IntArray(w * h) { gray(0) }
        px[10 * w + 10] = gray(255)
        BoxBlur.apply(px, w, h, 2, passes = 1)
        assertTrue((px[10 * w + 10] and 0xFF) < 255)
        assertTrue((px[10 * w + 11] and 0xFF) > 0)
        val sum = px.sumOf { it and 0xFF }
        assertTrue("energy $sum", sum in 240..255)
        assertEquals(0xFF, px[0] ushr 24)
    }

    @Test
    fun tintMovesPixelsTowardTheColour() {
        val px = intArrayOf(gray(200), gray(0))
        BoxBlur.tint(px, gray(100), 0.5f)
        assertEquals(gray(150), px[0])
        assertEquals(gray(50), px[1])
    }

    @Test
    fun compressLumaKeepsSaturatedPixelsDark() {
        val floor = 0.08f
        val cap = 0.30f
        val px =
            intArrayOf(
                0xFF0000FF.toInt(),
                0xFFFF0000.toInt(),
                0xFF000000.toInt(),
                0xFFFFFFFF.toInt(),
            )
        BoxBlur.compressLuma(px, floor, cap)
        for (c in px) {
            val max = maxOf(c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF)
            assertTrue("channel $max over 2 * cap", max <= (2 * cap * 255).toInt() + 1)
        }
    }

    @Test
    fun boostedChromaLiftsDarkBannersWithoutBlowingOut() {
        // A dark blue banner pixel: the saturation boost keeps it blue but every channel stays
        // within [0, 2 * target].
        val px = intArrayOf(0xFF101830.toInt())
        BoxBlur.compressLuma(px, 0.20f, 0.92f, chroma = 1.8f)
        val c = px[0]
        val r = c shr 16 and 0xFF
        val g = c shr 8 and 0xFF
        val b = c and 0xFF
        assertTrue("blue stays the strongest channel", b > g && g > r)
        assertTrue("lifted above the source", b > 0x30)
        assertTrue("not blown out", b < 0xB0)
    }
}
