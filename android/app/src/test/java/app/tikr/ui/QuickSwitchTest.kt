package app.tikr.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.EntryDraft
import app.tikr.data.db.ProjectEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class QuickSwitchTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val repo get() = app.container.repository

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
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun runningProjectName(): String? = runBlocking {
        repo.getRunning()?.let { repo.getEntry(it.id)?.project?.project?.name }
    }

    @Test
    fun switchViaTilesSearchAndNewProject() {
        val names = listOf("Eins", "Zwei", "Drei", "Vier", "Fünf", "Sechs", "Sieben", "Acht", "Neun", "Zehn")
        runBlocking {
            // „Eins“ zuletzt genutzt, „Zehn“ am längsten her → nicht unter den 8 Kacheln
            val day = System.currentTimeMillis() - 3 * 24 * 3600_000L
            names.forEachIndexed { i, n ->
                val p = repo.findOrCreateProject(n)
                val start = day - i * 3600_000L
                repo.saveEntry(EntryDraft(projectId = p.id, startEpochMs = start, endEpochMs = start + 1800_000L))
            }
            repo.startTimer(repo.findOrCreateProject("Eins").id)
        }
        waitForText("Projekt wechseln")
        compose.onNodeWithText("Acht").performScrollTo()
        assertTrue(compose.onAllNodesWithText("Neun").fetchSemanticsNodes().isEmpty())
        shot("60_schnellstart")

        // Kachel: wechselt, der bisherige Abschnitt endet
        val first = runBlocking { repo.getRunning()!!.id }
        compose.onNodeWithText("Drei").performScrollTo().performClick()
        compose.waitUntil(5_000) { runningProjectName() == "Drei" }
        assertNotNull(runBlocking { repo.getEntry(first)!!.entry.endEpochMs })

        // „Anderes Projekt“: Suche findet auch ältere Projekte
        compose.onNodeWithText("Anderes Projekt").performScrollTo().performClick()
        waitForText("Projekt wählen")
        compose.onNode(hasSetTextAction() and hasText("Suchen")).performTextInput("zeh")
        waitForText("Zehn")
        compose.onAllNodesWithText("Zehn").onFirst().performClick()
        compose.waitUntil(5_000) { runningProjectName() == "Zehn" }

        // „Neues Projekt“: Knopf ist immer da; den Projekt-Dialog selbst kann das Testwerkzeug nicht
        // bedienen (wird nie „idle“), deshalb Anlegen und Wechseln direkt.
        compose.onNodeWithText("Neues Projekt").performScrollTo()
        runBlocking { repo.createProjectAndStart(ProjectEntity(id = "", name = " Brandneu ", color = ProjectColors[0])) }
        assertEquals("Brandneu", runningProjectName())
        assertEquals(1, runBlocking { repo.getRange(0, Long.MAX_VALUE).count { it.entry.endEpochMs == null } })
    }
}
