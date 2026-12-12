package dev.ponytojas.couch.core

import kotlin.math.abs

/** Cheap blur for the small backdrop bitmap: repeated separable box blur on opaque ARGB pixels. */
object BoxBlur {
    private const val CHROMA = 0.6f

    fun apply(px: IntArray, w: Int, h: Int, radius: Int, passes: Int = 3) {
        require(px.size == w * h) { "pixel count does not match ${w}x$h" }
        if (radius <= 0 || w == 0 || h == 0) return
        val tmp = IntArray(px.size)
        repeat(passes) {
            pass(px, tmp, w, h, radius, horizontal = true)
            pass(tmp, px, w, h, radius, horizontal = false)
        }
    }

    /** Composites the opaque colour [rgb] at [alpha] over every pixel (bakes the scrim in). */
    fun tint(px: IntArray, rgb: Int, alpha: Float) {
        val keep = 1f - alpha
        val tr = (rgb shr 16 and 0xFF) * alpha
        val tg = (rgb shr 8 and 0xFF) * alpha
        val tb = (rgb and 0xFF) * alpha
        for (i in px.indices) {
            val c = px[i]
            val r = ((c shr 16 and 0xFF) * keep + tr + 0.5f).toInt()
            val g = ((c shr 8 and 0xFF) * keep + tg + 0.5f).toInt()
            val b = ((c and 0xFF) * keep + tb + 0.5f).toInt()
            px[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
    }

    /**
     * Maps every pixel's luminance l (0..1) to [floor] + l x ([cap] - [floor]) exactly, keeping
     * [chroma] of its colour difference (so near-black pixels cannot turn into saturated dots).
     */
    fun compressLuma(px: IntArray, floor: Float, cap: Float, chroma: Float = CHROMA) {
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16 and 0xFF) / 255f
            val g = (c shr 8 and 0xFF) / 255f
            val b = (c and 0xFF) / 255f
            val l = 0.2126f * r + 0.7152f * g + 0.0722f * b
            val target = floor + l * (cap - floor)
            // Saturated low-luma pixels (pure blue has weight 0.07) would keep a large chroma
            // offset and show as
            // bright dots: bound the offset so every channel stays within [0, 2 * target].
            val dev = maxOf(abs(r - l), abs(g - l), abs(b - l))
            val k = if (dev > 0f) minOf(chroma, target / dev) else 0f
            fun ch(v: Float) = ((target + (v - l) * k) * 255f + 0.5f).toInt().coerceIn(0, 255)
            px[i] = (0xFF shl 24) or (ch(r) shl 16) or (ch(g) shl 8) or ch(b)
        }
    }

    private fun pass(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
        val len = if (horizontal) w else h
        val lines = if (horizontal) h else w
        val step = if (horizontal) 1 else w
        val window = 2 * r + 1
        for (line in 0 until lines) {
            val base = if (horizontal) line * w else line
            var sr = 0
            var sg = 0
            var sb = 0
            for (k in -r..r) {
                val c = src[base + k.coerceIn(0, len - 1) * step]
                sr += c shr 16 and 0xFF
                sg += c shr 8 and 0xFF
                sb += c and 0xFF
            }
            for (i in 0 until len) {
                dst[base + i * step] =
                    (0xFF shl 24) or
                        ((sr / window) shl 16) or
                        ((sg / window) shl 8) or
                        (sb / window)
                val add = src[base + (i + r + 1).coerceAtMost(len - 1) * step]
                val sub = src[base + (i - r).coerceAtLeast(0) * step]
                sr += (add shr 16 and 0xFF) - (sub shr 16 and 0xFF)
                sg += (add shr 8 and 0xFF) - (sub shr 8 and 0xFF)
                sb += (add and 0xFF) - (sub and 0xFF)
            }
        }
    }
}
