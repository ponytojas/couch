package dev.ponytojas.couch.tmdb

import java.net.HttpURLConnection
import java.net.URL

/**
 * The real [HttpGet]: HttpURLConnection, short timeouts, bodies capped at 2 MB. Never logs the URL.
 */
object UrlGet : HttpGet {
    private const val CONNECT_MS = 5_000
    private const val READ_MS = 10_000
    private const val MAX_BODY = 2 * 1024 * 1024

    override fun get(url: String, bearer: String?): HttpResponse {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = CONNECT_MS
            c.readTimeout = READ_MS
            c.setRequestProperty("Accept", "application/json")
            if (bearer != null) c.setRequestProperty("Authorization", "Bearer $bearer")
            val code = c.responseCode
            if (code != HttpURLConnection.HTTP_OK) return HttpResponse(code, "")
            val out = java.io.ByteArrayOutputStream()
            c.inputStream.use { input ->
                val buf = ByteArray(8 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BODY) return HttpResponse(code, "") // never read it all
                }
            }
            return HttpResponse(code, out.toString(Charsets.UTF_8.name()))
        } finally {
            c.disconnect()
        }
    }
}
