package dev.ponytojas.couch.drive

import dev.ponytojas.couch.tmdb.HttpResponse
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DriveTest {
    private class Call(val url: String, val headers: Map<String, String>, val body: String?)

    /** Answers in order of the first route whose key the URL starts with. */
    private class Fake(vararg val routes: Pair<String, HttpResponse?>) : DriveHttp {
        val calls = ArrayList<Call>()

        override fun call(
            url: String,
            headers: Map<String, String>,
            body: ByteArray?,
        ): HttpResponse {
            calls += Call(url, headers, body?.let { String(it) })
            val r = routes.firstOrNull { url.startsWith(it.first) } ?: error("no route $url")
            return r.second ?: throw IOException("offline")
        }
    }

    private val client = DriveClient("id", "s&cret")
    private val token = "${Drive.AUTH}/token" to HttpResponse(200, """{"access_token":"AT"}""")
    private val found = Drive.FILES + "?" to HttpResponse(200, """{"files":[{"id":"F1"}]}""")
    private val nothing = Drive.FILES + "?" to HttpResponse(200, """{"files":[]}""")
    private val code = LinkCode("ABCD-EFGH", "https://www.google.com/device", "DC", 5, 1800)

    private fun <T> done(r: DriveResult<T>) = (r as DriveResult.Done<T>).value

    @Test
    fun theClientIsTwoLines() {
        assertEquals(client, DriveClient.parse(" id \n\ns&cret\n"))
        assertNull(DriveClient.parse("id"))
        assertNull(DriveClient.parse(null))
    }

    @Test
    fun theCodeIsWhatGoogleAnswers() {
        val http =
            Fake(
                "${Drive.AUTH}/device/code" to
                    HttpResponse(
                        200,
                        """{"user_code":"ABCD-EFGH","verification_url":"https://www.google.com/device",
                        "device_code":"DC","interval":5,"expires_in":1800}""",
                    )
            )
        assertEquals(code, Drive(http, client).requestCode())
        assertTrue(http.calls.single().body!!.contains("drive.file"))
        assertNull(Drive(Fake(Drive.AUTH to null), client).requestCode())
        assertNull(Drive(Fake(Drive.AUTH to HttpResponse(401, "{}")), client).requestCode())
    }

    @Test
    fun pollingWaitsSlowsDownFailsOrLinks() {
        fun poll(status: Int, body: String) =
            Drive(Fake("${Drive.AUTH}/token" to HttpResponse(status, body)), client).poll(code)
        assertEquals(LinkAnswer.Pending, poll(428, """{"error":"authorization_pending"}"""))
        assertEquals(LinkAnswer.SlowDown, poll(403, """{"error":"slow_down"}"""))
        assertEquals(LinkAnswer.Failed, poll(403, """{"error":"access_denied"}"""))
        assertEquals(LinkAnswer.Pending, poll(503, "busy"))
        val linked = poll(200, """{"access_token":"a","refresh_token":"RT"}""")
        assertEquals("RT", (linked as LinkAnswer.Linked).refreshToken)
        assertEquals(LinkAnswer.Pending, Drive(Fake(Drive.AUTH to null), client).poll(code))
    }

    @Test
    fun theFirstBackupCreatesTheFileAndLaterOnesReplaceIt() {
        val first = Fake(token, nothing, Drive.UPLOAD to HttpResponse(200, "{}"))
        done(Drive(first, client).write("RT", "order=a\n"))
        val create = first.calls.last()
        assertTrue(create.url.endsWith("uploadType=multipart"))
        assertTrue(create.body!!.contains(Drive.NAME) && create.body.contains("order=a"))
        assertTrue(first.calls.first().body!!.contains("client_secret=s%26cret"))

        val later = Fake(token, found, Drive.UPLOAD to HttpResponse(200, "{}"))
        done(Drive(later, client).write("RT", "order=b\n"))
        val replace = later.calls.last()
        assertTrue(replace.url.contains("/F1?"))
        assertEquals("PATCH", replace.headers["X-HTTP-Method-Override"])
        assertEquals("Bearer AT", replace.headers["Authorization"])
        assertEquals("order=b\n", replace.body)
    }

    @Test
    fun readingGivesTheTextOrNothing() {
        val http = Fake(token, found, "${Drive.FILES}/F1" to HttpResponse(200, "order=a\n"))
        assertEquals("order=a\n", done(Drive(http, client).read("RT")))
        assertNull(done(Drive(Fake(token, nothing), client).read("RT")))
    }

    @Test
    fun aWithdrawnPermissionIsToldApartFromNoNetwork() {
        val gone = HttpResponse(400, """{"error":"invalid_grant"}""")
        val auth = "${Drive.AUTH}/token"
        assertEquals(DriveResult.Unlinked, Drive(Fake(auth to gone), client).write("RT", "x"))
        assertEquals(DriveResult.Unreachable, Drive(Fake(auth to null), client).write("RT", "x"))
        val half = Fake(token, Drive.FILES + "?" to null)
        // A search that failed must not look like "no file yet": that would make a second one.
        assertEquals(DriveResult.Unreachable, Drive(half, client).write("RT", "x"))
        assertEquals(2, half.calls.size)
    }
}
