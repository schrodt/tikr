package app.zeiterfassung.tmetric

import androidx.test.core.app.ApplicationProvider
import app.zeiterfassung.data.EntryDraft
import app.zeiterfassung.data.db.ConnectorEntity
import app.zeiterfassung.integration.ConnectorFactory
import app.zeiterfassung.integration.ConnectorType
import app.zeiterfassung.integration.DeliveryEngine
import app.zeiterfassung.integration.PayloadJson
import app.zeiterfassung.ui.TestApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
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
 * Läuft gegen ein echtes TMetric-Konto, NUR ein Testkonto verwenden: der Test schreibt und löscht
 * Einträge im November 2025. Token über TMETRIC_TOKEN (oder einen Proxy, der es einsetzt);
 * ohne erreichbares Konto wird der Test übersprungen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class TMetricIntegrationTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val token = System.getenv("TMETRIC_TOKEN") ?: "proxy-injected"
    private val client = TMetricClient(ConnectorFactory.sharedHttpClient, token)
    private val zone = ZoneId.of("Europe/Berlin")
    private val days = listOf(LocalDate.of(2025, 11, 3), LocalDate.of(2025, 11, 4), LocalDate.of(2025, 11, 5))
    private var accountId = 0L

    @Before fun requireAccount() {
        val user = runCatching { runBlocking { client.user() } }.getOrNull()
        assumeTrue("Kein TMetric-Konto erreichbar", user != null)
        accountId = user!!.activeAccountId
        cleanup()
    }

    @After fun cleanup() {
        if (accountId == 0L) return
        runBlocking { days.forEach { d -> client.entries(accountId, d).forEach { client.delete(accountId, it.id) } } }
    }

    private fun ms(t: String) = LocalDateTime.parse(t).atZone(zone).toInstant().toEpochMilli()

    private suspend fun remote(day: LocalDate) =
        client.entries(accountId, day).sortedBy { it.start }.map { "${it.start.toLocalTime()}-${it.end?.toLocalTime()} ${it.note}" }

    private suspend fun drain() {
        val engine = DeliveryEngine(app.container.database.integrationDao(), { ConnectorFactory.create(app, it) })
        repeat(3) { if (engine.runOnce() == null) return }
        val pending = app.container.database.integrationDao().getPending()
        error("Zustellung offen: " + pending.map { it.delivery.lastError })
    }

    @Test
    fun createUpdateSplitAndDelete() = runBlocking {
        val repo = app.container.repository
        val tmProject = client.projects(accountId).first()
        val project = repo.findOrCreateProject(tmProject.name) // gleicher Name → automatische Zuordnung
        repo.saveConnector(
            ConnectorEntity(
                id = "tm", name = "TMetric", type = ConnectorType.TMETRIC.name,
                configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), TMetricConfig(token, accountId, "Test")),
                eventFilter = "timer.stopped,entry.created,entry.updated,entry.deleted", createdAt = 0,
            ),
        )

        // Anlegen mit Pause und Tag
        val id = repo.saveEntry(
            EntryDraft(projectId = project.id, startEpochMs = ms("2025-11-03T08:00:00"), endEpochMs = ms("2025-11-03T12:30:00"),
                breakSeconds = 30 * 60, note = "tikr-Test", tagNames = listOf("tikr-test")),
        )
        drain()
        assertEquals(listOf("08:00-12:00 tikr-Test"), remote(days[0]))
        val created = client.entries(accountId, days[0]).single()
        assertTrue(created.note == "tikr-Test")

        // Ein Eintrag, der in TMetric schon daneben liegt, bleibt unberührt
        client.create(accountId, Slot("2025-11-03T13:00:00", "2025-11-03T14:00:00"), "fremd", null, emptyList(), false)

        // Zeit ändern: alter Zeitraum verschwindet, neuer entsteht
        repo.saveEntry(
            EntryDraft(id = id, projectId = project.id, startEpochMs = ms("2025-11-03T09:00:00"), endEpochMs = ms("2025-11-03T11:00:00"),
                note = "tikr-Test geändert"),
        )
        drain()
        assertEquals(listOf("09:00-11:00 tikr-Test geändert", "13:00-14:00 fremd"), remote(days[0]))

        // Über Mitternacht: zwei Stücke
        val night = repo.saveEntry(
            EntryDraft(startEpochMs = ms("2025-11-04T23:00:00"), endEpochMs = ms("2025-11-05T01:00:00"), note = "Nachtschicht"),
        )
        drain()
        assertEquals(listOf("23:00-23:59 Nachtschicht"), remote(days[1]))
        assertEquals(listOf("00:00-01:00 Nachtschicht"), remote(days[2]))

        // Löschen räumt genau die eigenen Zeiträume ab
        repo.deleteEntry(id)
        repo.deleteEntry(night)
        drain()
        assertEquals(listOf("13:00-14:00 fremd"), remote(days[0]))
        assertTrue(remote(days[1]).isEmpty())
        assertTrue(remote(days[2]).isEmpty())
    }
}
