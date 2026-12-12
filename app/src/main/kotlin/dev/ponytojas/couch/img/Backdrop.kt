package dev.ponytojas.couch.img

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.util.LruCache
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import dev.ponytojas.couch.core.BoxBlur
import dev.ponytojas.couch.gen.Tokens

/**
 * The glass backdrop: art of the focused app as one small pre-blurred bitmap (1/16 of the canvas,
 * about 32 KB), blurred once off the main thread and cached for a few apps. It is drawn scaled to
 * the full screen; there is no live blur.
 */
object Backdrop {
    private const val DIVISOR = 16
    private const val ENTRIES = 12
    private const val BLUR_RADIUS = 3
    private const val SAMPLES = 48

    /** Luminance range (0..1, gamma space) of the blurred art before the scrim. */
    const val LUMA_FLOOR = 0.08f
    const val LUMA_CAP = 0.30f

    private val width = (Tokens.Layout.maxWidth / DIVISOR).toInt()
    private val height = width * 9 / 16

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val cache = LruCache<String, Bitmap>(ENTRIES)
    private val lumas = java.util.concurrent.ConcurrentHashMap<String, Float>()

    fun peek(src: ImageSrc): Bitmap? = cache.get(src.key)

    suspend fun get(src: ImageSrc): Bitmap? {
        cache.get(src.key)?.let {
            return it
        }
        val soft = ImageLoader.loadSoft(src, width, height) ?: return null
        return ImageLoader.onWorker {
            val out = blurred(soft)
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
    fun offer(src: ImageSrc, soft: Bitmap) {
        lumas[src.key] = meanLuminance(soft)
        if (cache.get(src.key) == null) cache.put(src.key, blurred(soft))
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

    private fun blurred(soft: Bitmap): Bitmap {
        val out = createBitmap(width, height)
        val canvas = Canvas(out)
        canvas.drawColor(Tokens.Palette.bg.toArgb())
        canvas.drawBitmap(
            soft,
            centerCrop(soft.width, soft.height),
            Rect(0, 0, width, height),
            paint,
        )
        val px = IntArray(width * height)
        out.getPixels(px, 0, width, 0, 0, width, height)
        BoxBlur.apply(px, width, height, BLUR_RADIUS)
        // Clamp the luminance range once: bright art never washes out the text over it and dark
        // parts of it never become a hard stripe.
        BoxBlur.compressLuma(px, LUMA_FLOOR, LUMA_CAP)
        // Darken with the scrim token (one layer: the art stays clearly visible, text over it still
        // reads AA) once, instead of a full-screen fill per frame.
        BoxBlur.tint(px, Tokens.Palette.scrim.toArgb(), Tokens.Palette.scrim.alpha)
        out.setPixels(px, 0, width, 0, 0, width, height)
        return out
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
