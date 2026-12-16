package dev.ponytojas.couch.drive

import dev.ponytojas.couch.tmdb.HttpResponse
import dev.ponytojas.couch.tmdb.Json
import dev.ponytojas.couch.tmdb.Json.arr
import dev.ponytojas.couch.tmdb.Json.int
import dev.ponytojas.couch.tmdb.Json.obj
import dev.ponytojas.couch.tmdb.Json.str
import dev.ponytojas.couch.tmdb.jsonWrite
import java.io.IOException
import java.net.URLEncoder

/** One call; [body] null = GET. Error answers keep their body. Throws [IOException] offline. */
fun interface DriveHttp {
    fun call(url: String, headers: Map<String, String>, body: ByteArray?): HttpResponse
}

/** The user's own OAuth client ("TVs and limited input devices"), from `set-drive-client.sh`. */
data class DriveClient(val id: String, val secret: String) {
    companion object {
        /** Two lines: the id, the secret. */
        fun parse(text: String?): DriveClient? {
            val lines = text.orEmpty().lines().map { it.trim() }.filter { it.isNotEmpty() }
            return if (lines.size == 2) DriveClient(lines[0], lines[1]) else null
        }
    }
}

/** What the user types at [url]; [deviceCode] is couch's half. Times in seconds. */
data class LinkCode(
    val userCode: String,
    val url: String,
    val deviceCode: String,
    val interval: Int,
    val expiresIn: Int,
)

sealed interface LinkAnswer {
    data object Pending : LinkAnswer

    /** Asking too often: wait longer between calls. */
    data object SlowDown : LinkAnswer

    /** Refused, expired or a wrong client: start again. */
    data object Failed : LinkAnswer

    class Linked(val refreshToken: String) : LinkAnswer
}

sealed interface DriveResult<out T> {
    class Done<T>(val value: T) : DriveResult<T>

    /** No network or Google busy: try later. */
    data object Unreachable : DriveResult<Nothing>

    /** The permission was withdrawn or has expired: link again. */
    data object Unlinked : DriveResult<Nothing>

    data object Failed : DriveResult<Nothing>
}

/**
 * One text file in the user's Google Drive. The scope is `drive.file`: couch can only see the file
 * it made itself. Blocking; tokens are never logged.
 */
class Drive(private val http: DriveHttp, private val client: DriveClient) {
    fun requestCode(): LinkCode? {
        val r = attempt { form("$AUTH/device/code", "client_id" to client.id, "scope" to SCOPE) }
        val o = r?.takeIf { it.code == OK }?.let { Json.parse(it.body).obj() } ?: return null
        return LinkCode(
            o["user_code"].str() ?: return null,
            (o["verification_url"] ?: o["verification_uri"]).str() ?: return null,
            o["device_code"].str() ?: return null,
            o["interval"].int() ?: DEFAULT_INTERVAL,
            o["expires_in"].int() ?: return null,
        )
    }

    fun poll(code: LinkCode): LinkAnswer {
        val r =
            attempt {
                form(
                    "$AUTH/token",
                    "client_id" to client.id,
                    "client_secret" to client.secret,
                    "device_code" to code.deviceCode,
                    "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                )
            } ?: return LinkAnswer.Pending // the Wi-Fi may come back before the code expires
        val o = Json.parse(r.body).obj()
        o?.get("refresh_token").str()?.let { if (r.code == OK) return LinkAnswer.Linked(it) }
        return when (o?.get("error").str()) {
            "authorization_pending" -> LinkAnswer.Pending
            "slow_down" -> LinkAnswer.SlowDown
            else -> if (r.code >= SERVER_ERROR) LinkAnswer.Pending else LinkAnswer.Failed
        }
    }

    /** The backup's text, or null inside Done when there is none yet. */
    fun read(refreshToken: String): DriveResult<String?> =
        signedIn(refreshToken) { token ->
            when (val found = find(token)) {
                is DriveResult.Done ->
                    if (found.value == null) DriveResult.Done(null)
                    else answer(get("$FILES/${found.value}?alt=media", token)) { it }
                is DriveResult.Failed -> found
                is DriveResult.Unlinked -> found
                is DriveResult.Unreachable -> found
            }
        }

    /** Creates or replaces the backup; Drive itself keeps the earlier versions for a while. */
    fun write(refreshToken: String, text: String): DriveResult<Unit> =
        signedIn(refreshToken) { token ->
            when (val found = find(token)) {
                is DriveResult.Done -> answer(upload(found.value, text, token)) {}
                is DriveResult.Failed -> found
                is DriveResult.Unlinked -> found
                is DriveResult.Unreachable -> found
            }
        }

    private fun find(token: String): DriveResult<String?> {
        val q = encode("name='$NAME' and trashed=false")
        return answer(get("$FILES?q=$q&orderBy=modifiedTime%20desc&fields=files(id)", token)) {
            Json.parse(it).obj()?.get("files").arr().firstOrNull().obj()?.get("id").str()
        }
    }

    private fun upload(id: String?, text: String, token: String): HttpResponse? {
        val auth = "Authorization" to "Bearer $token"
        if (id != null)
            return attempt {
                http.call(
                    "$UPLOAD/$id?uploadType=media",
                    // HttpURLConnection knows no PATCH; Google takes it this way.
                    mapOf(auth, "X-HTTP-Method-Override" to "PATCH", "Content-Type" to TEXT),
                    text.toByteArray(),
                )
            }
        val meta = jsonWrite(mapOf("name" to NAME, "mimeType" to "text/plain"))
        val body =
            "--$BOUNDARY\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n" +
                "--$BOUNDARY\r\nContent-Type: $TEXT\r\n\r\n$text\r\n--$BOUNDARY--\r\n"
        return attempt {
            http.call(
                "$UPLOAD?uploadType=multipart",
                mapOf(auth, "Content-Type" to "multipart/related; boundary=$BOUNDARY"),
                body.toByteArray(),
            )
        }
    }

    private fun <T> signedIn(
        refreshToken: String,
        block: (String) -> DriveResult<T>,
    ): DriveResult<T> {
        val r =
            attempt {
                form(
                    "$AUTH/token",
                    "client_id" to client.id,
                    "client_secret" to client.secret,
                    "refresh_token" to refreshToken,
                    "grant_type" to "refresh_token",
                )
            } ?: return DriveResult.Unreachable
        val o = Json.parse(r.body).obj()
        val token = o?.get("access_token").str()
        return when {
            r.code == OK && token != null -> block(token)
            r.code >= SERVER_ERROR || r.code == TOO_MANY -> DriveResult.Unreachable
            o?.get("error").str() == "invalid_grant" -> DriveResult.Unlinked
            else -> DriveResult.Failed
        }
    }

    private fun <T> answer(r: HttpResponse?, value: (String) -> T): DriveResult<T> =
        when {
            r == null || r.code >= SERVER_ERROR || r.code == TOO_MANY -> DriveResult.Unreachable
            r.code == OK -> DriveResult.Done(value(r.body))
            else -> DriveResult.Failed
        }

    private fun get(url: String, token: String) = attempt {
        http.call(url, mapOf("Authorization" to "Bearer $token"), null)
    }

    private fun form(url: String, vararg fields: Pair<String, String>) =
        http.call(
            url,
            mapOf("Content-Type" to "application/x-www-form-urlencoded"),
            fields.joinToString("&") { (k, v) -> "$k=${encode(v)}" }.toByteArray(),
        )

    private fun attempt(call: () -> HttpResponse): HttpResponse? =
        try {
            call()
        } catch (_: IOException) {
            null
        }

    private fun encode(s: String) = URLEncoder.encode(s, "UTF-8")

    companion object {
        const val NAME = "couch-backup.txt"
        const val SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val AUTH = "https://oauth2.googleapis.com"
        const val FILES = "https://www.googleapis.com/drive/v3/files"
        const val UPLOAD = "https://www.googleapis.com/upload/drive/v3/files"
        private const val TEXT = "text/plain; charset=UTF-8"
        private const val BOUNDARY = "couch-7f3a9c51e2"
        private const val DEFAULT_INTERVAL = 5
        private const val OK = 200
        private const val TOO_MANY = 429
        private const val SERVER_ERROR = 500
    }
}

/** The real [DriveHttp]; short timeouts, answers capped at 4 MB, never logs. */
object DriveUrl : DriveHttp {
    private const val CONNECT_MS = 5_000
    private const val READ_MS = 20_000
    private const val MAX_BODY = 4 * 1024 * 1024
    private const val BUFFER = 8 * 1024

    override fun call(url: String, headers: Map<String, String>, body: ByteArray?): HttpResponse {
        val c = java.net.URL(url).openConnection() as java.net.HttpURLConnection
        try {
            c.connectTimeout = CONNECT_MS
            c.readTimeout = READ_MS
            // Never carry the token to another host.
            c.instanceFollowRedirects = false
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.requestMethod = "POST"
                c.doOutput = true
                c.setFixedLengthStreamingMode(body.size)
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            val input = (if (code < 400) c.inputStream else c.errorStream)
            val out = java.io.ByteArrayOutputStream()
            input?.use {
                val buf = ByteArray(BUFFER)
                while (true) {
                    val n = it.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > MAX_BODY) throw IOException("answer too long")
                }
            }
            return HttpResponse(code, out.toString(Charsets.UTF_8.name()))
        } finally {
            c.disconnect()
        }
    }
}
