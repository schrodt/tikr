package app.zeiterfassung.nextcloud

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.zeiterfassung.AppContainer
import app.zeiterfassung.data.EntryDraft
import app.zeiterfassung.export.ExportFormat
import app.zeiterfassung.data.db.AppDatabase
import app.zeiterfassung.integration.ConnectorFactory
import app.zeiterfassung.integration.DeliveryEngine
import app.zeiterfassung.ui.TestApp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/**
 * Läuft gegen eine echte Nextcloud (z. B. `docker run -p 80:80 nextcloud`). Adresse und Zugang über
 * die Umgebungsvariablen NC_URL, NC_USER, NC_PASSWORD; ohne erreichbaren Server wird der Test übersprungen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class NextcloudIntegrationTest {
    private val url = System.getenv("NC_URL") ?: "http://localhost"
    private val user = System.getenv("NC_USER") ?: "admin"
    private val password = System.getenv("NC_PASSWORD") ?: "admin-pass-123"
    private val http = ConnectorFactory.sharedHttpClient
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val run = System.currentTimeMillis().toString(36)

    @Before fun requireServer() {
        val up = runCatching {
            http.newCall(Request.Builder().url("$url/status.php").build()).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        assumeTrue("Keine Nextcloud unter $url", up)
    }

    /** Holt wie eine echte Anmeldung ein App-Passwort (statt des Kontopassworts). */
    private fun appPassword(): String =
        http.newCall(
            Request.Builder().url("$url/ocs/v2.php/core/getapppassword?format=json")
                .header("Authorization", Credentials.basic(user, password))
                .header("OCS-APIRequest", "true").build(),
        ).execute().use {
            Json.parseToJsonElement(it.body!!.string()).jsonObject["ocs"]!!.jsonObject["data"]!!
                .jsonObject["apppassword"]!!.jsonPrimitive.content
        }

    private fun status(path: String): Int =
        http.newCall(Request.Builder().url(url + path).header("Authorization", Credentials.basic(user, password)).build())
            .execute().use { it.code }

    private fun get(path: String): String =
        http.newCall(Request.Builder().url(url + path).header("Authorization", Credentials.basic(user, password)).build())
            .execute().use { it.body!!.string() }

    /**
     * Stellt alle offenen Ereignisse zu. Der Test-WorkManager liefert parallel ebenfalls aus; die
     * SQLite-Nextcloud im Test antwortet dann gelegentlich mit 500 ("database is locked"). Solche
     * Versuche plant die App regulär neu ein – hier wird die Uhr vorgestellt, statt zu warten.
     */
    private suspend fun drain(c: AppContainer) {
        var t = System.currentTimeMillis()
        val engine = DeliveryEngine(
            c.database.integrationDao(), { ConnectorFactory.create(app, it) }, clock = { t },
        )
        repeat(6) {
            if (engine.runOnce() == null) return
            t += 7 * 3600_000L
        }
        error("Zustellung bleibt hängen: " + c.database.integrationDao().getPending().map { it.delivery.lastError })
    }

    @Test
    fun loginFlowStartsAndPollsPending() = runBlocking {
        val flow = NextcloudLoginFlow(http)
        val started = flow.start(url)
        assertTrue(started.loginUrl.contains("/login/v2/flow/"))
        assertNull(flow.poll(started)) // noch nicht im Browser bestätigt
    }

    @Test
    fun calendarFilesAndSyncAgainstRealServer() = runBlocking {
        val c = app.container
        val nc = c.nextcloud
        c.nextcloudStore.update { NextcloudSettings(folder = "Zeiterfassung-Test-$run") }

        // Anmeldung
        val acc = nc.connect(NextcloudAccount(url, user, appPassword()))
        assertEquals(user, acc.userId)

        // Kalender anlegen und auswählen → Schnittstelle existiert
        val cal = nc.createAndSelectCalendar("Arbeitszeit $run")
        assertTrue(nc.client().listCalendars().any { it.href == cal.href })
        assertNotNull(c.repository.getConnector(CalendarConnector.ID))

        // Ein- und Ausstempeln → Termin im Kalender
        val project = c.repository.findOrCreateProject("Nextcloud-Projekt")
        val id = c.repository.startTimer(project.id, note = "Abstimmung, Planung; Test")
        c.repository.stopTimer()
        drain(c)
        val ics = get("${cal.href}$id.ics")
        assertTrue(ics, ics.contains("SUMMARY:Nextcloud-Projekt: Abstimmung\\, Planung\\; Test"))
        assertTrue(ics.contains("UID:$id@zeiterfassung"))

        // Löschen → Termin verschwindet
        c.repository.deleteEntry(id)
        drain(c)
        assertEquals(404, status("${cal.href}$id.ics"))

        // Bisherige Einträge nachträglich übertragen
        val keep = c.repository.startTimer(project.id, note = "bleibt"); c.repository.stopTimer()
        assertTrue(nc.pushAllToCalendar() >= 1)
        assertEquals(200, status("${cal.href}$keep.ics"))

        // Backup: Gerät A lädt hoch
        assertEquals(0, nc.syncData())
        val dataPath = "/remote.php/dav/files/$user/Zeiterfassung-Test-$run/${NextcloudService.DATA_FILE}"
        assertTrue(get(dataPath).contains("Nextcloud-Projekt"))

        // Gerät B (leere Datenbank, gleiches Konto) übernimmt alles
        val b = AppContainer(app, Room.inMemoryDatabaseBuilder(app, AppDatabase::class.java).build())
        val changes = b.nextcloud.syncData()
        assertTrue("Änderungen übernommen: $changes", changes >= 2)
        val onB = b.repository.getAll().single()
        assertEquals("bleibt", onB.entry.note)
        assertEquals("Nextcloud-Projekt", onB.project?.project?.name)

        // B ändert, A gleicht ab und sieht die Änderung; Löschung auf A kommt auf B an
        Thread.sleep(5)
        b.repository.saveEntry(
            EntryDraft(
                id = onB.entry.id, projectId = onB.entry.projectId, startEpochMs = onB.entry.startEpochMs,
                endEpochMs = onB.entry.endEpochMs, note = "auf B geändert",
            ),
        )
        b.nextcloud.syncData()
        assertTrue(nc.syncData() >= 1)
        assertEquals("auf B geändert", c.repository.getAll().single().entry.note)
        Thread.sleep(5)
        c.repository.deleteEntry(c.repository.getAll().single().entry.id)
        nc.syncData()
        b.nextcloud.syncData()
        assertTrue(b.repository.getAll().isEmpty())

        // Veralteter Stand wird nicht überschrieben (ETag)
        val client = nc.client()
        val file = client.getFile(nc.dataFile)!!
        // Nextcloud vergibt innerhalb derselben Sekunde ggf. denselben ETag, daher kurz warten.
        Thread.sleep(1100)
        client.putFile(nc.dataFile, file.bytes + " ".toByteArray(), "application/json", ifMatch = file.etag)
        val err = runCatching { client.putFile(nc.dataFile, file.bytes, "application/json", ifMatch = file.etag) }
            .exceptionOrNull() as NextcloudException
        assertEquals(412, err.code)

        // Monatsberichte
        // (PDF lässt sich unter Robolectric nicht erzeugen, siehe PdfReportTest; hier CSV und JSON.)
        val files = nc.uploadReports(LocalDate.of(2026, 12, 19), listOf(ExportFormat.CSV, ExportFormat.JSON))
        assertEquals(4, files.size)
        assertEquals(200, status("/remote.php/dav/files/$user/Zeiterfassung-Test-$run/Berichte/Stundenzettel%202026-12.json"))
        assertTrue(get("/remote.php/dav/files/$user/Zeiterfassung-Test-$run/Berichte/Stundenzettel%202026-11.csv").isNotEmpty())

        // Testkalender aufräumen
        http.newCall(Request.Builder().url(url + cal.href).delete().header("Authorization", Credentials.basic(user, password)).build()).execute().close()

        // Trennen entfernt Konto und Kalender-Schnittstelle
        nc.disconnect()
        assertNull(c.nextcloudStore.current.account)
        assertNull(c.repository.getConnector(CalendarConnector.ID))
    }
}
