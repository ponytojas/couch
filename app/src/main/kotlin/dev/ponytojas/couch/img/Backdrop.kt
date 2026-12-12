package dev.ponytojas.couch.img

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import dev.ponytojas.couch.core.BoxBlur
import dev.ponytojas.couch.core.Shade
import dev.ponytojas.couch.gen.Tokens

/**
 * Blurred copies of an art source, each a small bitmap (1/16 of the canvas, about 32 KB), blurred
 * once off the main thread and cached for a few sources: [Entry.dark] (darkened, for the scrolled
 * grid) and [Entry.frost] (light, the banner fallback art and the frosted glass of the dock). They
 * are drawn scaled to the full screen; there is no live blur.
 */
object Backdrop {
    private const val DIVISOR = 16
    private const val ENTRIES = 12
    private const val BLUR_RADIUS = 3
    private const val SAMPLES = 48

    /** Title anchor (safe area corner) as fractions of the picture width. */
    val ANCHOR_X = Tokens.Layout.safeX / Tokens.Layout.maxWidth
    val ANCHOR_Y = Tokens.Layout.safeY / Tokens.Layout.maxWidth

    /** Luminance range (0..1, gamma space) of the blurred art before the scrim. */
    const val LUMA_FLOOR = 0.08f
    const val LUMA_CAP = 0.30f

    /** Luminance range of the light copy: still clearly the art, never a white wash. */
    const val FROST_FLOOR = 0.10f
    const val FROST_CAP = 0.60f
    private const val FROST_CHROMA = 1f

    class Entry(val dark: Bitmap, val frost: Bitmap)

    private val width = (Tokens.Layout.maxWidth / DIVISOR).toInt()
    private val height = width * 9 / 16

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val cache = LruCache<String, Entry>(ENTRIES)
    private val lumas = java.util.concurrent.ConcurrentHashMap<String, Float>()

    fun peek(src: ImageSrc): Entry? = cache.get(src.key)

    suspend fun get(src: ImageSrc): Entry? {
        cache.get(src.key)?.let {
            return it
        }
        val soft = ImageLoader.loadSoft(src, width, height) ?: return null
        return ImageLoader.onWorker {
            val out = blurred(soft, shaded = false)
            soft.recycle()
            cache.put(src.key, out)
            out
        }
    }

    /**
     * Called by the image loader with the soft bitmap it just drew for a tile, so the banner is not
     * decoded a second time (decoding maps the other app's APK, which costs PSS). Runs on the
     * loader's worker thread.
     */
    fun offer(src: ImageSrc, soft: Bitmap, shaded: Boolean = false) {
        lumas[src.key] = meanLuminance(soft)
        if (cache.get(src.key) == null) cache.put(src.key, blurred(soft, shaded))
    }

    /** Perceived brightness 0..1 of an sRGB colour, in the same (gamma) space as [luminance]. */
    fun lumaOf(c: androidx.compose.ui.graphics.Color): Float =
        0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue

    /** Mean luminance 0..1 of a banner measured when it was decoded, or null before that. */
    fun luminance(src: ImageSrc): Float? = lumas[src.key]

    /** Samples the bitmap on a coarse grid; transparent areas count as the tile body colour. */
    private fun meanLuminance(bmp: Bitmap): Float {
        val body = lumaOf(Tokens.Palette.surfaceRaised)
        val stepX = maxOf(1, bmp.width / SAMPLES)
        val stepY = maxOf(1, bmp.height / SAMPLES)
        var sum = 0f
        var n = 0
        for (y in 0 until bmp.height step stepY) {
            for (x in 0 until bmp.width step stepX) {
                val c = bmp.getPixel(x, y)
                val a = (c ushr 24) / 255f
                val l =
                    (0.2126f * (c shr 16 and 0xFF) +
                        0.7152f * (c shr 8 and 0xFF) +
                        0.0722f * (c and 0xFF)) / 255f
                sum += a * l + (1f - a) * body
                n++
            }
        }
        return if (n == 0) body else sum / n
    }

    private fun blurred(soft: Bitmap, shaded: Boolean): Entry {
        val out = createBitmap(width, height)
        val canvas = Canvas(out)
        canvas.drawColor(Tokens.Palette.bg.toArgb())
        canvas.drawBitmap(
            downscaled(soft),
            centerCrop(soft.width, soft.height),
            Rect(0, 0, width, height),
            paint,
        )
        val px = IntArray(width * height)
        out.getPixels(px, 0, width, 0, 0, width, height)
        BoxBlur.apply(px, width, height, BLUR_RADIUS)
        // Light copy first: the banner fallback and the dock glass, art colours kept.
        val light = px.copyOf()
        BoxBlur.compressLuma(light, FROST_FLOOR, FROST_CAP, FROST_CHROMA)
        // The light copy is also the full-bleed banner fallback: it carries the same baked shade.
        if (!shaded) shade(light)
        out.setPixels(light, 0, width, 0, 0, width, height)
        val frost = out.copy(Bitmap.Config.ARGB_8888, false)
        // Dark copy: clamp the luminance range once so bright art never washes out the text over
        // it, then darken with the scrim token (one layer, baked in instead of a per-frame fill).
        BoxBlur.compressLuma(px, LUMA_FLOOR, LUMA_CAP)
        BoxBlur.tint(px, Tokens.Palette.scrim.toArgb(), Tokens.Palette.scrim.alpha)
        out.setPixels(px, 0, width, 0, 0, width, height)
        return Entry(dark = out, frost = frost)
    }

    private fun shade(px: IntArray) {
        val row = IntArray(width)
        val bg = Tokens.Palette.bg.toArgb()
        for (y in 0 until height) {
            System.arraycopy(px, y * width, row, 0, width)
            Shade.row(row, y, width, height, bg, ANCHOR_X, ANCHOR_Y)
            System.arraycopy(row, 0, px, y * width, width)
        }
    }

    /** Halves large sources first so the final shrink does not skip pixels. */
    private fun downscaled(soft: Bitmap): Bitmap {
        var b = soft
        while (b.width >= width * 4 && b.height >= height * 4) {
            val next = b.scale(b.width / 2, b.height / 2)
            if (b !== soft) b.recycle()
            b = next
        }
        return b
    }

    fun trim() = cache.evictAll()

    /** Source rect with the backdrop's aspect, centred. */
    private fun centerCrop(w: Int, h: Int): Rect {
        val wantW = minOf(w, h * width / height)
        val wantH = minOf(h, w * height / width)
        val left = (w - wantW) / 2
        val top = (h - wantH) / 2
        return Rect(left, top, left + wantW, top + wantH)
    }
}
