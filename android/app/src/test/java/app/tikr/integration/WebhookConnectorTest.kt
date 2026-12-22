package app.tikr.integration

import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class WebhookConnectorTest {
    private lateinit var server: MockWebServer

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    private fun connector(config: WebhookConfig) =
        WebhookConnector(config.copy(url = server.url("/").toString().trimEnd('/') + config.url.ifEmpty { "/hook" }), OkHttpClient(),
            clock = { 1_700_000_000_000 })

    @Test
    fun sendsFullEventWithAuthAndSignature() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(200))
        val result = connector(WebhookConfig(bearerToken = "tok", hmacSecret = "geheim",
            headers = mapOf("X-Projekt" to "{{entry.project_name}}"))).deliver(Fixtures.event())
        assertEquals(DeliveryResult.Success, result)
        val req = server.takeRequest()
        val body = req.body.readUtf8()
        assertEquals("POST", req.method)
        assertEquals("Bearer tok", req.getHeader("Authorization"))
        assertEquals("ev1", req.getHeader("Idempotency-Key"))
        assertEquals("Website", req.getHeader("X-Projekt"))
        assertEquals("1700000000", req.getHeader("X-ZE-Timestamp"))
        assertEquals("sha256=" + WebhookConnector.hmacSha256("geheim", "1700000000.$body"), req.getHeader("X-ZE-Signature"))
        assertTrue(body.contains("\"event\":\"entry.created\""))
    }

    @Test
    fun classifiesErrors() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(503))
        server.enqueue(MockResponse().setResponseCode(401).setBody("nope"))
        val c = connector(WebhookConfig())
        assertTrue(c.deliver(Fixtures.event()) is DeliveryResult.Retry)
        val fatal = c.deliver(Fixtures.event())
        assertTrue(fatal is DeliveryResult.Fatal && fatal.message.contains("401"))
    }

    @Test
    fun templateBodyAndGetWithoutBody() = runBlocking {
        server.enqueue(MockResponse())
        server.enqueue(MockResponse())
        connector(WebhookConfig(contentType = "application/x-www-form-urlencoded",
            bodyTemplate = "note={{entry.note}}&m={{entry.duration_minutes}}")).deliver(Fixtures.event())
        assertEquals("note=Konzept+%22Startseite%22%3B+Teil+1&m=110", server.takeRequest().body.readUtf8())

        connector(WebhookConfig(url = "/e/{{entry.id}}?p={{entry.project_name}}", method = "GET")).deliver(Fixtures.event())
        val get = server.takeRequest()
        assertEquals("GET", get.method)
        assertEquals("/e/e1?p=Website", get.path)
        assertEquals(0L, get.bodySize)
    }

    @Test
    fun invalidUrlIsFatal() = runBlocking {
        val r = WebhookConnector(WebhookConfig(url = "kein-url"), OkHttpClient()).deliver(Fixtures.event())
        assertTrue(r is DeliveryResult.Fatal)
    }

    @Test
    fun redirectThatDropsTheBodyIsAnError() = runBlocking {
        fun redirect(code: Int) {
            server.enqueue(MockResponse().setResponseCode(code).setHeader("Location", "/neu?key=geheim"))
            server.enqueue(MockResponse().setResponseCode(200).setBody("<html>"))
        }
        for (code in listOf(301, 302)) {
            redirect(code)
            val lost = connector(WebhookConfig()).deliver(Fixtures.event())
            assertTrue("$code: $lost", lost is DeliveryResult.Fatal && lost.message.contains("/neu") && !lost.message.contains("geheim"))
        }
        // 303: verarbeitet, Antwort liegt woanders. 307/308: Inhalt kommt am Ziel an.
        for (code in listOf(303, 307, 308)) {
            redirect(code)
            assertEquals("$code", DeliveryResult.Success, connector(WebhookConfig()).deliver(Fixtures.event()))
        }
        // Ein reiner Abruf verliert nichts.
        redirect(301)
        assertEquals(DeliveryResult.Success, connector(WebhookConfig(method = "GET")).deliver(Fixtures.event()))
    }
}
