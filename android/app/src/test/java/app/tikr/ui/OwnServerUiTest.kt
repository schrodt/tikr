package app.tikr.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.ConnectorType
import app.tikr.integration.OwnServer
import app.tikr.integration.PayloadJson
import app.tikr.integration.WebhookConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** #26: eigener Server als eigener Punkt unter „Verbindungen“, mehrere Server möglich. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class OwnServerUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private lateinit var server: MockWebServer

    @Before fun setUp() {
        server = MockWebServer().apply {
            dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest) = when {
                    request.path == "/health" -> MockResponse().setBody("""{"status":"ok","version":"0.6.2","schema_version":3}""")
                    request.getHeader("Authorization") == "Bearer geheim" -> MockResponse().setBody("[]")
                    else -> MockResponse().setResponseCode(401)
                }
            }
            start()
        }
    }

    @After fun tearDown() { server.shutdown() }

    private fun waitForText(text: String, substring: Boolean = false) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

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

    private fun webhook(id: String, name: String, url: String) = ConnectorEntity(
        id, name, ConnectorType.WEBHOOK.name,
        configJson = PayloadJson.encodeToString(WebhookConfig.serializer(), WebhookConfig(url = url, bearerToken = "alt", hmacSecret = "sig")),
        createdAt = 0,
    )

    @Test
    fun serversHaveTheirOwnPoint() {
        val base = server.url("/").toString().trimEnd('/')
        runBlocking {
            app.container.repository.saveConnector(webhook("buero", "Büro", "https://tikr.example.com/api/v1/events"))
            app.container.repository.saveConnector(webhook("n8n", "n8n", "https://n8n.example.com/webhook/1"))
        }
        waitForText("Kommen")
        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        compose.onNodeWithText("Verbindungen").performClick()
        waitForText("Eigener Server")
        // Der Server steht nicht mehr unter „Webhooks und Broadcasts“, die Zeile zeigt seine Adresse.
        waitForText("tikr.example.com")
        assertEquals(0, count("Büro"))
        waitForText("n8n")
        compose.onNodeWithText("Eigener Server").performClick()
        waitForText("tikr.example.com", substring = true)
        shot("63_eigener_server")

        // Zweiten Server anlegen und prüfen
        compose.onNodeWithText("Server hinzufügen").performScrollTo().performClick()
        waitForText("Adresse")
        compose.onNodeWithText("Name").performTextReplacement("Zuhause")
        compose.onNodeWithText("Adresse").performTextInput(base)
        compose.onNodeWithText("Token").performTextInput("falsch")
        compose.onNodeWithText("Verbindung testen").performClick()
        waitForText("aber das Token wurde abgelehnt", substring = true)
        compose.onNodeWithText("Token").performTextReplacement("geheim")
        compose.onNodeWithText("Verbindung testen").performClick()
        waitForText("Verbunden · Server-Version 0.6.2")
        shot("64_server_bearbeiten")
        compose.onNodeWithText("Speichern").performClick()
        waitForText("Zuhause")
        waitForText("Büro")

        val saved = runBlocking { app.container.repository.observeConnectors().first() }.first { it.name == "Zuhause" }
        val cfg = OwnServer.config(saved)!!
        assertEquals("$base/api/v1/events", cfg.url)
        assertEquals("geheim", cfg.bearerToken)

        // Vorhandenen Server öffnen: Server-Bildschirm, übrige Webhook-Einstellungen bleiben erhalten
        compose.onNodeWithText("Büro").performClick()
        waitForText("Verbindung testen")
        compose.onNodeWithText("Token").performTextReplacement("neu")
        compose.onNodeWithText("Speichern").performClick()
        waitForText("Zuhause")
        val buero = runBlocking { app.container.repository.getConnector("buero") }!!
        val bCfg = OwnServer.config(buero)!!
        assertEquals("neu", bCfg.bearerToken)
        assertEquals("sig", bCfg.hmacSecret)
        assertEquals("https://tikr.example.com/api/v1/events", bCfg.url)
    }
}
