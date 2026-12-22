package app.tikr.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.TargetStep
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Haken „Übertragen an“ und die Rückfragen (#55). Den Projekt-Dialog selbst kann das Testwerkzeug nicht
 * bedienen (Textfelder in Dialogfenstern), daher die Bausteine einzeln.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34], qualifiers = "de-w411dp-h891dp-xxhdpi")
class ProjectTargetsUiTest {
    @get:Rule val compose = createComposeRule()

    private val remove = TargetStep("hook", "Mein Webhook", remove = true, entryIds = listOf("a", "b"), sinceMs = 0, reportOnly = true)
    private val add = TargetStep("tm", "TMetric", remove = false, entryIds = listOf("c"), sinceMs = 0)

    @Test
    fun answersAreCollectedPerStep() {
        var confirmed: List<TargetStep>? = null
        compose.setContent { MaterialTheme { TargetChangeDialogs(listOf(remove, add), onCancel = {}, onDone = { confirmed = it }) } }
        compose.onNodeWithText("nur melden", substring = true).assertExists()
        compose.onNodeWithText("Dort entfernen").performClick()
        compose.onNodeWithText("Auch 1 vorhandenen Eintrag", substring = true).assertExists()
        compose.onNodeWithText("Nur künftige").performClick()
        compose.waitForIdle()
        assertEquals(listOf(remove), confirmed)
    }

    @Test
    fun removingIsNotOfferedWhenTheConnectionDoesNotAcceptIt() {
        compose.setContent {
            MaterialTheme { TargetChangeDialogs(listOf(remove.copy(canRemove = false)), onCancel = {}, onDone = {}) }
        }
        compose.onNodeWithText("Dort entfernen").assertDoesNotExist()
        compose.onNodeWithText("Dort belassen").assertExists()
    }

    @Test
    fun disabledConnectionsAreHidden() {
        val on = ConnectorEntity("hook", "Mein Webhook", "WEBHOOK", configJson = "{}", createdAt = 0)
        val off = on.copy(id = "alt", name = "Alter Webhook", enabled = false)
        compose.setContent { MaterialTheme { ProjectTargets(listOf(on, off), { true }) { _, _ -> } } }
        compose.onNodeWithText("Mein Webhook").assertExists()
        compose.onNodeWithText("Alter Webhook").assertDoesNotExist()
    }

    @Test
    fun sectionIsGoneWhenAllConnectionsAreDisabled() {
        val off = ConnectorEntity("alt", "Alter Webhook", "WEBHOOK", enabled = false, configJson = "{}", createdAt = 0)
        compose.setContent { MaterialTheme { ProjectTargets(listOf(off), { true }) { _, _ -> } } }
        compose.onNodeWithText("Übertragen an").assertDoesNotExist()
    }

    @Test
    fun checkboxReportsTheChange() {
        var change: Pair<String, Boolean>? = null
        val hook = ConnectorEntity("hook", "Mein Webhook", "WEBHOOK", configJson = "{}", createdAt = 0)
        compose.setContent { MaterialTheme { ProjectTargets(listOf(hook), { true }) { c, on -> change = c.id to on } } }
        compose.onNodeWithText("Mein Webhook").performClick()
        compose.waitForIdle()
        assertEquals("hook" to false, change)
    }
}
