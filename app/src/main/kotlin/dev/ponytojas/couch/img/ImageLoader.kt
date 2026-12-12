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
import dev.ponytojas.couch.gen.Tokens
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.ceil
import kotlin.math.max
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

    /** An app's banner, else its icon on a neutral surface. */
    data class App(val component: ComponentName) : ImageSrc {
        override val key = "app:${component.flattenToShortString()}"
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

    private lateinit var appContext: Context
    private lateinit var diskDir: File
    private val writes = AtomicInteger()

    private val memory =
        object : LruCache<String, Bitmap>(MEMORY_CAP) {
            override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
        }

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

    suspend fun load(src: ImageSrc, w: Int, h: Int): Bitmap? {
        peek(src, w, h)?.let {
            return it
        }
        return withContext(dispatcher) {
            val bmp =
                try {
                    when (src) {
                        is ImageSrc.App -> loadApp(src, w, h)
                        is ImageSrc.Uri -> loadUri(src, w, h)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Throwable) {
                    null
                }
            if (bmp != null) memory.put(memKey(src, w, h), bmp)
            bmp
        }
    }

    /** UI hidden: keep a quarter of the cache; background or worse: drop everything. */
    fun onTrimMemory(level: Int) {
        when {
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND -> {
                memory.evictAll()
                Backdrop.trim()
            }
            level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN ->
                memory.trimToSize(MEMORY_CAP / 4)
        }
    }

    // ---- apps -------------------------------------------------------------------------------

    private fun loadApp(src: ImageSrc.App, w: Int, h: Int): Bitmap {
        val soft = drawApp(src, w, h)
        Backdrop.offer(src, soft)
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
                val c = URL(uri).openConnection() as HttpURLConnection
                try {
                    c.connectTimeout = CONNECT_TIMEOUT_MS
                    c.readTimeout = READ_TIMEOUT_MS
                    if (c.responseCode != HttpURLConnection.HTTP_OK) null
                    else readLimited(c.inputStream)
                } finally {
                    c.disconnect()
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
