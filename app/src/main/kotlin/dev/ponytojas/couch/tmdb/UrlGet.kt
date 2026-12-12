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
            val body = c.inputStream.use { it.readBytes() }
            if (body.size > MAX_BODY) return HttpResponse(code, "")
            return HttpResponse(code, String(body, Charsets.UTF_8))
        } finally {
            c.disconnect()
        }
    }
}
