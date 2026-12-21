package app.tikr.health

import android.content.Context
import app.tikr.AppContainer
import app.tikr.CrashLog
import app.tikr.R
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.DeliveryStats
import app.tikr.data.db.ProjectWithClient
import app.tikr.i18n.tr
import app.tikr.i18n.trPlural
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.nextcloud.NextcloudSettings
import app.tikr.tmetric.TMetricConfig
import app.tikr.tmetric.TMetricProjectCache
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow

/** Wohin ein Tipp auf einen Hinweis führt. */
enum class ProblemTarget { NEXTCLOUD, TMETRIC, CONNECTOR, CRASH }

/**
 * Ein offenes Problem, das der Nutzer beheben sollte.
 *
 * @param key stabil, solange dasselbe Problem besteht (für Benachrichtigungen)
 * @param since seit wann das Problem besteht
 * @param notify kommt für die Benachrichtigung bei anhaltenden Problemen in Frage
 */
data class Problem(
    val key: String,
    val source: String,
    val text: String,
    val target: ProblemTarget,
    val connectorId: String? = null,
    val since: Long = 0,
    val notify: Boolean = true,
) {
    val line get() = "$source: $text"
}

/** Sammelt alle offenen Probleme der Verbindungen an einer Stelle. */
object Problems {
    const val DAY = 24 * 60 * 60 * 1000L

    /** Reine Berechnung aus dem aktuellen Stand, ohne Zugriffe auf Datenbank oder Dateien. */
    fun compute(
        now: Long,
        connectors: List<ConnectorEntity>,
        stats: List<DeliveryStats>,
        nextcloud: NextcloudSettings,
        flags: Map<String, Long>,
        tmetricUnmatched: Int,
        crashed: Boolean,
        tmetricArchived: List<String> = emptyList(),
    ): List<Problem> = buildList {
        val tmetric = connectors.firstOrNull { it.type == ConnectorType.TMETRIC.name && it.enabled }
        if (tmetric != null) {
            flags[HealthFlags.TMETRIC_AUTH]?.let {
                add(Problem("tmetric.auth", "TMetric", tr(R.string.problem_tm_auth), ProblemTarget.TMETRIC, tmetric.id, it))
            }
        }
        if (nextcloud.connected) {
            flags[HealthFlags.NEXTCLOUD_AUTH]?.let {
                add(Problem("nextcloud.auth", "Nextcloud", tr(R.string.problem_nc_auth), ProblemTarget.NEXTCLOUD, since = it))
            }
            // Folgefehler einer abgelaufenen Anmeldung nicht zusätzlich melden.
            if (HealthFlags.NEXTCLOUD_AUTH !in flags) {
                flags[HealthFlags.NEXTCLOUD_SYNC]?.takeIf { now - it >= DAY && (nextcloud.syncData || nextcloud.uploadReports) }?.let {
                    add(Problem("nextcloud.sync", "Nextcloud", tr(R.string.problem_nc_sync), ProblemTarget.NEXTCLOUD, since = it))
                }
                flags[HealthFlags.NEXTCLOUD_IMPORT]?.takeIf { now - it >= DAY && nextcloud.importCalendars.isNotEmpty() }?.let {
                    add(Problem("nextcloud.import", "Nextcloud", tr(R.string.problem_nc_import), ProblemTarget.NEXTCLOUD, since = it))
                }
            }
        }
        connectors.filter { it.enabled }.forEach { c ->
            val s = stats.firstOrNull { it.connectorId == c.id } ?: return@forEach
            val target = when (c.type) {
                ConnectorType.TMETRIC.name -> ProblemTarget.TMETRIC
                ConnectorType.NEXTCLOUD_CALENDAR.name -> ProblemTarget.NEXTCLOUD
                else -> ProblemTarget.CONNECTOR
            }
            val source = when (c.type) {
                ConnectorType.TMETRIC.name -> "TMetric"
                else -> c.name
            }
            if (s.failed > 0) {
                add(Problem("failed.${c.id}", source, trPlural(R.plurals.settings_tm_failed, s.failed), target, c.id, s.firstFailedAt ?: now))
            }
            val oldest = s.oldestPendingAt
            if (oldest != null && now - oldest >= DAY) {
                add(Problem("stuck.${c.id}", source, trPlural(R.plurals.problem_stuck, s.pending), target, c.id, oldest))
            }
        }
        if (tmetric != null && tmetricArchived.isNotEmpty()) {
            add(
                Problem(
                    "tmetric.archived", "TMetric",
                    trPlural(R.plurals.problem_tm_archived, tmetricArchived.size, tmetricArchived.size, tmetricArchived.joinToString(", ")),
                    ProblemTarget.TMETRIC, tmetric.id, notify = false,
                ),
            )
        }
        if (tmetric != null && tmetricUnmatched > 0) {
            add(
                Problem(
                    "tmetric.unmatched", "TMetric", trPlural(R.plurals.settings_tm_unmatched, tmetricUnmatched),
                    ProblemTarget.TMETRIC, tmetric.id, notify = false,
                ),
            )
        }
        if (crashed) add(Problem("crash", "tikr", tr(R.string.settings_crash_title), ProblemTarget.CRASH, notify = false))
    }

    /** Projekte ohne TMetric-Gegenstück und Namen der in TMetric archivierten (nur mit bekannter TMetric-Projektliste). */
    private fun tmetricState(context: Context, connectors: List<ConnectorEntity>, projects: List<ProjectWithClient>): Pair<Int, List<String>> {
        val c = connectors.firstOrNull { it.type == ConnectorType.TMETRIC.name && it.enabled } ?: return 0 to emptyList()
        val config = runCatching { PayloadJson.decodeFromString(TMetricConfig.serializer(), c.configJson) }.getOrNull()
            ?: return 0 to emptyList()
        val remote = TMetricProjectCache.get(context, config.accountId)
        return config.withUnmatched(projects, remote).unmatched.size to config.archivedMapped(projects, remote).map { it.project.name }
    }

    /** Aktueller Stand, z. B. für die Hintergrundprüfung. */
    suspend fun collect(context: Context, container: AppContainer, now: Long = System.currentTimeMillis()): List<Problem> {
        val connectors = container.repository.observeConnectors().first()
        val (unmatched, archived) = tmetricState(context, connectors, container.repository.observeProjects().first())
        return compute(
            now = now,
            connectors = connectors,
            stats = container.repository.observeDeliveryStats().first(),
            nextcloud = container.nextcloudStore.current,
            flags = container.healthFlags.current,
            tmetricUnmatched = unmatched,
            crashed = CrashLog.read(context) != null,
            tmetricArchived = archived,
        )
    }

    /** Laufend aktualisierter Stand für die Oberfläche; zeitabhängige Grenzen werden jede Minute neu geprüft. */
    fun observe(context: Context, container: AppContainer): Flow<List<Problem>> {
        val minute = flow { while (true) { emit(System.currentTimeMillis()); delay(60_000) } }
        val repo = container.repository
        val base: Flow<Triple<List<ConnectorEntity>, List<DeliveryStats>, List<ProjectWithClient>>> =
            combine(repo.observeConnectors(), repo.observeDeliveryStats(), repo.observeProjects()) { c, s, p -> Triple(c, s, p) }
        return combine(
            base, container.nextcloudStore.settings, container.healthFlags.flags,
            combine(TMetricProjectCache.version, CrashLog.version) { a, b -> a to b }, minute,
        ) { b, nc, flags, _, now ->
            val (connectors, stats, projects) = b
            val (unmatched, archived) = tmetricState(context, connectors, projects)
            compute(now, connectors, stats, nc, flags, unmatched, CrashLog.read(context) != null, archived)
        }
    }
}
