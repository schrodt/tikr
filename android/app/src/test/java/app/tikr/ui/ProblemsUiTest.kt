package app.tikr.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.db.ConnectorEntity
import app.tikr.health.HealthFlags
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.tmetric.TMetricConfig
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Hinweis-Karte in den Optionen, Zahl am Reiter und Sprung zur betroffenen Verbindung. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ProblemsUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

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

    @After
    fun cleanUp() {
        app.container.healthFlags.clear(HealthFlags.TMETRIC_AUTH)
    }

    @Test
    fun hintCardBadgeAndJump() {
        runBlocking {
            app.container.repository.saveConnector(
                ConnectorEntity(
                    "tm", "TMetric", ConnectorType.TMETRIC.name,
                    configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), TMetricConfig(token = "x", accountId = 1)),
                    createdAt = 0,
                ),
            )
        }
        waitForText("Kommen")
        // Noch kein Problem: keine Karte, keine Zahl am Reiter
        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        waitForText("Verbindungen")
        assertTrue(compose.onAllNodesWithText("Hinweis", substring = true).fetchSemanticsNodes().isEmpty())

        app.container.healthFlags.mark(HealthFlags.TMETRIC_AUTH, System.currentTimeMillis())
        waitForText("1 Hinweis")
        waitForText("TMetric: Token ungültig oder abgelaufen")
        // Zahl am Reiter „Optionen“
        compose.waitUntil(10_000) { compose.onAllNodesWithText("1", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        // Die Zeile „Verbindungen“ nennt das Problem ebenfalls
        waitForText("1 Hinweis · TMetric", substring = true)
        shot("60_hinweise_optionen")
        compose.onNodeWithText("Verbindungen").performClick()
        waitForText("Webhooks und Broadcasts")
        shot("61_verbindungen")
        compose.onNodeWithText("Verbindung hinzufügen").performScrollTo().performClick()
        waitForText("Webhook / REST")
        shot("62_verbindung_hinzufuegen")
        compose.onNodeWithText("Lädt geteilte Projekte", substring = true).assertExists()
        compose.onNodeWithText("Abbrechen").performClick()
        // Es gibt nur eine Projektübersicht: eingerichtet lässt sie sich nicht noch einmal hinzufügen.
        runBlocking {
            app.container.repository.saveConnector(
                ConnectorEntity("ov", "Team", ConnectorType.PROJECT_OVERVIEW.name, enabled = false, configJson = "{}", createdAt = 0),
            )
        }
        waitForText("Team")
        compose.onNodeWithText("Verbindung hinzufügen").performScrollTo().performClick()
        waitForText("Webhook / REST")
        compose.onNodeWithText("Lädt geteilte Projekte", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Abbrechen").performClick()
        compose.onNodeWithContentDescription("Zurück").performClick()
        waitForText("1 Hinweis")

        compose.onNodeWithText("TMetric: Token ungültig oder abgelaufen").performClick()
        // Eigene Seite ohne Reiterleiste: die TMetric-Einstellungen sind offen
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Optionen").fetchSemanticsNodes().isEmpty() }
        waitForText("TMetric")
    }
}
