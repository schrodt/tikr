package app.tikr.overview

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.EntryDraft
import app.tikr.data.SettingsStore
import app.tikr.data.TimeRepository
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.ConnectorType
import app.tikr.integration.DeliveryResult
import app.tikr.integration.EventDto
import app.tikr.integration.PayloadJson
import app.tikr.integration.Targets
import app.tikr.tmetric.TMetricConfig
import app.tikr.ui.TestApp
import kotlinx.coroutines.flow.first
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
import java.time.LocalDate

/** Projektübersicht (#57–#60): Liste, geteilte Projekte, was gesendet wird. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class OverviewTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: TimeRepository
    private lateinit var store: OverviewStore
    private lateinit var server: MockWebServer
    private lateinit var sync: OverviewSync

    private val listJson = """{
        "projects":[{"number":"26P9999","name":"Example project","client":"Example customer","active":true,
          "lines":[{"id":"26P9999-1","name":"Consulting","active":true},{"id":"26P9999-2","name":"Design","active":true}]},
          {"number":"26P1111","name":"Single","lines":[{"id":"26P1111-1","name":"Only"}],"defaultType":"sales"}],
        "types":[{"id":"customer","labels":{"de":"Kunde","en":"Customer"}},{"id":"sales","labels":{"de":"Vertrieb"}},
          {"id":"internal","labels":{"en":"Internal"},"withoutProject":true}],
        "defaultType":"customer","daysOff":["2027-01-01"],"unknown":1}"""

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        store = OverviewStore(ctx).apply { clear() }
        repo = TimeRepository(db, SettingsStore(ctx), "test", {}, overviewList = { store.list.value })
        server = MockWebServer().apply { start() }
        sync = OverviewSync(repo, store, OkHttpClient())
    }

    @After fun tearDown() {
        db.close()
        server.shutdown()
        store.clear()
    }

    private fun config(person: String = "alex") =
        OverviewConfig(server.url("/api").toString().replace(server.hostName, "127.0.0.1"), "key", person)

    private fun overview(person: String = "alex") = ConnectorEntity(
        id = "ov", name = "Overview", type = ConnectorType.PROJECT_OVERVIEW.name,
        configJson = PayloadJson.encodeToString(OverviewConfig.serializer(), config(person)), createdAt = 0,
    )

    private val tmetric = ConnectorEntity(
        id = "tm", name = "TMetric", type = ConnectorType.TMETRIC.name,
        configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), TMetricConfig("t", 1, "Test")), createdAt = 0,
    )

    private suspend fun load() {
        server.enqueue(MockResponse().setBody(listJson))
        repo.saveConnector(overview())
        sync.refresh()
    }

    private suspend fun queued(connector: String) = db.integrationDao().getPending()
        .filter { it.delivery.connectorId == connector }
        .map { PayloadJson.decodeFromString(EventDto.serializer(), it.payloadJson) }

    private suspend fun project(number: String) =
        repo.observeProjects().first().single { it.project.externalRef == "overview:$number" }

    private fun body(event: EventDto) = OverviewConnector(config(), OverviewClient(OkHttpClient(), config())).body(event).toString()

    @Test
    fun loadsSharedProjectsAndDaysOff() = runBlocking {
        load()
        val request = server.takeRequest()
        assertEquals("/api/projects", request.path)
        assertEquals("Bearer key", request.getHeader("Authorization"))
        val p = project("26P9999")
        assertEquals("Example project", p.project.name)
        assertEquals("Example customer", p.client?.name)
        assertEquals(setOf(LocalDate.of(2027, 1, 1)), repo.daysOff())
        // Von Hand entfernt bleibt entfernt, auch wenn die Liste den Tag weiter nennt.
        repo.setDayOff(LocalDate.of(2027, 1, 1), false)
        sync.apply(store.list.value!!)
        assertTrue(repo.daysOff().isEmpty())
        // Nicht mehr aktiv oder nicht mehr genannt: nicht mehr wählbar.
        sync.apply(OverviewList(projects = listOf(OverviewProject("26P9999", "Example project", active = false))))
        assertTrue(project("26P9999").project.archived)
        assertTrue(project("26P1111").project.archived)
    }

    @Test
    fun onlySharedProjectsReachTheOverviewAndTMetricOnlyWhenChosen() = runBlocking {
        load()
        repo.saveConnector(tmetric)
        val shared = project("26P9999").project
        val garden = repo.findOrCreateProject("Garten")
        fun draft(id: String?, projectId: String?) =
            EntryDraft(id = id, projectId = projectId, startEpochMs = 0, endEpochMs = 1_800_000)
        val own = repo.saveEntry(draft(null, garden.id))
        val work = repo.saveEntry(draft(null, shared.id))
        repo.saveEntry(draft(null, null))
        assertEquals(listOf(work), queued("ov").map { it.entry!!.id })
        assertFalse(queued("tm").any { it.entry!!.id == work })
        // Art und (bei mehreren Positionen keine) Position sind gesetzt.
        val sent = body(queued("ov").single())
        assertTrue(sent, sent.contains("\"project\":\"26P9999\"") && sent.contains("\"type\":\"customer\""))
        assertTrue(sent, sent.contains("\"line\":null") && sent.contains("\"person\":\"alex\""))
        assertFalse(sent, sent.contains("hourly") || sent.contains("Example customer"))

        // Umhängen: hin als Änderung, zurück als Löschung ohne Namen.
        repo.saveEntry(draft(own, shared.id))
        assertEquals("entry.updated", queued("ov").last().event)
        repo.saveEntry(draft(own, garden.id))
        val gone = queued("ov").last()
        assertEquals("entry.deleted", gone.event)
        assertFalse(body(gone), body(gone).contains("Garten"))

        // Angehakt geht das geteilte Projekt auch an TMetric, die Übersicht lässt sich nicht abwählen.
        val dir = repo.projectDirectory()
        assertTrue(Targets.includesProject(Targets.withProject(tmetric, shared.id, true, dir), shared.id, dir))
        assertTrue(Targets.includesProject(Targets.withProject(overview(), shared.id, false, dir), shared.id, dir))
    }

    @Test
    fun linesAndTypesFollowTheProject() = runBlocking {
        load()
        val single = project("26P1111").project
        val id = repo.startTimer(single.id)
        var e = repo.getEntry(id)!!.entry
        assertEquals("26P1111-1", e.orderLine)
        assertEquals("sales", e.timeType)
        repo.setOverviewFields(id, "26P1111-1", "travel")
        assertEquals("travel", repo.getEntry(id)!!.entry.timeType)
        // Eigenes Projekt: weder Position noch Art.
        repo.saveEntry(EntryDraft(id = id, projectId = repo.findOrCreateProject("Garten").id, startEpochMs = 0, endEpochMs = 120_000))
        e = repo.getEntry(id)!!.entry
        assertEquals(null, e.orderLine)
        assertEquals(null, e.timeType)
        // Ohne Projekt nur Arten, die das erlauben; die kommen auch an.
        repo.saveEntry(EntryDraft(id = id, startEpochMs = 0, endEpochMs = 120_000, timeType = "customer", setOverview = true))
        assertEquals(null, repo.getEntry(id)!!.entry.timeType)
        repo.saveEntry(EntryDraft(id = id, startEpochMs = 0, endEpochMs = 120_000, timeType = "internal", setOverview = true))
        assertTrue(body(queued("ov").last()).contains("\"type\":\"internal\""))
        assertEquals("Vertrieb", store.list.value!!.type("sales")!!.label("de"))
        assertEquals("Customer", store.list.value!!.type("customer")!!.label("fr"))
        assertEquals("travel", OverviewType("travel").label("de"))
    }

    @Test
    fun nothingIsSentWithoutPersonAndErrorsAreClassified() = runBlocking {
        load()
        repo.saveEntry(EntryDraft(projectId = project("26P9999").project.id, startEpochMs = 0, endEpochMs = 120_000))
        val event = queued("ov").single()
        server.takeRequest()
        val without = OverviewConnector(config(""), OverviewClient(OkHttpClient(), config("")))
        assertTrue(without.deliver(event) is DeliveryResult.Retry)
        assertEquals(1, server.requestCount)
        val connector = OverviewConnector(config(), OverviewClient(OkHttpClient(), config()))
        server.enqueue(MockResponse().setResponseCode(200))
        assertEquals(DeliveryResult.Success, connector.deliver(event))
        assertEquals("/api/events", server.takeRequest().path)
        server.enqueue(MockResponse().setResponseCode(401))
        assertTrue(connector.deliver(event) is DeliveryResult.Fatal)
        server.enqueue(MockResponse().setResponseCode(503))
        assertTrue(connector.deliver(event) is DeliveryResult.Retry)
        assertFalse(OverviewClient.allowed("http://example.invalid/api"))
    }

    @Test
    fun unexpectedAnswersAndRedirectsKeepTheProjects() = runBlocking {
        load()
        for (response in listOf(
            MockResponse().setBody("""{"error":"maintenance"}"""),
            MockResponse().setResponseCode(302).setHeader("Location", "/login"),
        )) {
            server.enqueue(response)
            assertTrue(runCatching { sync.refresh() }.exceptionOrNull() is OverviewException)
            assertFalse(project("26P9999").project.archived)
            assertEquals(2, store.list.value!!.projects.size)
        }
        repo.saveEntry(EntryDraft(projectId = project("26P9999").project.id, startEpochMs = 0, endEpochMs = 120_000))
        server.enqueue(MockResponse().setResponseCode(301).setHeader("Location", "/neu"))
        val result = OverviewConnector(config(), OverviewClient(OkHttpClient(), config())).deliver(queued("ov").single())
        assertTrue(result is DeliveryResult.Fatal && result.message.contains("/neu"))
        // Ausdrücklich leer heißt: keine geteilten Projekte mehr.
        server.enqueue(MockResponse().setBody("""{"projects":[]}"""))
        sync.refresh()
        assertTrue(project("26P9999").project.archived)
    }

    @Test
    fun onlyTheOverviewThatProvidesTheListGetsTimes() = runBlocking {
        load()
        repo.saveConnector(overview().copy(id = "ov2", name = "A second one", createdAt = 1))
        val id = repo.saveEntry(EntryDraft(projectId = project("26P9999").project.id, startEpochMs = 0, endEpochMs = 120_000))
        assertEquals(listOf(id), queued("ov").map { it.entry!!.id })
        assertTrue(queued("ov2").isEmpty())
        assertEquals(0, repo.resendEntries("ov2", 0))
        assertEquals(1, repo.resendEntries("ov", 0))
    }
}
