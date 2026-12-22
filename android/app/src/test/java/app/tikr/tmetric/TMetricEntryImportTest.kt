package app.tikr.tmetric

import androidx.test.core.app.ApplicationProvider
import app.tikr.data.EntryDraft
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.ConnectorFactory
import app.tikr.integration.ConnectorType
import app.tikr.integration.DeliveryEngine
import app.tikr.integration.PayloadJson
import app.tikr.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Übernahme fertiger Einträge aus TMetric, gegen ein echtes Testkonto. Schreibt nur abgeschlossene Einträge
 * im November 2025 (keine laufenden Timer) und räumt diese Tage danach wieder ab.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class TMetricEntryImportTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val token = System.getenv("TMETRIC_TOKEN") ?: "proxy-injected"
    private val client = TMetricClient(ConnectorFactory.sharedHttpClient, token)
    private val zone = ZoneId.of("Europe/Berlin")
    /** Andere Tage als in [TMetricIntegrationTest]: Beide räumen im selben Testkonto auf und laufen teils gleichzeitig. */
    private val days = (10..14).map { LocalDate.of(2025, 11, it) }
    private var accountId = 0L

    @Before fun requireAccount() {
        val user = runCatching { runBlocking { client.user() } }.getOrNull()
        assumeTrue("Kein TMetric-Konto erreichbar", user != null)
        accountId = user!!.activeAccountId
        cleanup()
    }

    @After fun cleanup() {
        if (accountId == 0L) return
        runBlocking { client.entries(accountId, days.first(), days.last()).forEach { client.delete(accountId, it.id) } }
    }

    private fun ms(t: String) = LocalDateTime.parse(t).atZone(zone).toInstant().toEpochMilli()

    private suspend fun remote(day: LocalDate) =
        client.entries(accountId, day).sortedBy { it.start }.map { "${it.start.toLocalTime()}-${it.end?.toLocalTime()} ${it.note}" }

    private suspend fun drain() {
        val engine = DeliveryEngine(app.container.database.integrationDao(), { ConnectorFactory.create(app, it) })
        repeat(5) { if (engine.runOnce() == null) return }
        error("Zustellung offen: " + app.container.database.integrationDao().getPending().map { it.delivery.lastError })
    }

    @Test
    fun importEntriesKeepsThemLinked() = runBlocking {
        val repo = app.container.repository
        val tmProject = client.projects(accountId).first { it.active }
        repo.saveConnector(
            ConnectorEntity(
                id = "tm", name = "TMetric", type = ConnectorType.TMETRIC.name,
                configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), TMetricConfig(token, accountId, "Test", timeZone = zone.id)),
                eventFilter = "", createdAt = 0,
            ),
        )

        // In TMetric erfasst
        client.create(accountId, Slot("2025-11-10T09:00:00", "2025-11-10T10:00:00"), "imp-A", tmProject.id, listOf("tikr-test"), true)
        client.create(accountId, Slot("2025-11-10T11:00:00", "2025-11-10T12:00:00"), "imp-B", null, emptyList(), false)
        client.create(accountId, Slot("2025-11-11T09:00:00", "2025-11-11T10:30:00"), "imp-C", tmProject.id, emptyList(), true)
        // In tikr erfasst und übertragen: kennt tikr schon
        repo.saveEntry(EntryDraft(startEpochMs = ms("2025-11-12T08:00:00"), endEpochMs = ms("2025-11-12T09:00:00"), note = "aus tikr"))
        // Nur in tikr (nicht übertragen), überschneidet sich mit C
        repo.saveEntry(
            EntryDraft(startEpochMs = ms("2025-11-11T10:00:00"), endEpochMs = ms("2025-11-11T11:00:00"), note = "nur lokal",
                sendToTMetric = false, setSendToTMetric = true),
        )
        drain()
        val before = client.entries(accountId, days.first(), days.last()).associate { it.note to it.id }
        assertEquals(setOf("imp-A", "imp-B", "imp-C", "aus tikr"), before.keys)

        val import = app.container.tmetricEntryImport
        val config = PayloadJson.decodeFromString(TMetricConfig.serializer(), repo.getConnector("tm")!!.configJson)
        val loaded = import.load("tm", config, days.first(), days.last())
        assertEquals(1, loaded.known)
        assertEquals(
            listOf("imp-A" to TMetricEntryImport.State.NEW, "imp-B" to TMetricEntryImport.State.NEW, "imp-C" to TMetricEntryImport.State.OVERLAP),
            loaded.candidates.map { it.remote.note to it.state },
        )

        val (count, cfg) = import.apply("tm", loaded.zone, loaded.candidates.map { it.remote })
        assertEquals(3, count)
        // Projekt angelegt und zugeordnet
        val project = repo.observeProjects().first().single { it.project.name == tmProject.name }
        assertEquals(tmProject.id, cfg.projectMap[project.project.id])
        val local = repo.getRange(ms("2025-11-10T00:00:00"), ms("2025-11-15T00:00:00")).associateBy { it.entry.note }
        val a = local.getValue("imp-A")
        assertEquals(project.project.id, a.entry.projectId)
        assertEquals(ms("2025-11-10T09:00:00"), a.entry.startEpochMs)
        assertEquals(listOf("tikr-test"), a.tags.map { it.name })
        assertTrue(a.entry.billable)
        assertEquals(null, local.getValue("imp-B").entry.projectId)

        // Die Übernahme schreibt nichts zurück: gleiche Einträge, gleiche IDs in TMetric
        drain()
        assertEquals(before, client.entries(accountId, days.first(), days.last()).associate { it.note to it.id })

        // Ein zweites Laden bietet nichts mehr an
        val again = import.load("tm", cfg, days.first(), days.last())
        assertTrue(again.candidates.isEmpty())
        assertEquals(4, again.known)

        // Ändern in tikr ersetzt genau den verknüpften Eintrag
        repo.saveEntry(
            EntryDraft(id = a.entry.id, projectId = a.entry.projectId, startEpochMs = a.entry.startEpochMs, endEpochMs = a.entry.endEpochMs,
                note = "imp-A geändert", tagNames = listOf("tikr-test"), billable = true),
        )
        drain()
        assertEquals(listOf("09:00-10:00 imp-A geändert", "11:00-12:00 imp-B"), remote(days[0]))

        // Löschen in tikr löscht in TMetric
        repo.deleteEntry(local.getValue("imp-B").entry.id)
        drain()
        assertEquals(listOf("09:00-10:00 imp-A geändert"), remote(days[0]))
        assertNotNull(client.entries(accountId, days[1]).singleOrNull { it.note == "imp-C" })
    }
}
