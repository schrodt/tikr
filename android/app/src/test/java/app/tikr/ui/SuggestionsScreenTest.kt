package app.tikr.ui

import app.tikr.data.db.ClientEntity
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.db.CalendarSuggestionEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.nextcloud.ImportCalendar
import app.tikr.nextcloud.NextcloudSettings
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/** Terminvorschläge vom Heute-Bildschirm aus übernehmen und verwerfen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class SuggestionsScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    private fun shot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun waitForText(text: String, substring: Boolean = false) =
        compose.waitUntil(20_000) { compose.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun acceptAndDismissSuggestions() {
        val c = app.container
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now(zone).minusDays(1)
        fun ms(h: Int, m: Int = 0) = day.atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        runBlocking {
            c.nextcloudStore.update { NextcloudSettings(importCalendars = listOf(ImportCalendar("/cal/", "Arbeit"))) }
            c.repository.saveProject(ProjectEntity("p-web", "Website Müller"))
            c.calendarImport.saveRule("Müller", "p-web")
            c.database.importDao().upsert(
                listOf(
                    CalendarSuggestionEntity("s1", "/cal/", "Arbeit", "u1", "Kundentermin Müller", location = "Online",
                        startEpochMs = ms(10), endEpochMs = ms(11, 30), updatedAt = 0),
                    CalendarSuggestionEntity("s2", "/cal/", "Arbeit", "u2", "Team-Mittagessen",
                        startEpochMs = ms(12), endEpochMs = ms(13), updatedAt = 0),
                ),
            )
        }

        waitForText("2 Termine als Arbeitszeit übernehmen?")
        shot("40_heute_vorschlaege")
        compose.onNodeWithText("2 Termine als Arbeitszeit übernehmen?").performClick()
        waitForText("Kundentermin Müller")
        waitForText("Zugeordnet per Regel „Müller“")
        shot("41_vorschlaege")

        compose.onAllNodesWithText("Übernehmen").onFirst().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Kundentermin Müller").fetchSemanticsNodes().isEmpty() }
        compose.onAllNodesWithText("Verwerfen").onFirst().performClick()
        waitForText("Keine offenen Vorschläge", substring = true)

        val entries = runBlocking { c.repository.getAll() }
        assertEquals(1, entries.size)
        assertEquals("Kundentermin Müller", entries[0].entry.note)
        assertEquals("p-web", entries[0].entry.projectId)
        assertEquals(ms(10), entries[0].entry.startEpochMs)
        // Bestätigung mit Projekt → gelernte Regel für diesen Titel.
        val learned = runBlocking { c.database.importDao().rules() }.filter { it.learned }
        assertEquals(listOf("kundentermin müller"), learned.map { it.keyword })

        compose.onNodeWithContentDescription("Zuordnungsregeln").performClick()
        waitForText("Titel = „kundentermin müller“")
        waitForText("enthält „Müller“")
        shot("42_regeln")
    }

    @Test
    fun addRuleViaScreen() {
        val c = app.container
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now(zone).minusDays(1)
        fun ms(h: Int) = day.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        runBlocking {
            c.nextcloudStore.update { NextcloudSettings(importCalendars = listOf(ImportCalendar("/cal/", "Arbeit"))) }
            c.repository.saveClient(ClientEntity("c-privat", "Privat"))
            c.repository.saveProject(ProjectEntity("p-feiern", "Feiern", clientId = "c-privat", hourlyRate = 0.0, billable = false))
            c.database.importDao().upsert(
                listOf(CalendarSuggestionEntity("s1", "/cal/", "Arbeit", "u1", "Weihnachtsfeier", startEpochMs = ms(18), endEpochMs = ms(20), updatedAt = 0)),
            )
        }
        waitForText("1 Termin als Arbeitszeit übernehmen?", substring = true)
        compose.onNodeWithText("Termin", substring = true).performClick()
        waitForText("Weihnachtsfeier")
        compose.onNodeWithContentDescription("Zuordnungsregeln").performClick()
        waitForText("Neue Regel")
        compose.onNode(hasSetTextAction() and hasText("Stichwort")).performTextInput("feier")
        compose.onAllNodesWithText("Ohne Projekt").onFirst().performClick()
        compose.onNodeWithText("Feiern · Privat").performClick()
        compose.onNodeWithText("Regel hinzufügen").performClick()
        waitForText("enthält „feier“")
        assertEquals(listOf("feier" to "p-feiern"), runBlocking { c.database.importDao().rules() }.map { it.keyword to it.projectId })
    }
}
