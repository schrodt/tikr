package app.tikr.health

import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.DeliveryStats
import app.tikr.integration.ConnectorType
import app.tikr.nextcloud.ImportCalendar
import app.tikr.nextcloud.NextcloudAccount
import app.tikr.nextcloud.NextcloudSettings
import app.tikr.ui.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class ProblemsTest {
    private val now = 1_800_000_000_000L
    private val hour = 60 * 60 * 1000L
    private val webhook = ConnectorEntity("w1", "Mein Server", ConnectorType.WEBHOOK.name, configJson = "{}", createdAt = 0)
    private val tmetric = ConnectorEntity("t1", "TMetric", ConnectorType.TMETRIC.name, configJson = "{}", createdAt = 0)
    private val nc = NextcloudSettings(
        account = NextcloudAccount("https://cloud.example", "anna", "pw"),
        syncData = true,
        importCalendars = listOf(ImportCalendar("/cal/", "Arbeit")),
    )

    private fun compute(
        connectors: List<ConnectorEntity> = listOf(webhook, tmetric),
        stats: List<DeliveryStats> = emptyList(),
        nextcloud: NextcloudSettings = nc,
        flags: Map<String, Long> = emptyMap(),
        unmatched: Int = 0,
        crashed: Boolean = false,
    ) = Problems.compute(now, connectors, stats, nextcloud, flags, unmatched, crashed)

    @Test
    fun nothingWrongMeansNoProblems() {
        assertEquals(emptyList<Problem>(), compute(stats = listOf(DeliveryStats("w1", pending = 2, failed = 0, done = 9, lastError = null, oldestPendingAt = now - hour))))
    }

    @Test
    fun failedDeliveriesAreReportedPerConnection() {
        val p = compute(stats = listOf(DeliveryStats("w1", 0, 2, 5, "HTTP 500", firstFailedAt = now - 3 * hour))).single()
        assertEquals("failed.w1", p.key)
        assertEquals(ProblemTarget.CONNECTOR, p.target)
        assertEquals("w1", p.connectorId)
        assertEquals(now - 3 * hour, p.since)
        assertTrue(p.line, p.line.startsWith("Mein Server: "))
    }

    @Test
    fun deliveriesStuckForADayCount() {
        val fresh = compute(stats = listOf(DeliveryStats("t1", 3, 0, 0, "timeout", oldestPendingAt = now - 23 * hour)))
        assertTrue(fresh.isEmpty())
        val stuck = compute(stats = listOf(DeliveryStats("t1", 3, 0, 0, "timeout", oldestPendingAt = now - 25 * hour))).single()
        assertEquals("stuck.t1", stuck.key)
        assertEquals(ProblemTarget.TMETRIC, stuck.target)
        assertTrue(stuck.line, stuck.line.startsWith("TMetric: "))
    }

    @Test
    fun disabledConnectionsAreIgnored() {
        val off = webhook.copy(enabled = false)
        val p = compute(connectors = listOf(off), stats = listOf(DeliveryStats("w1", 0, 4, 0, "x", firstFailedAt = now)))
        assertTrue(p.isEmpty())
    }

    @Test
    fun authFailuresAreReportedImmediately() {
        val p = compute(flags = mapOf(HealthFlags.TMETRIC_AUTH to now, HealthFlags.NEXTCLOUD_AUTH to now))
        assertEquals(listOf("tmetric.auth", "nextcloud.auth"), p.map { it.key })
        assertEquals(ProblemTarget.NEXTCLOUD, p[1].target)
    }

    @Test
    fun nextcloudFailuresOnlyAfterADayAndNotOnTopOfAuth() {
        val young = mapOf(HealthFlags.NEXTCLOUD_SYNC to now - hour, HealthFlags.NEXTCLOUD_IMPORT to now - hour)
        assertTrue(compute(flags = young).isEmpty())
        val old = mapOf(HealthFlags.NEXTCLOUD_SYNC to now - 30 * hour, HealthFlags.NEXTCLOUD_IMPORT to now - 30 * hour)
        assertEquals(listOf("nextcloud.sync", "nextcloud.import"), compute(flags = old).map { it.key })
        assertEquals(listOf("nextcloud.auth"), compute(flags = old + (HealthFlags.NEXTCLOUD_AUTH to now)).map { it.key })
        // Abgeschaltete Funktion oder getrennte Nextcloud: kein Hinweis
        assertTrue(compute(flags = old, nextcloud = nc.copy(syncData = false, importCalendars = emptyList())).isEmpty())
        assertTrue(compute(flags = old, nextcloud = NextcloudSettings()).isEmpty())
    }

    @Test
    fun unmatchedProjectsAndCrashDoNotNotify() {
        val p = compute(unmatched = 3, crashed = true)
        assertEquals(listOf("tmetric.unmatched", "crash"), p.map { it.key })
        assertFalse(p.any { it.notify })
        assertEquals(ProblemTarget.CRASH, p[1].target)
        // Ohne TMetric-Verbindung kein Hinweis auf Projekte ohne Gegenstück
        assertEquals(listOf("crash"), compute(connectors = listOf(webhook), unmatched = 3, crashed = true).map { it.key })
    }

    @Test
    fun notificationIsDueOnlyAfterADay() {
        val p = Problem("x", "S", "t", ProblemTarget.CONNECTOR, since = now - 25 * hour)
        assertEquals(listOf(p), ProblemNotifier.due(listOf(p, p.copy(key = "y", since = now - hour), p.copy(key = "z", notify = false)), now))
    }
}
