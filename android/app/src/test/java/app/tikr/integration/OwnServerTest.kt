package app.tikr.integration

import app.tikr.data.db.ConnectorEntity
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class OwnServerTest {
    private lateinit var server: MockWebServer
    private val http = OkHttpClient.Builder().readTimeout(2, TimeUnit.SECONDS).build()

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    private fun webhook(url: String) = ConnectorEntity(
        "w", "W", ConnectorType.WEBHOOK.name,
        configJson = PayloadJson.encodeToString(WebhookConfig.serializer(), WebhookConfig(url = url)), createdAt = 0,
    )

    @Test fun detectsOwnServerByPath() {
        assertTrue(OwnServer.isOwnServer(webhook("https://tikr.example.com/api/v1/events")))
        assertTrue(OwnServer.isOwnServer(webhook("http://192.168.1.20:8000/api/v1/events/")))
        assertFalse(OwnServer.isOwnServer(webhook("https://n8n.example.com/webhook/abc")))
        assertFalse(OwnServer.isOwnServer(webhook("https://tikr.example.com/api/v1/events").copy(type = ConnectorType.BROADCAST.name)))
    }

    @Test fun normalizesAddresses() {
        assertEquals("https://tikr.example.com", OwnServer.normalizeBase("tikr.example.com/"))
        assertEquals("http://10.0.0.5:8000", OwnServer.normalizeBase(" http://10.0.0.5:8000/api/v1/events "))
        assertEquals("https://a.b/sub/api/v1/events", OwnServer.eventsUrl("https://a.b/sub/"))
        assertEquals("a.b/sub", OwnServer.display("https://a.b/sub"))
        assertFalse(OwnServer.isValidBase(""))
        assertTrue(OwnServer.isValidBase("a.b"))
    }

    private fun base() = server.url("/").toString()

    @Test fun okWhenHealthAndTokenAccepted() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"status":"ok","version":"0.6.2","schema_version":3}"""))
        server.enqueue(MockResponse().setBody("[]"))
        assertEquals(OwnServer.Check.Ok("0.6.2"), OwnServer.check(http, base(), "secret"))
        assertEquals("/health", server.takeRequest().path)
        val auth = server.takeRequest()
        assertEquals("GET", auth.method)
        assertEquals("/api/v1/events?limit=1", auth.path)
        assertEquals("Bearer secret", auth.getHeader("Authorization"))
    }

    @Test fun tokenRejected() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"status":"ok","version":"0.6.2"}"""))
        server.enqueue(MockResponse().setResponseCode(401))
        assertEquals(OwnServer.Check.TokenRejected("0.6.2"), OwnServer.check(http, base(), "wrong"))
    }

    @Test fun otherServiceIsNotTikr() = runBlocking {
        server.enqueue(MockResponse().setBody("<html>Hello</html>"))
        assertEquals(OwnServer.Check.NotTikr, OwnServer.check(http, base(), "x"))
        server.enqueue(MockResponse().setResponseCode(404))
        assertEquals(OwnServer.Check.NotTikr, OwnServer.check(http, base(), "x"))
    }

    @Test fun unreachable() = runBlocking {
        val url = base()
        server.shutdown()
        assertTrue(OwnServer.check(http, url, "x") is OwnServer.Check.Unreachable)
    }
}
