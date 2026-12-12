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
 * Blurred copies of an art source, small bitmaps blurred once off the main thread and cached for a
 * few sources, drawn scaled up (there is no live blur): [Entry.dark] (the art blurred and under the
 * scrim token, for the scrolled grid), [Entry.glass] (the art blurred, light, for what shows
 * through the dock and the clock) and, for an app's banner only, [Entry.frost], the full-bleed art
 * of an app with nothing to show: blurred less, brighter and more saturated when the banner is
 * dark, with the legibility shade baked in.
 */
object Backdrop {
    private const val DIVISOR = 16
    private const val FROST_DIVISOR = 8
    private const val ENTRIES = 12
    private const val BLUR_RADIUS = 3
    private const val FROST_RADIUS = 2
    private const val SAMPLES = 48

    /** Title anchor (safe area corner) as fractions of the picture width. */
    val ANCHOR_X = Tokens.Layout.safeX / Tokens.Layout.maxWidth
    val ANCHOR_Y = Tokens.Layout.safeY / Tokens.Layout.maxWidth

    /** Luminance range (0..1, gamma space) of the scrolled-grid copy before the scrim. */
    const val DARK_FLOOR = 0.06f
    const val DARK_CAP = 0.60f
    const val DARK_CHROMA = 1.2f

    /** Luminance range of the glass copy: the art glows through, never a white wash. */
    const val GLASS_FLOOR = 0.08f
    const val GLASS_CAP = 0.55f
    const val GLASS_CHROMA = 1.2f

    /** Banner fallback: light banners keep their colours, dark ones are lifted and saturated. */
    const val FROST_FLOOR = 0.10f
    const val FROST_CAP = 0.60f
    const val DARK_FROST_FLOOR = 0.20f
    const val DARK_FROST_CAP = 0.92f
    const val FROST_CHROMA = 1f
    const val DARK_FROST_CHROMA = 1.8f

    /** Banners with a mean luminance under this count as dark. */
    const val DARK_BANNER = 0.35f

    class Entry(val dark: Bitmap, val glass: Bitmap, val frost: Bitmap?)

    private val width = (Tokens.Layout.maxWidth / DIVISOR).toInt()
    private val height = width * 9 / 16
    private val frostW = (Tokens.Layout.maxWidth / FROST_DIVISOR).toInt()
    private val frostH = frostW * 9 / 16

    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val cache = LruCache<String, Entry>(ENTRIES)
    private val lumas = java.util.concurrent.ConcurrentHashMap<String, Float>()

    fun peek(src: ImageSrc): Entry? = cache.get(src.key)

    suspend fun get(src: ImageSrc): Entry? {
        cache.get(src.key)?.let {
            return it
        }
        val big = src is ImageSrc.App
        val soft =
            ImageLoader.loadSoft(src, if (big) frostW else width, if (big) frostH else height)
                ?: return null
        return ImageLoader.onWorker {
            val mean = meanLuminance(soft)
            lumas[src.key] = mean
            val out = build(soft, big, mean)
            soft.recycle()
            cache.put(src.key, out)
            out
        }
    }

    /**
     * Called by the image loader with the soft bitmap it just drew for a tile or hero, so the art
     * is not decoded a second time (decoding maps the other app's APK, which costs PSS). The bitmap
     * must be unshaded. Runs on the loader's worker thread.
     */
    fun offer(src: ImageSrc, soft: Bitmap) {
        val mean = meanLuminance(soft)
        lumas[src.key] = mean
        if (cache.get(src.key) == null) cache.put(src.key, build(soft, src is ImageSrc.App, mean))
    }

    /** Only the brightness of [soft] (a tile below the dock): no blurred copies. */
    fun measure(src: ImageSrc, soft: Bitmap) {
        lumas[src.key] = meanLuminance(soft)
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

    private fun build(soft: Bitmap, withFrost: Boolean, mean: Float): Entry {
        val dark = softPixels(soft, width, height)
        BoxBlur.apply(dark, width, height, BLUR_RADIUS)
        val glass = dark.copyOf()
        BoxBlur.compressLuma(glass, GLASS_FLOOR, GLASS_CAP, GLASS_CHROMA)
        // Dark copy: clamp the luminance range once so bright art never washes out the text over
        // it, keep (a little more than) its colours, then darken with the scrim token (one layer,
        // baked in instead of a per-frame fill).
        BoxBlur.compressLuma(dark, DARK_FLOOR, DARK_CAP, DARK_CHROMA)
        BoxBlur.tint(dark, Tokens.Palette.scrim.toArgb(), Tokens.Palette.scrim.alpha)
        return Entry(
            dark = bitmapOf(dark, width, height),
            glass = bitmapOf(glass, width, height),
            frost = if (withFrost) frost(soft, mean) else null,
        )
    }

    /** The banner as full-bleed art: less blur, lifted and saturated when dark, shade baked in. */
    private fun frost(soft: Bitmap, mean: Float): Bitmap {
        val px = softPixels(soft, frostW, frostH)
        BoxBlur.apply(px, frostW, frostH, FROST_RADIUS)
        val darkBanner = mean < DARK_BANNER
        if (darkBanner)
            BoxBlur.compressLuma(px, DARK_FROST_FLOOR, DARK_FROST_CAP, DARK_FROST_CHROMA)
        else BoxBlur.compressLuma(px, FROST_FLOOR, FROST_CAP, FROST_CHROMA)
        val row = IntArray(frostW)
        val bg = Tokens.Palette.bg.toArgb()
        for (y in 0 until frostH) {
            System.arraycopy(px, y * frostW, row, 0, frostW)
            Shade.row(row, y, frostW, frostH, bg, ANCHOR_X, ANCHOR_Y)
            System.arraycopy(row, 0, px, y * frostW, frostW)
        }
        return bitmapOf(px, frostW, frostH)
    }

    /** [soft] centre-cropped to the aspect and scaled to w x h, as opaque pixels. */
    private fun softPixels(soft: Bitmap, w: Int, h: Int): IntArray {
        val out = createBitmap(w, h)
        val canvas = Canvas(out)
        canvas.drawColor(Tokens.Palette.bg.toArgb())
        val d = downscaled(soft, w, h)
        canvas.drawBitmap(
            d,
            centerCrop(soft.width, soft.height, w, h).let {
                if (d === soft) it else centerCrop(d.width, d.height, w, h)
            },
            Rect(0, 0, w, h),
            paint,
        )
        if (d !== soft) d.recycle()
        val px = IntArray(w * h)
        out.getPixels(px, 0, w, 0, 0, w, h)
        out.recycle()
        return px
    }

    private fun bitmapOf(px: IntArray, w: Int, h: Int): Bitmap =
        createBitmap(w, h).also { it.setPixels(px, 0, w, 0, 0, w, h) }

    /** Halves large sources first so the final shrink does not skip pixels. */
    private fun downscaled(soft: Bitmap, w: Int, h: Int): Bitmap {
        var b = soft
        while (b.width >= w * 4 && b.height >= h * 4) {
            val next = b.scale(b.width / 2, b.height / 2)
            if (b !== soft) b.recycle()
            b = next
        }
        return b
    }

    fun trim() = cache.evictAll()

    /** Source rect with the target's aspect, centred. */
    private fun centerCrop(sw: Int, sh: Int, w: Int, h: Int): Rect {
        val wantW = minOf(sw, sh * w / h)
        val wantH = minOf(sh, sw * h / w)
        val left = (sw - wantW) / 2
        val top = (sh - wantH) / 2
        return Rect(left, top, left + wantW, top + wantH)
    }
}
