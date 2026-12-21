package app.tikr.ui

import android.Manifest
import android.provider.CalendarContract
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.tikr.calendars.CalDavAccount
import app.tikr.calendars.FakeCalendarProvider
import app.tikr.nextcloud.ImportCalendar
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** #27: Punkt „Kalender“ unter „Verbindungen“ mit Gerätekalendern und CalDAV-Konten. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class CalendarSourcesUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    @Before fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.READ_CALENDAR)
        Robolectric.setupContentProvider(FakeCalendarProvider::class.java, CalendarContract.AUTHORITY)
    }

    private fun waitForText(text: String, substring: Boolean = false) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

    private fun shot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        java.io.File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun calendarsHaveTheirOwnPoint() {
        app.container.calendarSources.update {
            it.copy(caldav = listOf(CalDavAccount("acc", "mailbox.org", "http://127.0.0.1:9", "anna@example.com", "geheim",
                listOf(ImportCalendar("http://127.0.0.1:9/caldav/kunden/", "Kunden")))))
        }
        waitForText("Kommen")
        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        compose.onNodeWithText("Verbindungen").performClick()
        waitForText("Kalender")
        waitForText("1 Kalender")
        compose.onNodeWithText("Kalender").performClick()

        // Gerätekalender erscheinen, einer wird gewählt
        waitForText("Arbeit")
        waitForText("Team")
        compose.onNodeWithText("Arbeit").performClick()
        compose.waitUntil(5_000) { app.container.calendarSources.current.device.any { it.id == 7L } }
        waitForText("mailbox.org")
        shot("65_kalender")

        // CalDAV-Konto öffnen: Felder sind vorbelegt, der gewählte Kalender bleibt erhalten
        compose.onNodeWithText("mailbox.org").performScrollTo().performClick()
        waitForText("Kalender suchen")
        waitForText("http://127.0.0.1:9")
        // Server nicht erreichbar: verständliche Meldung, gewählter Kalender bleibt sichtbar
        waitForText("Server nicht erreichbar")
        waitForText("Kunden")
        shot("66_caldav_konto")
        compose.onNodeWithText("Speichern").performScrollTo().performClick()
        waitForText("Kalender auf diesem Gerät")
        val acc = app.container.calendarSources.current.caldav.single()
        assertEquals(listOf("Kunden"), acc.calendars.map { it.name })
        assertEquals("geheim", acc.password)
    }
}
