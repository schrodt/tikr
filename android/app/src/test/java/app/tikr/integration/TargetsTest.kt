package app.tikr.integration

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.EntryDraft
import app.tikr.data.SettingsStore
import app.tikr.data.TimeRepository
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.RemoteLinkEntity
import app.tikr.data.db.TimeEntryEntity
import app.tikr.tmetric.TMetricConfig
import app.tikr.tmetric.TMetricLink
import app.tikr.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Ziele je Projekt (#55): welche Verbindung was bekommt und was beim Ändern passiert. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class TargetsTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: TimeRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = TimeRepository(db, SettingsStore(ctx), "test", {})
    }

    @After fun tearDown() = db.close()

    private fun webhook(id: String = "hook", events: String = "") = ConnectorEntity(
        id = id, name = id, type = ConnectorType.WEBHOOK.name,
        configJson = """{"url":"https://example.invalid/hook"}""", eventFilter = events, createdAt = 0,
    )

    private fun tmetric(config: TMetricConfig = TMetricConfig("t", 1, "Test")) = ConnectorEntity(
        id = "tm", name = "TMetric", type = ConnectorType.TMETRIC.name,
        configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), config), createdAt = 0,
    )

    private fun entry(projectId: String?, override: Boolean? = null, tm: Boolean? = null) = TimeEntryEntity(
        id = "e", projectId = projectId, startEpochMs = 0, endEpochMs = 1, createdAt = 0, updatedAt = 0, zoneId = "UTC",
        targetOverrides = override?.let { mapOf("hook" to it) }.orEmpty(), sendToTMetric = tm, billable = false,
    )

    @Test
    fun rules() {
        val all = webhook()
        assertTrue(Targets.sends(all, entry("p")))
        assertTrue(Targets.sends(all, entry(null)))
        val without = Targets.withProject(all, "p", false)
        assertFalse(Targets.sends(without, entry("p")))
        assertTrue(Targets.sends(without, entry("q")))
        assertTrue("Eigene Wahl des Eintrags geht vor", Targets.sends(without, entry("p", override = true)))
        assertFalse(Targets.sends(all, entry("p", override = false)))
        // Neue Projekte nicht: vorhandene behalten ihren Stand.
        val closed = Targets.withNewProjects(without, false, listOf("p", "q"))
        assertFalse(Targets.includesProject(closed, "p"))
        assertTrue(Targets.includesProject(closed, "q"))
        assertFalse(Targets.includesProject(closed, "neu"))
        assertTrue(Targets.includesProject(closed, null))
    }

    @Test
    fun tmetricRulesUseItsConfig() {
        val c = tmetric(TMetricConfig("t", 1, "Test", excludedProjects = setOf("privat"), sendWithoutProject = false))
        assertFalse(Targets.includesProject(c, "privat"))
        assertFalse(Targets.includesProject(c, null))
        assertTrue(Targets.includesProject(c, "arbeit"))
        assertTrue(Targets.includesProject(Targets.withProject(c, "privat", true), "privat"))
        assertFalse(Targets.sends(c, entry("arbeit", tm = false)))
        val closed = Targets.withNewProjects(c, false, listOf("arbeit", "privat"))
        assertTrue(Targets.includesProject(closed, "arbeit"))
        assertFalse(Targets.includesProject(closed, "neu"))
        // Im TMetric-Bildschirm wieder gewählt
        val off = Targets.withNewProjects(c, false, emptyList())
        val restored = Targets.reconcile(off, off.copy(configJson = tmetric().configJson))
        assertTrue(Targets.includesProject(restored, "privat"))
    }

    private suspend fun events(connectorId: String) = db.integrationDao().getPending()
        .filter { it.delivery.connectorId == connectorId }.map { it.type }

    private suspend fun finished(projectId: String?, start: Long) =
        repo.saveEntry(EntryDraft(projectId = projectId, startEpochMs = start, endEpochMs = start + 3_600_000))

    @Test
    fun checkingAProjectWithoutCounterpartSendsIt() = runBlocking {
        val p = repo.findOrCreateProject("Garten")
        repo.saveConnector(tmetric(TMetricConfig("t", 1, "Test", sendUnmatched = false)))
        val id = finished(p.id, 1000)
        val old = repo.getConnector("tm")!!
        val local = repo.observeProjects().first()
        fun config(c: ConnectorEntity) =
            PayloadJson.decodeFromString(TMetricConfig.serializer(), c.configJson).withUnmatched(local, emptyList())
        assertFalse(config(old).shouldSend(p.id, null))

        val next = Targets.withoutCounterpart(old, p.id, true)
        assertTrue(config(next).shouldSend(p.id, null))
        val step = repo.planTargetChange(old, next).single()
        assertFalse(step.remove)
        assertEquals(listOf(id), step.entryIds)
        assertTrue(Targets.withoutCounterpart(next, p.id, false).let { !config(it).shouldSend(p.id, null) })
    }

    @Test
    fun excludedProjectIsNotSentAndSettingsKeepRules() = runBlocking {
        val p = repo.findOrCreateProject("Privat")
        repo.saveConnector(Targets.withProject(webhook("a"), p.id, false))
        repo.saveConnector(webhook("b"))
        finished(p.id, 0)
        assertTrue(events("a").isEmpty())
        assertEquals(listOf("entry.created"), events("b"))
        // Die Einstellungsseite baut die Verbindung neu auf; die Projektwahl bleibt.
        repo.saveConnector(webhook("a"))
        assertFalse(Targets.includesProject(repo.getConnector("a")!!, p.id))
    }

    @Test
    fun deselectAskThenRemoveOrKeep() = runBlocking {
        val p = repo.findOrCreateProject("Privat")
        repo.saveConnector(webhook())
        val id = finished(p.id, 1000)
        val old = repo.getConnector("hook")!!
        val next = Targets.withProject(old, p.id, false)
        val step = repo.planTargetChange(old, next).single()
        assertTrue(step.remove)
        assertTrue(step.reportOnly)
        assertEquals(listOf(id), step.entryIds)

        // Entfernen: noch nicht Zugestelltes entfällt, nur die Löschmeldung bleibt.
        repo.applyTargetChange(listOf(next), listOf(step))
        assertEquals(listOf("entry.deleted"), events("hook"))
        // Danach fasst tikr den Eintrag dort nicht mehr an.
        repo.deleteEntry(id)
        assertEquals(listOf("entry.deleted"), events("hook"))
    }

    @Test
    fun keepThereLeavesEntriesAlone() = runBlocking {
        val p = repo.findOrCreateProject("Privat")
        repo.saveConnector(webhook())
        val id = finished(p.id, 1000)
        val old = repo.getConnector("hook")!!
        val next = Targets.withProject(old, p.id, false)
        repo.applyTargetChange(listOf(next), emptyList())
        repo.deleteEntry(id)
        assertEquals(listOf("entry.created"), events("hook"))
    }

    @Test
    fun selectAgainSendsExistingOnlyWhenAsked() = runBlocking {
        val p = repo.findOrCreateProject("Privat")
        repo.saveConnector(Targets.withProject(webhook(), p.id, false))
        finished(p.id, 1000)
        val old = repo.getConnector("hook")!!
        val next = Targets.withProject(old, p.id, true)
        val step = repo.planTargetChange(old, next).single()
        assertFalse(step.remove)
        repo.applyTargetChange(listOf(next), emptyList())
        assertTrue(events("hook").isEmpty())
        repo.applyTargetChange(listOf(next), listOf(step))
        assertEquals(listOf("entry.updated"), events("hook"))
    }

    @Test
    fun movingAnEntryIntoAnExcludedProjectRemovesIt() = runBlocking {
        val work = repo.findOrCreateProject("Arbeit")
        val private = repo.findOrCreateProject("Privat")
        repo.saveConnector(Targets.withProject(webhook(), private.id, false))
        val id = finished(work.id, 1000)
        repo.saveEntry(EntryDraft(id = id, projectId = private.id, startEpochMs = 1000, endEpochMs = 3_601_000))
        assertEquals(listOf("entry.created", "entry.deleted"), events("hook"))
        // Die Löschmeldung verrät nichts über das abgewählte Projekt.
        val payload = db.integrationDao().getPending().last().payloadJson
        assertFalse(payload, payload.contains("Privat"))
    }

    @Test
    fun entriesImportedFromTMetricAreNeverRemovedThere() = runBlocking {
        val p = repo.findOrCreateProject("Privat")
        val own = finished(p.id, 1000)
        val imported = finished(p.id, 10_000_000)
        val never = finished(p.id, 20_000_000)
        repo.saveConnector(tmetric())
        fun link(id: String, value: TMetricLink) =
            RemoteLinkEntity("tm", id, PayloadJson.encodeToString(TMetricLink.serializer(), value), 0)
        db.integrationDao().upsertLink(link(own, TMetricLink()))
        db.integrationDao().upsertLink(link(imported, TMetricLink(imported = true)))
        val old = repo.getConnector("tm")!!
        val step = repo.planTargetChange(old, Targets.withProject(old, p.id, false)).single()
        assertEquals(listOf(own), step.entryIds)
        assertTrue(never !in step.entryIds)
    }
}
