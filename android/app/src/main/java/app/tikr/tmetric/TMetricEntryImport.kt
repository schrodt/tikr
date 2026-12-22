package app.tikr.tmetric

import app.tikr.integration.ConnectorType
import app.tikr.overview.overviewNumber
import app.tikr.R
import app.tikr.data.EntryDraft
import app.tikr.data.TimeRepository
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.IntegrationDao
import app.tikr.data.db.RemoteLinkEntity
import app.tikr.i18n.tr
import app.tikr.integration.PayloadJson
import app.tikr.integration.Targets
import app.tikr.ui.ProjectColors
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient

/**
 * Übernahme fertiger Zeiteinträge aus TMetric (manuell, für einen Zeitraum).
 *
 * - Einträge, die tikr schon kennt (eigene Übertragungen oder frühere Übernahmen), werden nicht angeboten.
 * - Übernommene Einträge werden mit ihrem TMetric-Eintrag verknüpft ([TMetricLink] samt [TMetricLink.sent]).
 *   Die Übertragung erkennt sie dadurch wieder und schickt sie nicht erneut; ändert man sie später in tikr,
 *   wird genau dieser Eintrag in TMetric ersetzt.
 * - Fehlende Projekte (und Kunden) legt tikr an und ordnet sie zu, wie bei „Projekte übernehmen“.
 * - Laufende Timer werden nicht übernommen (dafür gibt es „Timer aus TMetric übernehmen“).
 */
class TMetricEntryImport(
    private val dao: IntegrationDao,
    private val repo: TimeRepository,
    private val http: OkHttpClient,
    private val baseUrl: String = TMetricClient.BASE_URL,
    private val clock: () -> Long = System::currentTimeMillis,
    private val colors: () -> List<Long> = { ProjectColors },
) {
    enum class State {
        /** Neu, wird vorausgewählt. */
        NEW,
        /** Überschneidet sich mit einem vorhandenen tikr-Eintrag; nicht vorausgewählt. */
        OVERLAP,
    }

    data class Candidate(val remote: TMetricEntry, val state: State)

    /** Ergebnis von [load]: angebotene Einträge und wie viele schon bekannt waren. */
    data class Loaded(val zone: String, val candidates: List<Candidate>, val known: Int)

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun load(connectorId: String, config: TMetricConfig, from: LocalDate, to: LocalDate): Loaded {
        val client = TMetricClient(http, config.token, baseUrl)
        val zoneId = zone(config, client)
        val remote = client.entries(config.accountId, from, to).filter { it.end != null }.sortedBy { it.start }
        val links = dao.getLinks(connectorId).mapNotNull { l ->
            runCatching { json.decodeFromString(TMetricLink.serializer(), l.dataJson) }.getOrNull()
        }
        fun near(a: LocalDateTime, b: LocalDateTime) = Duration.between(a, b).abs() <= Duration.ofMinutes(1)
        val knownSlots = links.flatMap { it.slots + it.pieces }
        val knownStarts = links.mapNotNull { it.running }.mapNotNull { runCatching { LocalDateTime.parse(it) }.getOrNull() }
        fun known(e: TMetricEntry) = knownSlots.any { near(it.startTime, e.start) && near(it.endTime, e.end!!) } ||
            knownStarts.any { near(it, e.start) }

        fun ms(t: LocalDateTime) = t.atZone(zoneId).toInstant().toEpochMilli()
        val localEntries = repo.getRange(ms(from.atStartOfDay()), ms(to.plusDays(1).atStartOfDay()))
        val candidates = mutableListOf<Candidate>()
        var knownCount = 0
        for (e in remote) {
            if (known(e)) { knownCount++; continue }
            val s = ms(e.start)
            val en = ms(e.end!!)
            val overlap = localEntries.any { l -> l.entry.startEpochMs < en && (l.entry.endEpochMs ?: Long.MAX_VALUE) > s }
            candidates += Candidate(e, if (overlap) State.OVERLAP else State.NEW)
        }
        return Loaded(zoneId.id, candidates, knownCount)
    }

    /**
     * Legt die gewählten Einträge an. Grundlage ist die gespeicherte Konfiguration der Schnittstelle; neue
     * Projektzuordnungen werden dort gleich gespeichert. Liefert die Anzahl und die neue Konfiguration.
     */
    suspend fun apply(connectorId: String, zone: String, selected: List<TMetricEntry>): Pair<Int, TMetricConfig> {
        val connector: ConnectorEntity = dao.getConnector(connectorId) ?: error(tr(R.string.tm_error_connector_missing))
        val config = runCatching { PayloadJson.decodeFromString(TMetricConfig.serializer(), connector.configJson) }
            .getOrDefault(TMetricConfig())
        val zoneId = runCatching { ZoneId.of(zone) }.getOrNull() ?: ZoneId.systemDefault()
        // Erst die Projekte klären und die Zuordnung speichern, dann die Einträge anlegen: Die Übertragung
        // liest die gespeicherte Zuordnung und soll die übernommenen Einträge sofort wiedererkennen.
        var cfg = config
        val projectFor = HashMap<Long, String?>()
        for (p in selected.mapNotNull { it.project }.distinctBy { it.id }) {
            val (projectId, updated) = localProject(p, cfg)
            projectFor[p.id] = projectId
            cfg = updated
        }
        if (cfg != config) {
            repo.saveConnector(connector.copy(configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), cfg)))
        }
        var count = 0
        for (e in selected.sortedBy { it.start }) {
            val end = e.end ?: continue
            val projectId = e.project?.let { projectFor[it.id] }
            val id = UUID.randomUUID().toString()
            val slot = Slot.of(e.start, end)
            val tags = if (cfg.sendTags) e.tags else emptyList()
            val note = if (projectId == null && e.project != null) "${e.project.name}: ${e.note}".trim().trimEnd(':') else e.note
            // Verknüpfung zuerst, damit die Übertragung den Eintrag als schon vorhanden erkennt.
            dao.upsertLink(
                RemoteLinkEntity(
                    connector.id, id,
                    json.encodeToString(
                        TMetricLink.serializer(),
                        TMetricLink(slots = listOf(slot), sent = TMetricConnector.fingerprint(e.project?.id, e.note, tags, e.billable), imported = true),
                    ),
                    clock(),
                ),
            )
            val excluded = !Targets.includesProject(
                connector.copy(configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), cfg)), projectId,
                repo.projectDirectory(),
            )
            repo.saveEntry(
                EntryDraft(
                    id = id,
                    projectId = projectId,
                    startEpochMs = e.start.atZone(zoneId).toInstant().toEpochMilli(),
                    endEpochMs = end.atZone(zoneId).toInstant().toEpochMilli(),
                    note = note,
                    tagNames = e.tags,
                    billable = e.billable,
                    // Liegt in TMetric: bleibt verknüpft, auch wenn das Projekt sonst ausgenommen ist.
                    sendToTMetric = if (excluded) true else null,
                    setSendToTMetric = excluded,
                ),
            )
            count++
        }
        return count to cfg
    }

    /** tikr-Projekt zum TMetric-Projekt; legt es bei Bedarf an und ordnet es zu. */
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
        val candidate = TMetricImport.candidates(listOf(remote.copy(active = true)), local, map).single()
        val id = candidate.existingId
            ?: TMetricImport.apply(repo, listOf(remote), repo.observeClients().first(), colors(), local.size).keys.single()
        return id to config.copy(projectMap = config.projectMap + (id to remote.id), excludedProjects = config.excludedProjects - id)
    }

    private suspend fun zone(config: TMetricConfig, client: TMetricClient): ZoneId =
        runCatching { ZoneId.of(config.timeZone) }.getOrNull()
            ?: runCatching { ZoneId.of(client.user().timeZone) }.getOrNull()
            ?: ZoneId.systemDefault()
}
