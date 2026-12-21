package app.tikr.tmetric

import androidx.test.core.app.ApplicationProvider
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.ProjectWithClient
import app.tikr.health.ProblemTarget
import app.tikr.health.Problems
import app.tikr.integration.ConnectorFactory
import app.tikr.integration.ConnectorType
import app.tikr.integration.DeliveryResult
import app.tikr.integration.EntryDto
import app.tikr.integration.EventDto
import app.tikr.integration.ProjectDto
import app.tikr.nextcloud.NextcloudSettings
import app.tikr.ui.TestApp
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** #34: In TMetric archivierte Projekte erkennen und verständlich melden. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class TMetricArchivedTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    private fun local(id: String, name: String, archived: Boolean = false, client: String? = null) = ProjectWithClient(
        ProjectEntity(id = id, name = name, archived = archived, clientId = client?.let { "c-$it" }),
        client?.let { ClientEntity(id = "c-$it", name = it) },
    )

    @Test
    fun errorMessageForInactiveProject() {
        val body = """{"message":"'Website' project is not active."}"""
        assertTrue(TMetricClient.projectInactive(403, body))
        assertEquals("Projekt „Website“ ist in TMetric archiviert", TMetricClient.describe(403, body))
        assertFalse(TMetricClient.projectInactive(403, """{"message":"Access denied."}"""))
        assertEquals("Keine Berechtigung in TMetric (Access denied.)", TMetricClient.describe(403, """{"message":"Access denied."}"""))
        assertFalse(TMetricClient.projectInactive(400, body))
    }

    @Test
    fun archivedMappedOnlyForBookableListAndActiveLocalProjects() {
        val config = TMetricConfig(
            token = "t", accountId = 1, accountName = "A",
            projectMap = mapOf("p1" to 10L, "p2" to 20L, "p3" to 30L, "p4" to 40L),
            excludedProjects = setOf("p4"),
        )
        val localProjects = listOf(local("p1", "Website"), local("p2", "App"), local("p3", "Alt", archived = true), local("p4", "Privat"))
        val remote = listOf(TMetricProject(20, "App", null))
        assertEquals(listOf("p1"), config.archivedMapped(localProjects, remote).map { it.project.id })
        // Ohne bekannte Liste keine Vermutung.
        assertTrue(config.archivedMapped(localProjects, null).isEmpty())
    }

    @Test
    fun problemCardEntry() {
        val tm = ConnectorEntity(id = "tm", name = "TMetric", type = ConnectorType.TMETRIC.name, enabled = true, configJson = "{}", createdAt = 0)
        val problems = Problems.compute(
            now = 0, connectors = listOf(tm), stats = emptyList(), nextcloud = NextcloudSettings(), flags = emptyMap(),
            tmetricUnmatched = 0, crashed = false, tmetricArchived = listOf("Website"),
        )
        val p = problems.single { it.key == "tmetric.archived" }
        assertEquals("Projekt in TMetric archiviert: Website", p.text)
        assertEquals(ProblemTarget.TMETRIC, p.target)
        assertEquals("tm", p.connectorId)
    }

    @Test
    fun rejectedBookingRefreshesProjectListAndExplains() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/accounts/1/timeentries/projects") ->
                        MockResponse().setBody("""[{"id":20,"name":"App","status":"active"}]""")
                    request.method == "GET" && path.startsWith("/accounts/1/timeentries") -> MockResponse().setBody("[]")
                    request.method == "POST" -> MockResponse().setResponseCode(403).setBody("""{"message":"'Website' project is not active."}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val cached = mutableListOf<List<TMetricProject>>()
            val cache = object : TMetricConnector.ProjectCacheAccess {
                override fun stale(accountId: Long) = false
                override fun put(accountId: Long, projects: List<TMetricProject>) { cached += projects }
            }
            val config = TMetricConfig(token = "t", accountId = 1, accountName = "A", timeZone = "Europe/Berlin", projectMap = mapOf("p1" to 10L))
            val connector = TMetricConnector(
                "tm-archived", config, ConnectorFactory.sharedHttpClient, app.container.database.integrationDao(),
                baseUrl = server.url("/").toString().removeSuffix("/"), projectCache = cache,
            )
            val entry = EntryDto(
                id = "e1", start = "2026-12-01T09:00:00+01:00", end = "2026-12-01T10:00:00+01:00", timezone = "Europe/Berlin",
                localDate = "2026-12-01", breakSeconds = 0, durationSeconds = 3600, running = false, billable = true,
                note = "Test", tags = emptyList(), project = ProjectDto(id = "p1", name = "Website"),
                createdAt = "2026-12-01T09:00:00+01:00", updatedAt = "2026-12-01T10:00:00+01:00",
            )
            val r = connector.deliver(
                EventDto(eventId = "ev1", event = "entry.created", occurredAt = "2026-12-01T10:00:00+01:00", deviceId = "d", appVersion = "t", entry = entry),
            )
            assertEquals(DeliveryResult.Fatal("Projekt „Website“ ist in TMetric archiviert"), r)
            assertEquals(listOf(listOf(20L)), cached.map { l -> l.map { it.id } })
        } finally {
            server.shutdown()
        }
    }
}
