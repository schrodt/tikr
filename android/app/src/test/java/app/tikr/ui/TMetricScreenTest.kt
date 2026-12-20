package app.tikr.ui

import android.graphics.Bitmap
import androidx.compose.ui.semantics.getOrNull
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
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.ConnectorFactory
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.tmetric.TMetricClient
import app.tikr.tmetric.TMetricConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** TMetric einrichten wie ein Mensch; braucht ein erreichbares TMetric-Testkonto (siehe TMetricIntegrationTest). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TMetricScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val token = System.getenv("TMETRIC_TOKEN") ?: "proxy-injected"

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
        compose.waitUntil(60_000) { compose.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun setUpTMetric() {
        val user = runCatching { runBlocking { TMetricClient(ConnectorFactory.sharedHttpClient, token).user() } }.getOrNull()
        assumeTrue(user != null)
        runBlocking {
            app.container.repository.findOrCreateProject("Sample Project")
            app.container.repository.findOrCreateProject("Interne Besprechungen")
        }

        waitForText("Kommen")
        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        compose.onNodeWithText("Verbindungen").performClick()
        compose.onNodeWithText("TMetric").performScrollTo().performClick()
        waitForText("API-Token")
        compose.onNode(hasSetTextAction() and hasText("API-Token")).performTextInput(token)
        compose.onNodeWithText("Verbinden").performClick()
        waitForText("Konto:", substring = true)
        waitForText("Automatisch: Sample Project")
        // „Interne Besprechungen“ gibt es in TMetric nicht: Hinweis oben
        waitForText("1 Projekt ohne TMetric-Projekt")
        shot("29_tmetric_ohne_gegenstueck")
        // Internes Projekt von der Übertragung ausnehmen
        compose.onNodeWithText("Kein TMetric-Projekt", substring = true).performScrollTo().performClick()
        compose.onNodeWithText("Nicht übertragen").performClick()
        compose.waitUntil(5_000) { compose.onAllNodesWithText("ohne TMetric-Projekt", substring = true).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Erweitert").performScrollTo().performClick()
        waitForText("Einträge ohne Projekt übertragen")
        waitForText("Projekte ohne TMetric-Gegenstück übertragen")
        compose.onNodeWithText("Nicht übertragen").performScrollTo()
        shot("30_tmetric")
        compose.onNodeWithText("Speichern").performScrollTo().performClick()
        compose.waitUntil(30_000) { runBlocking { app.container.repository.getConnector("x") } == null }
        waitForText("Verbindungen")
        val saved = runBlocking { app.container.database.integrationDao().getEnabledConnectors() }.single()
        assertEquals(ConnectorType.TMETRIC.name, saved.type)
        val internal = runBlocking { app.container.repository.findProject("Interne Besprechungen") }!!
        val config = PayloadJson.decodeFromString(TMetricConfig.serializer(), saved.configJson)
        assertEquals(setOf(internal.id), config.excludedProjects)
        shot("31_tmetric_gespeichert")
    }

    @Test
    fun importProjectsFromTMetric() {
        val user = runCatching { runBlocking { TMetricClient(ConnectorFactory.sharedHttpClient, token).user() } }.getOrNull()
        assumeTrue(user != null)
        runBlocking { app.container.repository.findOrCreateProject("Sample Project") }

        waitForText("Kommen")
        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        compose.onNodeWithText("Verbindungen").performClick()
        compose.onNodeWithText("TMetric").performScrollTo().performClick()
        waitForText("API-Token")
        compose.onNode(hasSetTextAction() and hasText("API-Token")).performTextInput(token)
        compose.onNodeWithText("Verbinden").performClick()
        waitForText("Projekte aus TMetric übernehmen", substring = true)
        compose.onNodeWithText("Projekte aus TMetric übernehmen", substring = true).performScrollTo().performClick()
        waitForText("bereits vorhanden", substring = true)
        shot("32_tmetric_import")
        // Anzahl hängt davon ab, welche Projekte im Testkonto gerade existieren.
        compose.onNode(
            androidx.compose.ui.test.SemanticsMatcher("Knopf „N übernehmen“") { node ->
                node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)
                    ?.any { Regex("\\d+ übernehmen").matches(it.text) } == true
            },
        ).performScrollTo().performClick()
        waitForText("Alle TMetric-Projekte sind vorhanden")
        val imported = runBlocking { app.container.repository.findProject("Expensive Project") }!!
        // Die Bestätigung unten kann den Speichern-Knopf verdecken: erst abwarten, bis sie weg ist.
        compose.waitUntil(15_000) { compose.onAllNodesWithText("übernommen", substring = true).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Speichern").performScrollTo().performClick()
        compose.waitUntil(60_000) { runBlocking { app.container.database.integrationDao().getEnabledConnectors() }.isNotEmpty() }
        val saved = runBlocking { app.container.database.integrationDao().getEnabledConnectors() }.single()
        val config = PayloadJson.decodeFromString(TMetricConfig.serializer(), saved.configJson)
        val remoteId = runBlocking {
            TMetricClient(ConnectorFactory.sharedHttpClient, token).projects(config.accountId).single { it.name == "Expensive Project" }.id
        }
        assertEquals(remoteId, config.projectMap[imported.id])
        val withClient = runBlocking { app.container.repository.observeProjects().first() }.single { it.project.id == imported.id }
        assertEquals("Sample Client", withClient.client?.name)
        assertEquals(1, runBlocking { app.container.repository.observeProjects().first() }.count { it.project.name == "Sample Project" })
    }

    @Test
    fun entryImportCardLoads() {
        val client = TMetricClient(ConnectorFactory.sharedHttpClient, token)
        val user = runCatching { runBlocking { client.user() } }.getOrNull()
        assumeTrue(user != null)
        runBlocking {
            app.container.repository.saveConnector(
                ConnectorEntity(
                    id = "tm", name = "TMetric", type = ConnectorType.TMETRIC.name,
                    configJson = PayloadJson.encodeToString(
                        TMetricConfig.serializer(), TMetricConfig(token, user!!.activeAccountId, "Test", timeZone = "Europe/Berlin"),
                    ),
                    eventFilter = "", createdAt = 0,
                ),
            )
        }
        waitForText("Kommen")
        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        compose.onNodeWithText("Verbindungen").performClick()
        compose.onNodeWithText("TMetric").performScrollTo().performClick()
        waitForText("Einträge aus TMetric übernehmen")
        compose.onNodeWithText("Einträge aus TMetric übernehmen").performScrollTo().performClick()
        compose.onNodeWithText("Letzte Woche").performScrollTo().performClick()
        compose.onNodeWithText("Laden").performScrollTo().performClick()
        // Nur lesend; was angezeigt wird, hängt vom Inhalt des Testkontos ab.
        val result = androidx.compose.ui.test.SemanticsMatcher("Ergebnis der Übernahme") { node ->
            node.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text)
                ?.any { Regex("^(Keine neuen Einträge|\\d+ neu)( · .*)?$").matches(it.text) } == true
        }
        compose.waitUntil(60_000) { compose.onAllNodes(result).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Schließen").performScrollTo()
        shot("35_tmetric_eintraege_import")
    }
}
