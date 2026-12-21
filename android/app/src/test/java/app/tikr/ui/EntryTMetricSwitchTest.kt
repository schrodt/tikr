package app.tikr.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.EntryDraft
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.tmetric.TMetricConfig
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

/** Ein Eintrag eines ausgenommenen Projekts wird markiert und lässt sich einzeln doch übertragen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class EntryTMetricSwitchTest {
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

    private fun waitForText(text: String) =
        compose.waitUntil(20_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun excludedProjectIsMarkedAndEntryCanBeIncluded() {
        val c = app.container
        val zone = ZoneId.systemDefault()
        val day = LocalDate.now(zone)
        fun ms(h: Int) = day.atTime(h, 0).atZone(zone).toInstant().toEpochMilli()
        val id = runBlocking {
            c.repository.saveProject(ProjectEntity("p-privat", "Privat"))
            c.repository.saveProject(ProjectEntity("p-arbeit", "Arbeit"))
            // Ohne Token schlägt die Zustellung fehl; hier geht es nur um Anzeige und Einstellung.
            c.repository.saveConnector(
                ConnectorEntity(
                    "tm", "TMetric", ConnectorType.TMETRIC.name, enabled = true,
                    configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), TMetricConfig(excludedProjects = setOf("p-privat"))),
                    createdAt = 0,
                ),
            )
            c.repository.saveEntry(EntryDraft(projectId = "p-arbeit", startEpochMs = ms(1), endEpochMs = ms(2), note = "Arbeit"))
            c.repository.saveEntry(EntryDraft(projectId = "p-privat", startEpochMs = ms(3), endEpochMs = ms(4), note = "Steuer"))
        }

        // „Heute“ zeigt die Summe je Projekt statt der einzelnen Einträge.
        waitForText("Projekte heute")
        compose.onNodeWithText("Projekte heute").performScrollTo()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("1:00 h").fetchSemanticsNodes().size == 2 }
        compose.onAllNodesWithText("1 Eintrag", substring = true).onLast().performScrollTo()
        shot("34_heute_projekte")
        compose.onAllNodesWithText("Einträge").onFirst().performClick()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Steuer", substring = true).fetchSemanticsNodes().isNotEmpty() }
        // Nur der Eintrag des ausgenommenen Projekts trägt das Symbol.
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Nicht an TMetric", substring = true).fetchSemanticsNodes().size == 1 }
        shot("32_eintraege_nicht_an_tmetric")
        compose.onNodeWithText("Steuer", substring = true).performClick()
        waitForText("An TMetric senden")
        compose.onNodeWithText("Vorgabe des Projekts").performScrollTo()
        shot("33_eintrag_tmetric_schalter")
        // Der TMetric-Schalter ist der letzte auf dem Bildschirm.
        compose.onAllNodes(isToggleable()).onLast().performScrollTo().performClick()
        waitForText("Abweichend von der Projektvorgabe")
        compose.onNodeWithText("Speichern").performScrollTo().performClick()
        compose.waitUntil(10_000) {
            runBlocking { c.repository.getAll() }.any { it.entry.note == "Steuer" && it.entry.sendToTMetric == true }
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Nicht an TMetric", substring = true).fetchSemanticsNodes().isEmpty() }
        val steuer = runBlocking { c.repository.getAll() }.single { it.entry.note == "Steuer" }
        assertEquals(true, steuer.entry.sendToTMetric)
    }
}
