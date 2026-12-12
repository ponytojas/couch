package dev.ponytojas.couch.tmdb

import java.net.HttpURLConnection
import java.net.URL

/**
 * The real [HttpGet]: HttpURLConnection, short timeouts, bodies capped at 2 MB. Never logs the URL.
 * A body read to its end is closed, not disconnected, so the TLS connection goes back to the pool
 * and the next call to the same host skips the handshake; only an abandoned body disconnects.
 */
object UrlGet : HttpGet {
    private const val CONNECT_MS = 5_000
    private const val READ_MS = 10_000
    private const val MAX_BODY = 2 * 1024 * 1024
    private const val MAX_ERROR_BODY = 64 * 1024
    private const val BUFFER = 8 * 1024

    override fun get(url: String, bearer: String?): HttpResponse {
        val c = URL(url).openConnection() as HttpURLConnection
        var reusable = false
        try {
            c.connectTimeout = CONNECT_MS
            c.readTimeout = READ_MS
            c.setRequestProperty("Accept", "application/json")
            if (bearer != null) c.setRequestProperty("Authorization", "Bearer $bearer")
            val code = c.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                reusable = drain(c.errorStream)
                return HttpResponse(code, "")
            }
            val out = java.io.ByteArrayOutputStream()
            c.inputStream.use { input ->
                val buf = ByteArray(BUFFER)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BODY) return HttpResponse(code, "") // never read it all
                }
            }
            reusable = true
            return HttpResponse(code, out.toString(Charsets.UTF_8.name()))
        } finally {
            if (!reusable) c.disconnect()
        }
    }

    /** Reads a (small) error body to its end so the connection can be reused. */
    private fun drain(input: java.io.InputStream?): Boolean {
        input ?: return true
        return try {
            input.use {
                val buf = ByteArray(BUFFER)
                var total = 0
                while (true) {
                    val n = it.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_ERROR_BODY) return false
                }
            }
            true
        } catch (_: java.io.IOException) {
            false
        }
    }
}
