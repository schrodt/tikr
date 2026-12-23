package app.tikr.report

import android.content.Intent
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.ui.MainActivity
import app.tikr.ui.TestApp
import app.tikr.ui.reportBody
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "de-w411dp-h891dp-xxhdpi")
class ReportTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    @Test
    fun errorTextsBecomeFixedCategories() {
        assertEquals("HTTP 401", errorKind("HTTP 401: Unauthorized for https://cloud.example.org/anna"))
        assertEquals("DNS", errorKind("Unable to resolve host \"cloud.example.org\""))
        assertEquals("cleartext blocked", errorKind("CLEARTEXT communication to 10.0.0.5 not permitted"))
        assertEquals("other", errorKind("Projekt Geheimplan unbekannt"))
        assertNull(errorKind(null))
    }

    @Test
    fun diagnosticsContainNoNamesAddressesOrSecrets() = runBlocking {
        val repo = app.container.repository
        repo.saveClient(ClientEntity(id = "c1", name = "Kunde Geheim"))
        repo.saveProject(ProjectEntity(id = "p1", name = "Projekt Geheim", clientId = "c1", color = 0xFF2563EB))
        repo.saveConnector(
            ConnectorEntity(
                id = "w1", name = "Mein geheimer Hook", type = "WEBHOOK", createdAt = 0,
                configJson = """{"url":"https://geheim.example.org/hook","token":"abc123"}""",
            ),
        )
        val report = diagnostics(app, app.container)
        assertTrue(report, "projects=1 clients=1" in report)
        assertTrue(report, "- WEBHOOK enabled=true" in report)
        listOf("Geheim", "geheim", "example.org", "abc123").forEach { assertFalse("$it in $report", it in report) }
    }

    @Test
    fun bodyContainsDiagnosticsOnlyWhenAttached() {
        assertTrue("entries=3" in reportBody("Frage", "tikr 1", "tikr 1\nentries=3", null))
        assertFalse("entries=3" in reportBody("Frage", "tikr 1", null, null))
        assertTrue("Trace" in reportBody("Frage", "tikr 1", null, "Trace"))
    }

    @Test
    fun aboutOpensMailToSupport() {
        fun waitFor(text: String) =
            compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        waitFor("Kommen")
        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        waitFor("Über tikr")
        compose.onNodeWithText("Über tikr").performScrollTo().performClick()
        waitFor("Fehler melden")
        compose.onNodeWithText("Fehler melden").performScrollTo().performClick()
        waitFor("E-Mail öffnen")
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("connections=", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("E-Mail öffnen").performClick()
        val mail = shadowOf(compose.activity).nextStartedActivity
        assertEquals(Intent.ACTION_SENDTO, mail.action)
        assertEquals("mailto:$SUPPORT_EMAIL", mail.dataString)
        assertTrue("connections=" in mail.getStringExtra(Intent.EXTRA_TEXT)!!)
    }
}
