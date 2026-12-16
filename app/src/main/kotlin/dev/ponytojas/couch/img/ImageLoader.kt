package dev.ponytojas.couch.img

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Process
import android.util.LruCache
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.core.net.toUri
import dev.ponytojas.couch.core.CacheFile
import dev.ponytojas.couch.core.DiskTrim
import dev.ponytojas.couch.core.Shade
import dev.ponytojas.couch.gen.Tokens
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.math.max
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

sealed interface ImageSrc {
    val key: String

    /** https, content or android.resource URI. */
    data class Uri(val uri: String) : ImageSrc {
        override val key = uri
    }

    /**
     * An app's banner, else its icon on a neutral surface. [version] (the APK's) is part of the
     * key, so an updated app's new banner is not served from the caches.
     */
    data class App(val component: ComponentName, val version: String = "") : ImageSrc {
        override val key = "app:${component.flattenToShortString()}@$version"
    }
}

/**
 * Minimal image loader. Decodes at the requested pixel size (ImageDecoder + HARDWARE allocator on
 * API 28+, BitmapFactory + inSampleSize below), keeps a byte-capped memory LruCache and a disk
 * cache of already-downscaled images. Callers cancel by cancelling their coroutine.
 */
object ImageLoader {
    private const val MEMORY_CAP = 16 * 1024 * 1024
    private const val DISK_CAP = 40L * 1024 * 1024
    private const val MAX_DOWNLOAD = 12 * 1024 * 1024
    private const val CONNECT_TIMEOUT_MS = 5_000
    private const val READ_TIMEOUT_MS = 10_000
    private const val TRIM_EVERY = 16

    /** Full-bleed art: decoded at 1280x720 RGB_565 and scaled up on screen. */
    private const val HERO_W = 1280
    private const val HERO_H = 720
    private const val HERO_ENTRIES = 2

    private const val LUMA_STEP = 8

    /** TMDB art is text-free: it gets the left-side shade instead of the title ellipse. */
    private const val TMDB_IMAGES = "https://image.tmdb.org/"

    private lateinit var appContext: Context
    private lateinit var diskDir: File
    private val writes = AtomicInteger()

    private val memory =
        object : LruCache<String, Bitmap>(MEMORY_CAP) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }

    /** At most two full-bleed bitmaps stay alive (the crossfade pair). */
    private val heroes = LruCache<String, Bitmap>(HERO_ENTRIES)

    private val dispatcher =
        Executors.newFixedThreadPool(3) { r ->
                Thread(
                        {
                            // Decoding and blurring must never compete with the UI and render
                            // threads.
                            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
                            r.run()
                        },
                        "couch-img",
                    )
                    .apply { isDaemon = true }
            }
            .asCoroutineDispatcher()

    fun init(context: Context) {
        appContext = context.applicationContext
        diskDir = File(appContext.cacheDir, "img").also { it.mkdirs() }
        Thread({ trimDisk() }, "couch-img-trim").apply { isDaemon = true }.start()
    }

    private fun memKey(src: ImageSrc, w: Int, h: Int) = "${src.key}@${w}x$h"

    fun peek(src: ImageSrc, w: Int, h: Int): Bitmap? = memory.get(memKey(src, w, h))

    /** Loads under way, by memory key: a second caller waits for the first instead of decoding. */
    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()

    /**
     * [src] at [w] x [h]. [backdrop]: an app banner also prepares its blurred copies (only the dock
     * row needs them; other tiles only measure their brightness).
     */
    suspend fun load(src: ImageSrc, w: Int, h: Int, backdrop: Boolean = true): Bitmap? {
        peek(src, w, h)?.let {
            return it
        }
        val key = memKey(src, w, h)
        while (true) {
            val mine = CompletableDeferred<Bitmap?>()
            val running = inFlight.putIfAbsent(key, mine)
            if (running != null) {
                try {
                    return running.await()
                } catch (e: kotlinx.coroutines.CancellationException) {
                    // The first caller was cancelled, not this one: load it here.
                    currentCoroutineContext().ensureActive()
                    continue
                }
            }
            try {
                val bmp =
                    withContext(dispatcher) {
                        try {
                            when (src) {
                                is ImageSrc.App -> loadApp(src, w, h, backdrop)
                                is ImageSrc.Uri -> loadUri(src, w, h)
                            }
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (_: Throwable) {
                            null
                        }
                    }
                if (bmp != null) memory.put(key, bmp)
                mine.complete(bmp)
                return bmp
            } catch (e: Throwable) {
                mine.completeExceptionally(e)
                throw e
            } finally {
                inFlight.remove(key, mine)
            }
        }
    }

    fun peekHero(src: ImageSrc.Uri): Bitmap? = heroes.get(src.key)

    /**
     * Full-bleed art for [src]: centre-cropped to 16:9, 1280x720 RGB_565 (about 1.8 MB), cached on
     * disk as already-cropped WebP. Also feeds the blurred copies, so the art is fetched once.
     */
    suspend fun loadHero(src: ImageSrc.Uri): Bitmap? {
        peekHero(src)?.let {
            return it
        }
        return withContext(dispatcher) {
            try {
                val file = File(diskDir, hash("hero3:" + memKey(src, HERO_W, HERO_H)))
                var soft: Bitmap? = null
                if (file.exists()) {
                    soft = BitmapFactory.decodeFile(file.path, heroOptions(1))
                    if (soft != null) file.setLastModified(System.currentTimeMillis())
                    else file.delete()
                }
                if (soft == null) {
                    val bytes = fetch(src.uri) ?: return@withContext null
                    currentCoroutineContext().ensureActive()
                    soft = decodeHero(bytes) ?: return@withContext null
                    writeDisk(file, soft)
                }
                // The disk copy is unshaded: the blurred copies come from the plain art, the
                // legibility shade is baked in afterwards, only into the bitmap that is drawn.
                Backdrop.offer(src, soft)
                shadeHero(soft, side = src.uri.startsWith(TMDB_IMAGES))
                val out = toHardware(soft)
                heroes.put(src.key, out)
                out
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }
    }

    /**
     * Puts [src]'s hero art on disk without keeping it in memory (a card's neighbour: the next key
     * press then decodes a small file instead of downloading). No-op when already there.
     */
    suspend fun prefetchHero(src: ImageSrc.Uri) {
        if (peekHero(src) != null) return
        withContext(dispatcher) {
            try {
                val file = File(diskDir, hash("hero3:" + memKey(src, HERO_W, HERO_H)))
                if (file.exists()) return@withContext
                val bytes = fetch(src.uri) ?: return@withContext
                currentCoroutineContext().ensureActive()
                val soft = decodeHero(bytes) ?: return@withContext
                writeDisk(file, soft)
                soft.recycle()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {}
        }
    }

    /** Puts [src] at card size on disk without keeping it in memory; no-op when already there. */
    suspend fun prefetch(src: ImageSrc.Uri, w: Int, h: Int) {
        if (peek(src, w, h) != null) return
        withContext(dispatcher) {
            try {
                if (File(diskDir, hash(memKey(src, w, h))).exists()) return@withContext
                loadUriSoft(src, w, h)?.recycle()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {}
        }
    }

    /** Bakes the legibility gradients into the art, row by row (see [Shade]). */
    private fun shadeHero(bmp: Bitmap, side: Boolean) {
        val row = IntArray(HERO_W)
        val bg = Tokens.Palette.bg.toArgb()
        val boost = if (side) Shade.boost(titleLuma(bmp, row)) else 0f
        for (y in 0 until HERO_H) {
            bmp.getPixels(row, 0, HERO_W, 0, y, HERO_W, 1)
            Shade.row(
                row,
                y,
                HERO_W,
                HERO_H,
                bg,
                Backdrop.ANCHOR_X,
                Backdrop.ANCHOR_Y,
                side,
                boost,
            )
            bmp.setPixels(row, 0, HERO_W, 0, y, HERO_W, 1)
        }
    }

    /** Mean brightness where the title goes, from one pixel in [LUMA_STEP] each way. */
    private fun titleLuma(bmp: Bitmap, row: IntArray): Float {
        val w = (HERO_W * Shade.BLOCK_W).toInt()
        var sum = 0f
        var n = 0
        for (y in 0 until (HERO_H * Shade.BLOCK_H).toInt() step LUMA_STEP) {
            bmp.getPixels(row, 0, HERO_W, 0, y, w, 1)
            for (x in 0 until w step LUMA_STEP) {
                sum += Shade.luma(row[x])
                n++
            }
        }
        return sum / n
    }

    private fun heroOptions(sample: Int) =
        BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
            inMutable = true
        }

    private fun decodeHero(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (
            bounds.outWidth / (sample * 2) >= HERO_W && bounds.outHeight / (sample * 2) >= HERO_H
        ) sample *= 2
        val raw =
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, heroOptions(sample)) ?: return null
        val out = createBitmap(HERO_W, HERO_H, Bitmap.Config.RGB_565)
        // Centre crop to 16:9.
        val wantW = minOf(raw.width, raw.height * HERO_W / HERO_H)
        val wantH = minOf(raw.height, raw.width * HERO_H / HERO_W)
        val left = (raw.width - wantW) / 2
        val top = (raw.height - wantH) / 2
        Canvas(out)
            .drawBitmap(
                raw,
                android.graphics.Rect(left, top, left + wantW, top + wantH),
                android.graphics.Rect(0, 0, HERO_W, HERO_H),
                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG),
            )
        raw.recycle()
        return out
    }

    /** UI hidden: keep a quarter of the cache; background or worse: drop everything. */
    fun onTrimMemory(level: Int) {
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                memory.evictAll()
                heroes.evictAll()
                Backdrop.trim()
            }
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ->
                memory.trimToSize(MEMORY_CAP / 4)
        }
    }

    // ---- apps -------------------------------------------------------------------------------

    private fun loadApp(src: ImageSrc.App, w: Int, h: Int, backdrop: Boolean): Bitmap {
        val soft = drawApp(src, w, h)
        if (backdrop) Backdrop.offer(src, soft) else Backdrop.measure(src, soft)
        return toHardware(soft)
    }

    private fun drawApp(src: ImageSrc.App, w: Int, h: Int): Bitmap {
        val pm = appContext.packageManager
        val info = pm.getActivityInfo(src.component, 0)
        val banner = info.loadBanner(pm)
        val soft = createBitmap(w, h)
        val canvas = Canvas(soft)
        if (banner != null) {
            banner.setBounds(0, 0, w, h)
            banner.draw(canvas)
        } else {
            canvas.drawColor(Tokens.Palette.surface.toArgb())
            val icon: Drawable = info.loadIcon(pm)
            val side = (h * ICON_FRACTION).toInt()
            val left = (w - side) / 2
            val top = (h - side) / 2
            icon.setBounds(left, top, left + side, top + side)
            icon.draw(canvas)
        }
        return soft
    }

    /** Runs [block] on the image worker threads (no extra thread pool for pixel work). */
    suspend fun <T> onWorker(block: () -> T): T = withContext(dispatcher) { block() }

    /**
     * Software (CPU-readable) bitmap for pixel work such as the backdrop blur. Not kept in the
     * memory cache; the disk cache is shared with [load].
     */
    suspend fun loadSoft(src: ImageSrc, w: Int, h: Int): Bitmap? =
        withContext(dispatcher) {
            try {
                when (src) {
                    is ImageSrc.App -> drawApp(src, w, h)
                    is ImageSrc.Uri -> loadUriSoft(src, w, h)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }

    private suspend fun loadUriSoft(src: ImageSrc.Uri, w: Int, h: Int): Bitmap? {
        val file = File(diskDir, hash(memKey(src, w, h)))
        if (file.exists()) {
            BitmapFactory.decodeFile(file.path)?.let {
                file.setLastModified(System.currentTimeMillis())
                return it
            }
            file.delete()
        }
        val bytes = fetch(src.uri) ?: return null
        currentCoroutineContext().ensureActive()
        val soft = decodeScaled(bytes, w, h) ?: return null
        writeDisk(file, soft)
        return soft
    }

    private const val ICON_FRACTION = 0.6f

    // ---- uris -------------------------------------------------------------------------------

    private suspend fun loadUri(src: ImageSrc.Uri, w: Int, h: Int): Bitmap? {
        val file = File(diskDir, hash(memKey(src, w, h)))
        if (file.exists()) {
            decodeFile(file)?.let {
                file.setLastModified(System.currentTimeMillis())
                return it
            }
            file.delete()
        }
        val bytes = fetch(src.uri) ?: return null
        currentCoroutineContext().ensureActive()
        val soft = decodeScaled(bytes, w, h) ?: return null
        currentCoroutineContext().ensureActive()
        writeDisk(file, soft)
        return toHardware(soft)
    }

    private fun fetch(uri: String): ByteArray? {
        val parsed = uri.toUri()
        return when (parsed.scheme?.lowercase()) {
            "https" -> {
                // Closed, not disconnected, after a full read: the connection is reused (no new
                // TLS handshake per image).
                val c = URL(uri).openConnection() as HttpURLConnection
                var bytes: ByteArray? = null
                try {
                    c.connectTimeout = CONNECT_TIMEOUT_MS
                    c.readTimeout = READ_TIMEOUT_MS
                    if (c.responseCode == HttpURLConnection.HTTP_OK) {
                        bytes = c.inputStream.use { readLimited(it) }
                    }
                    bytes
                } finally {
                    if (bytes == null) c.disconnect()
                }
            }
            "content",
            "android.resource" ->
                appContext.contentResolver.openInputStream(parsed)?.use { readLimited(it) }
            else -> null
        }
    }

    private fun readLimited(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > MAX_DOWNLOAD) return null
        }
        return out.toByteArray()
    }

    /** Software bitmap covering w x h (never upscaled). */
    private fun decodeScaled(bytes: ByteArray, w: Int, h: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(ByteBuffer.wrap(bytes))
            return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale =
                    minOf(1f, max(w.toFloat() / info.size.width, h.toFloat() / info.size.height))
                decoder.setTargetSize(
                    ceil(info.size.width * scale).toInt().coerceAtLeast(1),
                    ceil(info.size.height * scale).toInt().coerceAtLeast(1),
                )
            }
        }
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        var sample = 1
        while (opts.outWidth / (sample * 2) >= w && opts.outHeight / (sample * 2) >= h) sample *= 2
        val real = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, real)
    }

    private fun decodeFile(file: File): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
            }
        }
        return BitmapFactory.decodeFile(file.path)
    }

    private fun toHardware(soft: Bitmap): Bitmap {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return soft
        val hw = soft.copy(Bitmap.Config.HARDWARE, false)
        return if (hw != null) {
            soft.recycle()
            hw
        } else soft
    }

    // ---- disk -------------------------------------------------------------------------------

    @Suppress("DEPRECATION")
    private fun writeDisk(file: File, bmp: Bitmap) {
        val format =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY
            else Bitmap.CompressFormat.WEBP
        val tmp = File(file.path + ".tmp")
        try {
            tmp.outputStream().use { bmp.compress(format, DISK_QUALITY, it) }
            if (!tmp.renameTo(file)) tmp.delete()
        } catch (_: Throwable) {
            tmp.delete()
        }
        if (writes.incrementAndGet() % TRIM_EVERY == 0) trimDisk()
    }

    private const val DISK_QUALITY = 85

    private fun trimDisk() {
        val files = diskDir.listFiles()?.filter { it.isFile } ?: return
        val plan =
            DiskTrim.plan(
                files.map { CacheFile(it.name, it.length(), it.lastModified()) },
                DISK_CAP,
            )
        plan.forEach { File(diskDir, it).delete() }
    }

    private fun hash(s: String): String =
        MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") {
            "%02x".format(it)
        }
}
