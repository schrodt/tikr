package app.tikr.tmetric

import app.tikr.overview.overviewNumber
import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tikr.TikrApp
import app.tikr.data.EntryDraft
import app.tikr.data.TimeRepository
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.IntegrationDao
import app.tikr.data.db.RemoteLinkEntity
import app.tikr.data.db.TimeEntryEntity
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.integration.Targets
import app.tikr.ui.ProjectColors
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Übernimmt in TMetric gestartete Timer in tikr („Timer aus TMetric übernehmen“).
 *
 * TMetric meldet nichts von sich aus; tikr fragt deshalb nach (App offen: jede Minute, sonst etwa alle
 * 15 Minuten). Timer, die tikr selbst nach TMetric geschrieben hat, erkennt es an der Startminute, die
 * es sich merkt ([TMetricLink.running]); so entsteht keine Schleife.
 */
class TMetricTimerPull(
    private val dao: IntegrationDao,
    private val repo: TimeRepository,
    private val http: OkHttpClient,
    private val baseUrl: String = TMetricClient.BASE_URL,
    private val clock: () -> Long = System::currentTimeMillis,
    private val colors: () -> List<Long> = { ProjectColors },
    private val health: app.tikr.health.HealthFlags? = null,
) {
    enum class Action { NONE, STARTED, STOPPED, UPDATED, WAITING }

    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    /** Ein Abgleich. Tut nichts, solange keine TMetric-Schnittstelle mit eingeschaltetem Schalter existiert. */
    suspend fun runOnce(): Action = try {
        runLocked()
    } catch (e: TMetricException) {
        if (e.code == 401) health?.mark(app.tikr.health.HealthFlags.TMETRIC_AUTH)
        throw e
    }

    private suspend fun runLocked(): Action = mutex.withLock {
        val connector = dao.getEnabledConnectors().firstOrNull { it.type == ConnectorType.TMETRIC.name && config(it).pullTimer }
            ?: return Action.NONE
        // Solange eigene Änderungen noch unterwegs sind, wäre der Stand in TMetric veraltet.
        if (dao.getPending().any { it.delivery.connectorId == connector.id }) return Action.WAITING
        var config = config(connector)
        if (config.token.isBlank() || config.accountId == 0L) return Action.NONE
        val client = TMetricClient(http, config.token, baseUrl)
        val zone = runCatching { ZoneId.of(config.timeZone) }.getOrNull()
            ?: ZoneId.of(client.user().timeZone.ifBlank { ZoneId.systemDefault().id })
        fun ms(t: LocalDateTime) = t.atZone(zone).toInstant().toEpochMilli()
        fun same(start: String?, t: LocalDateTime) =
            start != null && Duration.between(LocalDateTime.parse(start), t).abs() <= Duration.ofMinutes(1)

        val today = Instant.ofEpochMilli(clock()).atZone(zone).toLocalDate()
        val remote = client.entries(config.accountId, today).firstOrNull { it.end == null }
        val local = repo.getRunning()
        val link = local?.let { link(connector.id, it.id) }

        return when {
            remote != null && local != null && same(link?.running, remote.start) -> update(connector, config, local, remote)
            remote != null && (local == null || ms(remote.start) >= local.startEpochMs - 60_000) -> {
                // Neuer Timer in TMetric (ein laufender in tikr endet zu dessen Beginn)
                val (projectId, updated) = localProject(remote.project, config)
                if (updated != config) {
                    config = updated
                    repo.saveConnector(connector.copy(configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), config)))
                }
                val id = UUID.randomUUID().toString()
                val start = Slot.of(remote.start, remote.start).start
                // Verknüpfung zuerst, damit die Übertragung den Timer in TMetric wiedererkennt statt neu anzulegen.
                saveLink(connector.id, id, TMetricLink(running = start, imported = true))
                val excluded = !Targets.includesProject(
                    connector.copy(configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), config)), projectId,
                    repo.projectDirectory(),
                )
                repo.startTimer(
                    projectId = projectId,
                    note = noteFor(remote, projectId),
                    tagNames = remote.tags,
                    billable = remote.billable,
                    startAtMs = ms(remote.start),
                    id = id,
                    // In TMetric gestartet: gehört offensichtlich dorthin, auch wenn das Projekt sonst ausgenommen ist.
                    sendToTMetric = if (excluded) true else null,
                )
                Action.STARTED
            }
            remote == null && local != null && link?.running != null && local.pauseStartedAtMs == null -> {
                // In TMetric gestoppt (oder gelöscht): tikr stoppt ebenfalls, möglichst zur selben Zeit.
                val start = LocalDateTime.parse(link.running)
                val stoppedAt = client.entries(config.accountId, start.toLocalDate())
                    .firstOrNull { same(link.running, it.start) }?.end
                repo.stopTimer(stoppedAt?.let(::ms))
                Action.STOPPED
            }
            else -> Action.NONE
        }
    }

    /** Projekt oder Notiz wurden in TMetric geändert → in tikr nachziehen. */
    private suspend fun update(connector: ConnectorEntity, config: TMetricConfig, local: TimeEntryEntity, remote: TMetricEntry): Action {
        val details = repo.getEntry(local.id) ?: return Action.NONE
        val projectName = details.project?.project?.name
        var projectId = local.projectId
        var cfg = config
        val mapped = remote.project?.let { p -> config.projectMap.entries.firstOrNull { it.value == p.id }?.key }
        if (remote.project != null && mapped != local.projectId) {
            val currentTm = local.projectId?.let { config.projectMap[it] }
            val sameByName = projectName != null && projectName.equals(remote.project.name, ignoreCase = true)
            if (currentTm != remote.project.id && !sameByName) {
                val (id, updated) = localProject(remote.project, config)
                projectId = id
                cfg = updated
            }
        }
        val expected = setOfNotNull(local.note.trim(), projectName?.let { "$it: ${local.note}".trim().trimEnd(':') })
        val note = when {
            remote.note.trim() in expected -> local.note
            projectName != null && remote.note.startsWith("$projectName: ") -> remote.note.removePrefix("$projectName: ")
            else -> remote.note
        }
        if (projectId == local.projectId && note == local.note) return Action.NONE
        if (cfg != config) repo.saveConnector(connector.copy(configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), cfg)))
        repo.saveEntry(
            EntryDraft(
                id = local.id, projectId = projectId, startEpochMs = local.startEpochMs, endEpochMs = null,
                breakSeconds = local.breakSeconds, note = note, tagNames = details.tags.map { it.name },
                billable = local.billable,
                // In TMetric umgehängt: bleibt verknüpft, auch wenn das neue Projekt sonst ausgenommen ist.
                sendToTMetric = true,
                setSendToTMetric = !Targets.includesProject(
                    connector.copy(configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), cfg)), projectId,
                    repo.projectDirectory(),
                ),
            ),
        )
        return Action.UPDATED
    }

    /** tikr-Projekt zum TMetric-Projekt; legt es bei Bedarf an (wie „Projekte übernehmen“) und ordnet es zu. */
    private suspend fun localProject(remote: TMetricProject?, config: TMetricConfig): Pair<String?, TMetricConfig> {
        remote ?: return null to config
        // Private Projekte (#63) bekommen nichts aus TMetric zugeordnet, auch nicht über eine frühere Zuordnung.
        val all = repo.observeProjects().first()
        // Geteilte Projekte nur, wenn sie ausdrücklich für TMetric angehakt sind (#57).
        val chosen = repo.observeConnectors().first().filter { it.type == ConnectorType.TMETRIC.name }
            .flatMap { c -> Targets.rules(c).choices.filterValues { it }.keys }.toSet()
        val private = all.filter {
            it.project.isPrivate || (overviewNumber(it.project.externalRef) != null && it.project.id !in chosen)
        }.map { it.project.id }.toSet()
        val map = config.projectMap - private
        map.entries.firstOrNull { it.value == remote.id }?.let { return it.key to config }
        val local = all.filter { it.project.id !in private }
        val candidate = TMetricImport.candidates(listOf(remote), local, map).single()
        val id = candidate.existingId
            ?: TMetricImport.apply(repo, listOf(remote), repo.observeClients().first(), colors(), local.size).keys.single()
        return id to config.copy(projectMap = config.projectMap + (id to remote.id))
    }

    private fun noteFor(remote: TMetricEntry, projectId: String?): String =
        if (projectId == null && remote.project != null) "${remote.project.name}: ${remote.note}".trim().trimEnd(':') else remote.note

    private fun config(c: ConnectorEntity) =
        runCatching { PayloadJson.decodeFromString(TMetricConfig.serializer(), c.configJson) }.getOrDefault(TMetricConfig())

    private suspend fun link(connectorId: String, entryId: String): TMetricLink? =
        dao.getLink(connectorId, entryId)?.let { runCatching { json.decodeFromString(TMetricLink.serializer(), it.dataJson) }.getOrNull() }

    private suspend fun saveLink(connectorId: String, entryId: String, link: TMetricLink) =
        dao.upsertLink(RemoteLinkEntity(connectorId, entryId, json.encodeToString(TMetricLink.serializer(), link), clock()))

    companion object {
        /** Ist für irgendeine aktive TMetric-Schnittstelle das Übernehmen eingeschaltet? */
        fun enabled(connectors: List<ConnectorEntity>) = connectors.any {
            it.enabled && it.type == ConnectorType.TMETRIC.name &&
                runCatching { PayloadJson.decodeFromString(TMetricConfig.serializer(), it.configJson).pullTimer }.getOrDefault(false)
        }
    }
}

class TMetricPullWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { (applicationContext as TikrApp).container.tmetricPull.runOnce() }
            .onFailure { Log.w("tikr", "TMetric-Abfrage fehlgeschlagen", it) }
        return Result.success()
    }
}

object TMetricPullScheduler {
    private const val PERIODIC = "tmetric-pull"

    fun update(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC)
            return
        }
        wm.enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<TMetricPullWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }
}
