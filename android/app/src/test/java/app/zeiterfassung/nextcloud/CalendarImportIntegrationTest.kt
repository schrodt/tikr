package app.zeiterfassung.nextcloud

import androidx.test.core.app.ApplicationProvider
import app.zeiterfassung.data.db.ProjectEntity
import app.zeiterfassung.data.db.SuggestionStatus
import app.zeiterfassung.integration.ConnectorFactory
import app.zeiterfassung.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Termine aus einem echten Nextcloud-Kalender als Vorschläge übernehmen. Wie [NextcloudIntegrationTest]
 * über NC_URL, NC_USER, NC_PASSWORD; ohne erreichbaren Server übersprungen. Der Test setzt die E-Mail-Adresse
 * des Benutzers, damit abgelehnte Einladungen erkannt werden.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class CalendarImportIntegrationTest {
    private val url = System.getenv("NC_URL") ?: "http://localhost"
    private val user = System.getenv("NC_USER") ?: "admin"
    private val password = System.getenv("NC_PASSWORD") ?: "admin-pass-123"
    private val email = "$user@example.org"
    private val http = ConnectorFactory.sharedHttpClient
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val run = System.currentTimeMillis().toString(36)
    private val zone = ZoneId.of("Europe/Berlin")
    private var calendarHref: String? = null

    @Before fun requireServer() {
        val up = runCatching {
            http.newCall(Request.Builder().url("$url/status.php").build()).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        assumeTrue("Keine Nextcloud unter $url", up)
    }

    @After fun cleanup() {
        val href = calendarHref ?: return
        http.newCall(Request.Builder().url(url + href).delete().header("Authorization", Credentials.basic(user, password)).build())
            .execute().close()
    }

    private fun appPassword(): String =
        http.newCall(
            Request.Builder().url("$url/ocs/v2.php/core/getapppassword?format=json")
                .header("Authorization", Credentials.basic(user, password))
                .header("OCS-APIRequest", "true").build(),
        ).execute().use {
            Json.parseToJsonElement(it.body!!.string()).jsonObject["ocs"]!!.jsonObject["data"]!!
                .jsonObject["apppassword"]!!.jsonPrimitive.content
        }

    private fun put(uid: String, vararg lines: String) {
        val ics = (listOf("BEGIN:VCALENDAR", "VERSION:2.0", "PRODID:-//test//DE", "BEGIN:VEVENT", "UID:$uid", "DTSTAMP:20250101T000000Z") +
            lines + listOf("END:VEVENT", "END:VCALENDAR")).joinToString("\r\n") + "\r\n"
        http.newCall(
            Request.Builder().url("$url$calendarHref$uid.ics").header("Authorization", Credentials.basic(user, password))
                .put(ics.toRequestBody("text/calendar".toMediaType())).build(),
        ).execute().use { assertTrue("PUT $uid: ${it.code}", it.isSuccessful) }
    }

    private fun delete(uid: String) =
        http.newCall(Request.Builder().url("$url$calendarHref$uid.ics").delete().header("Authorization", Credentials.basic(user, password)).build())
            .execute().close()

    private val fmt = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private fun at(day: LocalDate, h: Int, m: Int = 0) = "TZID=Europe/Berlin:" + day.atTime(h, m).format(fmt)
    private fun ms(day: LocalDate, h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun suggestsFiltersMatchesAndLearns() = runBlocking {
        val c = app.container
        val importer = c.calendarImport
        val repo = c.repository
        c.nextcloudStore.update { NextcloudSettings() }
        http.newCall(
            Request.Builder().url("$url/ocs/v1.php/cloud/users/$user")
                .header("Authorization", Credentials.basic(user, password)).header("OCS-APIRequest", "true")
                .put("key=email&value=$email".toRequestBody("application/x-www-form-urlencoded".toMediaType())).build(),
        ).execute().use { assertTrue("E-Mail setzen: ${it.code}", it.isSuccessful) }
        c.nextcloud.connect(NextcloudAccount(url, user, appPassword()))
        assertEquals(email, c.nextcloudStore.current.account?.email)
        val client = c.nextcloud.client()
        calendarHref = client.createCalendar("import-test-$run", "Termine $run")

        repo.saveProject(ProjectEntity("p-mueller", "Website Müller"))
        repo.saveProject(ProjectEntity("p-intern", "Intern"))
        importer.saveRule("Müller", "p-mueller")

        val today = LocalDate.now(zone)
        val d1 = today.minusDays(1)
        val d3 = today.minusDays(3)
        put("kunde", "DTSTART;${at(d1, 10)}", "DTEND;${at(d1, 11, 30)}", "SUMMARY:Kundentermin Müller", "LOCATION:Online")
        put("urlaub", "DTSTART;VALUE=DATE:${d1.format(DateTimeFormatter.BASIC_ISO_DATE)}", "SUMMARY:Urlaub")
        put("abgesagt", "DTSTART;${at(d1, 13)}", "DTEND;${at(d1, 14)}", "SUMMARY:Abgesagt", "STATUS:CANCELLED")
        put("frei", "DTSTART;${at(d1, 14)}", "DTEND;${at(d1, 15)}", "SUMMARY:Fokuszeit", "TRANSP:TRANSPARENT")
        put(
            "abgelehnt", "DTSTART;${at(d1, 15)}", "DTEND;${at(d1, 16)}", "SUMMARY:Einladung",
            "ORGANIZER:mailto:boss@example.org", "ATTENDEE;PARTSTAT=DECLINED:mailto:$email",
        )
        put("privat", "DTSTART;${at(d1, 17)}", "DTEND;${at(d1, 18)}", "SUMMARY:Privat Arzt")
        put("zukunft", "DTSTART;${at(today.plusDays(1), 9)}", "DTEND;${at(today.plusDays(1), 10)}", "SUMMARY:Morgen")
        // Serie: drei Vorkommen an den letzten drei Tagen.
        put("serie", "DTSTART;${at(d3, 8, 30)}", "DTEND;${at(d3, 9)}", "RRULE:FREQ=DAILY;COUNT=3", "SUMMARY:Jour fixe")

        // Ein Termin, den die App selbst geschrieben hat (derselbe Kalender kann Ziel und Quelle sein).
        put("own@zeiterfassung", "DTSTART;${at(d1, 7)}", "DTEND;${at(d1, 8)}", "SUMMARY:Eigener Eintrag")

        c.nextcloudStore.update {
            it.copy(importCalendars = listOf(ImportCalendar(calendarHref!!, "Termine $run")), importExclude = "privat", importDays = 14)
        }
        val r = importer.fetch()
        assertEquals(4, r.added)
        // urlaub, abgesagt, frei, abgelehnt, privat; der eigene Termin zählt nicht mit, „zukunft“ liegt außerhalb.
        assertEquals(5, r.skipped)

        var open = importer.observeSuggestions().first()
        assertEquals(
            listOf("Jour fixe", "Jour fixe", "Jour fixe", "Kundentermin Müller").sorted(),
            open.map { it.item.title }.sorted(),
        )
        val kunde = open.single { it.item.uid == "kunde" }
        assertEquals("p-mueller", kunde.projectId)
        assertEquals(ms(d1, 10), kunde.item.startEpochMs)
        assertEquals(ms(d1, 11, 30), kunde.item.endEpochMs)
        val serie = open.filter { it.item.uid == "serie" }.sortedBy { it.item.startEpochMs }
        assertEquals(listOf(ms(d3, 8, 30), ms(d3.plusDays(1), 8, 30), ms(d3.plusDays(2), 8, 30)), serie.map { it.item.startEpochMs })
        assertTrue(serie.all { it.projectId == null })

        // Übernehmen: Eintrag mit Titel als Notiz und gewähltem Projekt.
        val entryId = importer.accept(kunde.item.id, kunde.projectId)
        val entry = repo.getEntry(entryId!!)
        assertNotNull(entry)
        assertEquals("Kundentermin Müller", entry!!.entry.note)
        assertEquals("p-mueller", entry.entry.projectId)
        assertEquals(ms(d1, 10), entry.entry.startEpochMs)
        assertEquals(ms(d1, 11, 30), entry.entry.endEpochMs)

        // Ein Vorkommen der Serie mit Projekt übernehmen → die übrigen werden per gelernter Regel zugeordnet.
        importer.accept(serie[0].item.id, "p-intern")
        open = importer.observeSuggestions().first()
        assertEquals(2, open.size)
        assertTrue(open.all { it.projectId == "p-intern" && it.reason == "gelernt" })
        importer.dismiss(serie[1].item.id)

        // Erneut abrufen: Übernommene und verworfene kommen nicht wieder, Änderungen werden übernommen.
        put("serie", "DTSTART;${at(d3, 8, 30)}", "DTEND;${at(d3, 9, 15)}", "RRULE:FREQ=DAILY;COUNT=3", "SUMMARY:Jour fixe")
        val r2 = importer.fetch()
        assertEquals(0, r2.added)
        assertEquals(1, r2.updated)
        open = importer.observeSuggestions().first()
        assertEquals(listOf(serie[2].item.id), open.map { it.item.id })
        assertEquals(ms(d3.plusDays(2), 9, 15), open.single().item.endEpochMs)
        assertEquals(SuggestionStatus.ACCEPTED, c.database.importDao().get(kunde.item.id)?.status)

        // Termin gelöscht → offener Vorschlag verschwindet; Übernommenes bleibt.
        delete("serie")
        importer.fetch()
        assertTrue(importer.observeSuggestions().first().isEmpty())
        assertNotNull(repo.getEntry(entryId))

        // Trennen räumt offene Vorschläge und die Kalenderwahl auf.
        c.nextcloud.disconnect()
        assertTrue(c.nextcloudStore.current.importCalendars.isEmpty())
    }
}
