package app.tikr.tmetric

import androidx.test.core.app.ApplicationProvider
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.ui.TestApp
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** #34: TMetric-Projektliste täglich neu laden. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class TMetricProjectRefreshTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    private fun connector(config: TMetricConfig, enabled: Boolean = true) = ConnectorEntity(
        id = "tm", name = "TMetric", type = ConnectorType.TMETRIC.name, enabled = enabled,
        configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), config), createdAt = 0,
    )

    @Test
    fun onlyForConfiguredConnectionWithMappedProjects() {
        val ok = TMetricConfig(token = "t", accountId = 7, projectMap = mapOf("p1" to 1L))
        assertNotNull(TMetricProjectRefresh.configFor(listOf(connector(ok))))
        assertNull(TMetricProjectRefresh.configFor(listOf(connector(ok, enabled = false))))
        assertNull(TMetricProjectRefresh.configFor(listOf(connector(ok.copy(projectMap = emptyMap())))))
        assertNull(TMetricProjectRefresh.configFor(listOf(connector(ok.copy(token = "")))))
        assertNull(TMetricProjectRefresh.configFor(emptyList()))
    }

    @Test
    fun refreshesOnlyWhenListIsOld() = runBlocking {
        val server = MockWebServer()
        repeat(2) { server.enqueue(MockResponse().setBody("""[{"id":1,"name":"Website","status":"active"}]""")) }
        server.start()
        try {
            val config = TMetricConfig(token = "t", accountId = 4711, projectMap = mapOf("p1" to 1L))
            val base = server.url("/").toString().removeSuffix("/")
            assertTrue(TMetricProjectRefresh.refresh(app, config, base))
            assertEquals(listOf("Website"), TMetricProjectCache.get(app, 4711)?.map { it.name })
            // Gerade geladen: keine weitere Abfrage.
            assertFalse(TMetricProjectRefresh.refresh(app, config, base))
            assertEquals(1, server.requestCount)
            assertEquals("/accounts/4711/timeentries/projects", server.takeRequest().path)
        } finally {
            server.shutdown()
        }
    }
}
