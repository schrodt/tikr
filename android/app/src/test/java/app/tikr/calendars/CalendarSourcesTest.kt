package app.tikr.calendars

import android.Manifest
import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.CalendarContract
import androidx.test.core.app.ApplicationProvider
import app.tikr.nextcloud.ImportCalendar
import app.tikr.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Stellt einen Kalender (ID 7) mit einigen Terminen bereit, wie es der Android-Kalenderanbieter täte. */
class FakeCalendarProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, sort: String?): Cursor {
        val cols = projection ?: emptyArray()
        val c = MatrixCursor(cols)
        val rows: List<Map<String, Any?>> = if (uri.pathSegments.firstOrNull() == "calendars") {
            listOf(
                mapOf(CalendarContract.Calendars._ID to 7L, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME to names[0],
                    CalendarContract.Calendars.ACCOUNT_NAME to "me@example.org", CalendarContract.Calendars.ACCOUNT_TYPE to "com.google",
                    CalendarContract.Calendars.CALENDAR_COLOR to 0xFF3366CC.toInt(), CalendarContract.Calendars.VISIBLE to 1),
                mapOf(CalendarContract.Calendars._ID to 8L, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME to names[1],
                    CalendarContract.Calendars.ACCOUNT_NAME to "me", CalendarContract.Calendars.ACCOUNT_TYPE to DeviceCalendars.DAVX5,
                    CalendarContract.Calendars.NAME to teamUrl,
                    CalendarContract.Calendars.VISIBLE to 1),
            )
        } else {
            lastInstancesUri = uri
            if (args?.firstOrNull() != "7") emptyList() else events
        }
        rows.forEach { r -> c.addRow(cols.map { r[it] }.toTypedArray()) }
        return c
    }

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0

    companion object {
        /** Anzeigenamen der Kalender 7 und 8 (für die Doku-Bilder übersetzbar). */
        var names = listOf("Arbeit", "Team")
        /** Adresse des DAVx⁵-Kalenders 8 auf dem Server. */
        var teamUrl = "https://cloud.example.com/remote.php/dav/calendars/me/team/"
        var events: List<Map<String, Any?>> = emptyList()
        var lastInstancesUri: Uri? = null
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class CalendarSourcesTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val now = System.currentTimeMillis()
    private val h = 3_600_000L

    private fun ev(id: Long, title: String, start: Long, end: Long = start + h, extra: Map<String, Any?> = emptyMap()) = mapOf(
        CalendarContract.Instances.EVENT_ID to id, CalendarContract.Instances.BEGIN to start, CalendarContract.Instances.END to end,
        CalendarContract.Instances.ALL_DAY to 0, CalendarContract.Instances.TITLE to title,
        CalendarContract.Instances.EVENT_LOCATION to "Büro", CalendarContract.Instances.DESCRIPTION to "",
        CalendarContract.Instances.UID_2445 to "uid-$id@example.org",
    ) + extra

    @Before fun setUp() {
        Robolectric.setupContentProvider(FakeCalendarProvider::class.java, CalendarContract.AUTHORITY)
        FakeCalendarProvider.events = listOf(
            ev(1, "Kundentermin Müller", now - 3 * h),
            ev(2, "Abgesagt", now - 5 * h, extra = mapOf(CalendarContract.Instances.STATUS to CalendarContract.Events.STATUS_CANCELED)),
            ev(3, "Urlaub", now - 30 * h, now - 6 * h, mapOf(CalendarContract.Instances.ALL_DAY to 1)),
            ev(4, "Mittag", now - 8 * h, extra = mapOf(CalendarContract.Instances.AVAILABILITY to CalendarContract.Events.AVAILABILITY_FREE)),
            ev(5, "Abgelehnt", now - 9 * h, extra = mapOf(CalendarContract.Instances.SELF_ATTENDEE_STATUS to CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED)),
            ev(6, "Morgen", now + 20 * h),
            ev(7, "Ohne UID", now - 10 * h, extra = mapOf(CalendarContract.Instances.UID_2445 to null)),
        )
    }

    @After fun tearDown() {
        app.container.calendarSources.update { CalendarSourcesSettings() }
    }

    @Test fun listsDeviceCalendarsAndRecognizesDavx5() {
        val list = DeviceCalendars.list(app.contentResolver)
        assertEquals(listOf("Team", "Arbeit"), list.map { it.name }) // nach Konto sortiert
        val team = list.first { it.name == "Team" }
        assertTrue(DeviceCalendars.sameServer(team, "https://cloud.example.com"))
        assertFalse(DeviceCalendars.sameServer(team, "https://other.example.com"))
        assertFalse(DeviceCalendars.sameServer(list.first { it.name == "Arbeit" }, "https://cloud.example.com"))
    }

    @Test fun deviceEventsBecomeSuggestionsWithFilters() = runBlocking {
        val importer = app.container.calendarImport
        app.container.calendarSources.update { it.copy(device = listOf(DeviceCalendarRef(7, "Arbeit", "me@example.org"))) }
        // Ohne Berechtigung keine Quelle
        assertFalse(importer.hasSources())
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        assertTrue(importer.hasSources())

        val r = importer.fetch()
        assertEquals(2, r.added)
        assertEquals(5, r.skipped) // abgesagt, ganztägig, frei, abgelehnt, noch nicht vorbei
        val open = importer.observeSuggestions().first().map { it.item }
        assertEquals(setOf("Kundentermin Müller", "Ohne UID"), open.map { it.title }.toSet())
        assertTrue(open.all { it.calendarHref == "device:7" && it.calendarName == "Arbeit" })
        assertTrue(open.any { it.uid == "device-7" })
        assertEquals(listOf("Arbeit"), importer.sourceNames())

        // Erneuter Abruf: nichts doppelt
        assertEquals(0, importer.fetch().added)
    }

    @Test fun oneFailingSourceDoesNotStopTheOthers() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        app.container.calendarSources.update {
            it.copy(
                device = listOf(DeviceCalendarRef(7, "Arbeit")),
                caldav = listOf(CalDavAccount("a", "Privat", "http://127.0.0.1:1", "u", "p", listOf(ImportCalendar("http://127.0.0.1:1/cal/", "Familie")))),
            )
        }
        val r = app.container.calendarImport.fetch()
        assertEquals(2, r.added)
        assertEquals(listOf("Privat · Familie"), r.failures.map { it.name })
        app.container.calendarImport.fetchAndRecord()
        assertTrue(app.container.nextcloudStore.current.importFailed)
        assertTrue(app.container.nextcloudStore.current.importMessage.contains("Privat · Familie"))
    }

    @Test fun davx5CalendarIsRecognizedAsNextcloudCalendar() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        val list = DeviceCalendars.list(app.contentResolver)
        val server = "https://cloud.example.com"
        // Relativer und absoluter Pfad, mit und ohne Schrägstrich am Ende
        assertEquals(setOf(8L), DeviceCalendars.duplicatesOfNextcloud(list, server, listOf("/remote.php/dav/calendars/me/team/")))
        assertEquals(setOf(8L), DeviceCalendars.duplicatesOfNextcloud(list, server, listOf("https://cloud.example.com/remote.php/dav/calendars/me/team")))
        // Anderer Kalender, anderer Server oder keine Nextcloud: kein Doppel
        assertEquals(emptySet<Long>(), DeviceCalendars.duplicatesOfNextcloud(list, server, listOf("/remote.php/dav/calendars/me/personal/")))
        assertEquals(emptySet<Long>(), DeviceCalendars.duplicatesOfNextcloud(list, "https://other.example.com", listOf("/remote.php/dav/calendars/me/team/")))
        assertEquals(emptySet<Long>(), DeviceCalendars.duplicatesOfNextcloud(list, null, listOf("/remote.php/dav/calendars/me/team/")))
    }
}
