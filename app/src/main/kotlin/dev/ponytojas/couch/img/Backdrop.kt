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

    private val width = (Tokens.Layout.maxWidth / DIVISOR).toInt()
    private val height = width * 9 / 16

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val cache = LruCache<String, Bitmap>(ENTRIES)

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
        if (cache.get(src.key) == null) cache.put(src.key, blurred(soft))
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
        // Darken with the scrim token (two layers) once, instead of a full-screen fill per frame.
        val a = Tokens.Palette.scrim.alpha
        BoxBlur.tint(px, Tokens.Palette.scrim.toArgb(), 1f - (1f - a) * (1f - a))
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
