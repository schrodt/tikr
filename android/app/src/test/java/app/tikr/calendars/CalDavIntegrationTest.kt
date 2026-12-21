package app.tikr.calendars

import androidx.test.core.app.ApplicationProvider
import app.tikr.nextcloud.ImportCalendar
import app.tikr.nextcloud.NextcloudException
import app.tikr.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

/**
 * Gegen einen echten CalDAV-Server (Radicale), z. B.:
 * `RADICALE_URL=http://127.0.0.1:5232 RADICALE_USER=anna RADICALE_PASSWORD=geheim`.
 * Ohne `RADICALE_URL` wird der Test übersprungen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class CalDavIntegrationTest {
    private val url = System.getenv("RADICALE_URL").orEmpty()
    private val user = System.getenv("RADICALE_USER") ?: "anna"
    private val password = System.getenv("RADICALE_PASSWORD") ?: "geheim"
    private val http = OkHttpClient()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val slug = "tikr-test-" + UUID.randomUUID().toString().take(8)
    private val calUrl get() = "${url.trimEnd('/')}/$user/$slug/"

    private fun call(method: String, target: String, body: String?, type: String = "application/xml") =
        http.newCall(
            Request.Builder().url(target).header("Authorization", Credentials.basic(user, password))
                .method(method, body?.toRequestBody(type.toMediaType())).build(),
        ).execute().use { it.code }

    private fun ics(uid: String, title: String, start: Long, end: Long): String {
        val f = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC)
        return listOf(
            "BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//tikr//test//DE", "BEGIN:VEVENT", "UID:$uid",
            "DTSTAMP:${f.format(Instant.now())}", "DTSTART:${f.format(Instant.ofEpochMilli(start))}",
            "DTEND:${f.format(Instant.ofEpochMilli(end))}", "SUMMARY:$title", "END:VEVENT", "END:VCALENDAR",
        ).joinToString("\r\n")
    }

    @Before fun setUp() {
        assumeTrue("RADICALE_URL nicht gesetzt", url.isNotBlank())
        val mk = """<?xml version="1.0"?><c:mkcalendar xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
            <d:set><d:prop><d:displayname>Projekte</d:displayname></d:prop></d:set></c:mkcalendar>"""
        assertTrue(call("MKCALENDAR", calUrl, mk) in 200..299)
        val now = System.currentTimeMillis()
        assertTrue(call("PUT", calUrl + "a.ics", ics("a@test", "Workshop Meier", now - 3 * 3_600_000, now - 2 * 3_600_000), "text/calendar") in 200..299)
        assertTrue(call("PUT", calUrl + "b.ics", ics("b@test", "Später", now + 3_600_000, now + 2 * 3_600_000), "text/calendar") in 200..299)
    }

    @After fun tearDown() {
        if (url.isBlank()) return
        call("DELETE", calUrl, null)
        app.container.calendarSources.update { CalendarSourcesSettings() }
    }

    @Test fun discoversCalendarsAndImportsEvents() = runBlocking {
        // Nur die Grundadresse: Kalender werden über current-user-principal und calendar-home-set gefunden.
        val found = CalDav(http, url, user, password).calendars()
        val cal = found.firstOrNull { it.href.trimEnd('/').endsWith(slug) }
        assertTrue("gefunden: ${found.map { it.href }}", cal != null)
        assertEquals("Projekte", cal!!.name)
        assertTrue(cal.href.startsWith("http"))

        app.container.calendarSources.update {
            it.copy(caldav = listOf(CalDavAccount("acc", "Radicale", url, user, password, listOf(ImportCalendar(cal.href, cal.name)))))
        }
        val r = app.container.calendarImport.fetch()
        assertEquals(1, r.added)
        assertTrue(r.failures.isEmpty())
        val s = app.container.calendarImport.observeSuggestions().first().single().item
        assertEquals("Workshop Meier", s.title)
        assertEquals("Radicale · Projekte", s.calendarName)
        assertTrue(s.calendarHref.startsWith("caldav:acc|"))
    }

    @Test fun wrongPasswordIsReported() = runBlocking {
        try {
            CalDav(http, url, user, "falsch").calendars()
            fail("Anmeldung hätte scheitern müssen")
        } catch (e: NextcloudException) {
            assertEquals(401, e.code)
        }
    }
}
