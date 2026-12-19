package app.tikr.nextcloud

import androidx.test.core.app.ApplicationProvider
import androidx.work.WorkInfo
import androidx.work.WorkManager
import app.tikr.TikrApp
import app.tikr.ui.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class CalendarImportSchedulerTest {
    private val app = ApplicationProvider.getApplicationContext<TikrApp>()
    private val wm get() = WorkManager.getInstance(app)
    private fun periodic() = wm.getWorkInfosForUniqueWork("calendar-import-periodic").get()
        .filter { it.state != WorkInfo.State.CANCELLED }

    @Test
    fun intervalFollowsSettingAndStopsWithoutCalendars() {
        val store = app.container.nextcloudStore
        assertTrue("ohne Verbindung kein Hintergrundabruf", periodic().isEmpty())

        CalendarImportScheduler.update(app, enabled = true, intervalMinutes = 360)
        assertEquals(TimeUnit.HOURS.toMillis(6), periodic().single().periodicityInfo!!.repeatIntervalMillis)

        CalendarImportScheduler.update(app, enabled = true, intervalMinutes = 30)
        assertEquals(TimeUnit.MINUTES.toMillis(30), periodic().single().periodicityInfo!!.repeatIntervalMillis)

        // Kleiner als Android erlaubt wird auf 15 Minuten angehoben.
        CalendarImportScheduler.update(app, enabled = true, intervalMinutes = 5)
        assertEquals(TimeUnit.MINUTES.toMillis(15), periodic().single().periodicityInfo!!.repeatIntervalMillis)

        CalendarImportScheduler.update(app, enabled = false, intervalMinutes = 30)
        assertTrue(periodic().isEmpty())
        assertEquals(360, store.current.importIntervalMinutes)
        assertEquals("alle 6 Stunden", CalendarImportScheduler.label(360))
        assertEquals("jede Stunde", CalendarImportScheduler.label(60))
        assertEquals("alle 15 Minuten", CalendarImportScheduler.label(15))
    }
}
