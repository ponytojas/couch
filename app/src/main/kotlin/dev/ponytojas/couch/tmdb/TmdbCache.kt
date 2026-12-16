package dev.ponytojas.couch.tmdb

import dev.ponytojas.couch.tmdb.Json.num
import dev.ponytojas.couch.tmdb.Json.obj
import java.io.File
import java.security.MessageDigest

/** One cached value and when it was stored. */
class Stored(val savedAt: Long, val value: Any?)

/**
 * Disk cache with a time to live: one small JSON file per key. A miss (title not found) is stored
 * like a hit so unmatched titles are not looked up again until the entry expires. [clock] is
 * injectable for tests.
 */
class TmdbCache(
    private val dir: File,
    private val ttlMs: Long = TTL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    fun read(key: String): Stored? {
        val f = file(key)
        if (!f.exists()) return null
        val o = Json.parse(f.readText()).obj()
        val at = o?.get("t").num()
        if (o == null || at == null) {
            f.delete()
            return null
        }
        return Stored(at.toLong(), o["v"])
    }

    fun isFresh(s: Stored, ttl: Long = ttlMs) = clock() - s.savedAt in 0 until ttl

    /** The value when it is still fresh, else null. */
    fun fresh(key: String, ttl: Long = ttlMs): Stored? = read(key)?.takeIf { isFresh(it, ttl) }

    fun write(key: String, value: Any?) {
        try {
            dir.mkdirs() // here, not in the constructor: building the cache stays off the disk
            val f = file(key)
            val tmp = File(f.path + ".tmp")
            tmp.writeText(jsonWrite(mapOf("t" to clock(), "v" to value)))
            if (!tmp.renameTo(f)) tmp.delete()
        } catch (_: java.io.IOException) {
            // A cache that cannot be written is just a cache miss next time.
        }
    }

    /** Deletes entries not written for [maxAgeMs] (the cache would otherwise only ever grow). */
    fun trim(maxAgeMs: Long = KEEP_MS) {
        val cutoff = clock() - maxAgeMs
        dir.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
    }

    fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun file(key: String) =
        File(
            dir,
            MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") {
                "%02x".format(it)
            },
        )

    companion object {
        const val TTL_MS = 12L * 60 * 60 * 1000

        /**
         * One title's art, logo and providers: they hardly change, and they are most of the calls.
         */
        const val DETAILS_TTL_MS = 3L * 24 * 60 * 60 * 1000

        /** Entries older than this are not worth keeping even as an offline fallback. */
        const val KEEP_MS = 30L * 24 * 60 * 60 * 1000
    }
}
