package app.tikr.ui

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ProjectEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** #32: Suche in der Projektansicht. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ProjectSearchTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    @Before fun setUp() = runBlocking {
        val repo = app.container.repository
        repo.saveClient(ClientEntity(id = "c-mueller", name = "Müller GmbH"))
        repo.saveProject(ProjectEntity(id = "p-web", name = "Website", color = 0xFF2E7D32L, clientId = "c-mueller"))
        repo.saveProject(ProjectEntity(id = "p-app", name = "App-Relaunch", color = 0xFF1565C0L, externalRef = "TICKET-42"))
        repo.saveProject(ProjectEntity(id = "p-int", name = "Interne Schulung", color = 0xFFEF6C00L))
    }

    private fun count(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().size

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
    fun matchingIgnoresCaseAccentsAndWordOrder() {
        assertTrue(matchesSearch("", "x"))
        assertTrue(matchesSearch("  ", "x"))
        assertTrue(matchesSearch("muller", "Website", "Müller GmbH"))
        assertTrue(matchesSearch("web müller", "Website", "Müller GmbH"))
        assertTrue(matchesSearch("strasse", "Straße"))
        assertTrue(matchesSearch("ticket-42", "App", null, "TICKET-42"))
        assertFalse(matchesSearch("web schulung", "Website", "Müller GmbH"))
        assertFalse(matchesSearch("x", null))
    }

    @Test
    fun searchFiltersProjectsByNameClientAndReference() {
        compose.onAllNodesWithText("Projekte")[0].performClick()
        compose.waitUntil(10_000) { count("Website") > 0 }
        assertEquals(1, count("Interne Schulung"))

        val field = compose.onAllNodes(hasSetTextAction())[0]
        field.performTextInput("muller")
        compose.waitForIdle()
        assertEquals(1, count("Website"))
        assertEquals(0, count("Interne Schulung"))
        assertEquals(0, count("App-Relaunch"))
        shot("70_projektsuche")

        compose.onNodeWithContentDescription("Suche löschen").performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("ticket")
        compose.waitForIdle()
        assertEquals(1, count("App-Relaunch"))
        assertEquals(0, count("Website"))

        compose.onNodeWithContentDescription("Suche löschen").performClick()
        compose.onAllNodes(hasSetTextAction())[0].performTextInput("gibtsnicht")
        compose.waitForIdle()
        assertEquals(1, count("Keine Treffer für „gibtsnicht“."))

        // Beim Wechsel des Reiters wird die Suche zurückgesetzt.
        compose.onAllNodesWithText("Kunden")[0].performClick()
        compose.waitForIdle()
        assertEquals(1, count("Müller GmbH"))
    }
}
