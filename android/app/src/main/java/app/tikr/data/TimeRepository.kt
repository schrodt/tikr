package app.tikr.data

import androidx.room.withTransaction
import app.tikr.R
import app.tikr.i18n.tr
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.DeliveryEntity
import app.tikr.data.db.EntryTagCrossRef
import app.tikr.data.db.EntryWithDetails
import app.tikr.data.db.OutboxEventEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.TagEntity
import app.tikr.data.db.TimeEntryEntity
import app.tikr.data.db.TombstoneEntity
import app.tikr.domain.LegalBreaks
import app.tikr.domain.effectiveBreakSeconds
import app.tikr.domain.netSeconds
import app.tikr.sync.Snapshot
import app.tikr.sync.SyncEntry
import app.tikr.sync.SyncMerge
import app.tikr.integration.ConnectorFactory
import app.tikr.integration.EventMapper
import app.tikr.integration.EventType
import app.tikr.integration.PayloadJson
import app.tikr.integration.EventDto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import app.tikr.data.db.BreakPeriod
import app.tikr.domain.validBreaks
import java.time.ZoneId
import java.util.UUID

/** Eingabe für das Anlegen oder Bearbeiten eines Eintrags. */
data class EntryDraft(
    val id: String? = null,
    val projectId: String? = null,
    val startEpochMs: Long,
    val endEpochMs: Long?,
    val breakSeconds: Long = 0,
    val note: String = "",
    val tagNames: List<String> = emptyList(),
    /** null = vom Projekt übernehmen. */
    val billable: Boolean? = null,
    /** Abweichung von der TMetric-Vorgabe des Projekts (null = Vorgabe); nur wirksam mit [setSendToTMetric]. */
    val sendToTMetric: Boolean? = null,
    /** false = bisherigen Wert des Eintrags behalten. */
    val setSendToTMetric: Boolean = false,
    /** Pausen mit Uhrzeit; null = die des bestehenden Eintrags behalten, soweit sie noch passen. */
    val breaks: List<BreakPeriod>? = null,
)

/**
 * Zentrale Stelle für alle Änderungen. Jede Änderung an einem Eintrag erzeugt in derselben
 * Transaktion ein Ereignis im Ausgang, das dann an alle passenden Schnittstellen zugestellt wird.
 * So geht auch ohne Netz oder bei einem Absturz kein Ereignis verloren.
 */
class TimeRepository(
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val appVersion: String,
    private val onEventsQueued: () -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val catalog = db.catalogDao()
    private val entries = db.entryDao()
    private val integration = db.integrationDao()
    private val sync = db.syncDao()

    // ------------------------------------------------------------ Lesen

    fun observeRunning(): Flow<EntryWithDetails?> = entries.observeRunning()
    fun observeRange(fromMs: Long, toMs: Long) = entries.observeRange(fromMs, toMs)
    suspend fun getRange(fromMs: Long, toMs: Long) = entries.getRange(fromMs, toMs)
    suspend fun getAll() = entries.getAll()
    suspend fun getEntry(id: String) = entries.getDetails(id)
    fun observeProjects() = catalog.observeProjects()
    fun observeClients() = catalog.observeClients()
    fun observeTags() = catalog.observeTags()
    fun observeRecentProjectIds(limit: Int = 5) = entries.observeRecentProjectIds(limit)
    fun observeConnectors() = integration.observeConnectors()
    fun observeDeliveryStats() = integration.observeStats()

    // ------------------------------------------------------------ Timer

    suspend fun startTimer(
        projectId: String?,
        note: String = "",
        tagNames: List<String> = emptyList(),
        billable: Boolean? = null,
        /** Beginn, falls nicht jetzt (z. B. aus TMetric übernommen); ein laufender Timer endet dann dort. */
        startAtMs: Long? = null,
        id: String = UUID.randomUUID().toString(),
        sendToTMetric: Boolean? = null,
    ): String {
        val now = clock()
        val start = minOf(startAtMs ?: now, now)
        val queued = db.withTransaction {
            val q = stopRunningInTx(start, now)
            val project = projectId?.let { catalog.findProject(it) }
            entries.upsert(
                TimeEntryEntity(
                    id = id,
                    projectId = project?.id,
                    startEpochMs = start,
                    endEpochMs = null,
                    note = note,
                    billable = billable ?: project?.billable ?: false,
                    zoneId = ZoneId.systemDefault().id,
                    createdAt = now,
                    updatedAt = now,
                    sendToTMetric = sendToTMetric,
                ),
            )
            setTags(id, tagNames)
            q or enqueueInTx(EventType.TIMER_STARTED, id, now)
        }
        if (queued) onEventsQueued()
        return id
    }

    /** @return true, wenn ein laufender Timer gestoppt wurde. */
    suspend fun stopTimer(atMs: Long? = null): Boolean {
        val now = clock()
        var stopped = false
        val queued = db.withTransaction {
            stopped = entries.getRunning().isNotEmpty()
            stopRunningInTx(minOf(atMs ?: now, now), now)
        }
        if (queued) onEventsQueued()
        return stopped
    }

    suspend fun getRunning(): TimeEntryEntity? = entries.getRunning().firstOrNull()

    private suspend fun stopRunningInTx(end: Long, now: Long = end): Boolean {
        var queued = false
        for (running in entries.getRunning()) {
            val done = finish(running, end).copy(updatedAt = now)
            if (done.netSeconds(end) < minEntrySeconds) {
                // Zu kurz (z. B. versehentlich gestartet oder gleich wieder gewechselt): verwerfen.
                val details = entries.getDetails(running.id)
                queued = enqueueInTx(EventType.ENTRY_DELETED, running.id, now, details) || queued
                entries.delete(running)
                sync.upsertTombstones(listOf(TombstoneEntity(running.id, "entry", now)))
                discardedShort.tryEmit(running.id)
                continue
            }
            entries.upsert(done)
            queued = enqueueInTx(EventType.TIMER_STOPPED, running.id, now) || queued
        }
        return queued
    }

    /**
     * Mindestdauer eines Eintrags aus dem Timer, aus den Einstellungen (*Optionen → Arbeitszeit*).
     * Kürzere Einträge werden beim Stoppen oder Wechseln verworfen. Ein gesetzter Wert (z. B. 0 in Tests)
     * hat Vorrang vor der Einstellung.
     */
    @Volatile private var minEntryOverride: Long? = null
    var minEntrySeconds: Long
        get() = minEntryOverride ?: (settings.current.minEntryMinutes.coerceAtLeast(0) * 60L)
        set(value) { minEntryOverride = value }

    /** Meldet verworfene Einträge (ID), z. B. für einen Hinweis in der Oberfläche. */
    val discardedShort = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)

    /** Laufenden Eintrag beenden: offene Pause abschließen, ggf. gesetzliche Mindestpause anwenden. */
    private fun finish(running: TimeEntryEntity, now: Long): TimeEntryEntity {
        val end = maxOf(now, running.startEpochMs)
        var breakSeconds = running.copy(endEpochMs = end).effectiveBreakSeconds(end)
        val breaks = running.breaks + listOfNotNull(running.pauseStartedAtMs?.let { BreakPeriod(it, end) })
        if (settings.current.autoLegalBreaks) {
            breakSeconds = LegalBreaks.apply((end - running.startEpochMs) / 1000, breakSeconds)
        }
        return running.copy(
            endEpochMs = end, breakSeconds = breakSeconds, pauseStartedAtMs = null, updatedAt = now,
            breaks = validBreaks(breaks, running.startEpochMs, end, breakSeconds),
        )
    }

    // ------------------------------------------------------------ Pausen

    /** Startet oder beendet die Pause des laufenden Eintrags. @return true = Pause läuft jetzt. */
    suspend fun togglePause(): Boolean? {
        val now = clock()
        var paused: Boolean? = null
        val queued = db.withTransaction {
            val running = entries.getRunning().firstOrNull() ?: return@withTransaction false
            val updated = if (running.pauseStartedAtMs == null) {
                paused = true
                running.copy(pauseStartedAtMs = now, updatedAt = now)
            } else {
                paused = false
                running.copy(
                    breakSeconds = running.effectiveBreakSeconds(now),
                    pauseStartedAtMs = null,
                    updatedAt = now,
                    breaks = running.breaks + BreakPeriod(running.pauseStartedAtMs, maxOf(now, running.pauseStartedAtMs)),
                )
            }
            entries.upsert(updated)
            enqueueInTx(if (paused == true) EventType.PAUSE_STARTED else EventType.PAUSE_ENDED, running.id, now)
        }
        if (queued) onEventsQueued()
        return paused
    }

    // ------------------------------------------------------------ Einträge

    suspend fun saveEntry(draft: EntryDraft): String {
        require(draft.endEpochMs == null || draft.endEpochMs >= draft.startEpochMs) {
            tr(R.string.repo_end_before_start)
        }
        val now = clock()
        val id = draft.id ?: UUID.randomUUID().toString()
        val queued = db.withTransaction {
            val existing = draft.id?.let { entries.get(it) }
            val project = draft.projectId?.let { catalog.findProject(it) }
            var q = false
            if (draft.endEpochMs == null) {
                // Ein Eintrag ohne Ende ist ein laufender Timer; es darf nur einen geben.
                for (other in entries.getRunning()) {
                    if (other.id != id) {
                        entries.upsert(finish(other, now))
                        q = enqueueInTx(EventType.TIMER_STOPPED, other.id, now) || q
                    }
                }
            }
            entries.upsert(
                TimeEntryEntity(
                    id = id,
                    projectId = project?.id,
                    startEpochMs = draft.startEpochMs,
                    endEpochMs = draft.endEpochMs,
                    breakSeconds = draft.breakSeconds.coerceAtLeast(0),
                    note = draft.note.trim(),
                    billable = draft.billable ?: project?.billable ?: false,
                    zoneId = existing?.zoneId ?: ZoneId.systemDefault().id,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now,
                    pauseStartedAtMs = if (draft.endEpochMs == null) existing?.pauseStartedAtMs else null,
                    sendToTMetric = if (draft.setSendToTMetric) draft.sendToTMetric else existing?.sendToTMetric,
                    breaks = validBreaks(
                        draft.breaks ?: existing?.breaks.orEmpty(), draft.startEpochMs, draft.endEpochMs,
                        draft.breakSeconds.coerceAtLeast(0),
                    ),
                ),
            )
            setTags(id, draft.tagNames)
            val type = when {
                existing == null && draft.endEpochMs == null -> EventType.TIMER_STARTED
                existing == null -> EventType.ENTRY_CREATED
                existing.endEpochMs == null && draft.endEpochMs != null -> EventType.TIMER_STOPPED
                else -> EventType.ENTRY_UPDATED
            }
            enqueueInTx(type, id, now) || q
        }
        if (queued) onEventsQueued()
        return id
    }

    suspend fun deleteEntry(id: String) {
        val now = clock()
        val queued = db.withTransaction {
            val details = entries.getDetails(id) ?: return@withTransaction false
            // Ereignis vor dem Löschen bauen, damit der letzte Stand mitgeschickt wird.
            val q = enqueueInTx(EventType.ENTRY_DELETED, id, now, details)
            entries.delete(details.entry)
            sync.upsertTombstones(listOf(TombstoneEntity(id, "entry", now)))
            q
        }
        if (queued) onEventsQueued()
    }

    private suspend fun setTags(entryId: String, names: List<String>) {
        entries.clearTags(entryId)
        val ids = names.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.map { name ->
            catalog.findTagByName(name)?.id ?: UUID.randomUUID().toString().also {
                catalog.upsertTag(TagEntity(it, name, clock()))
            }
        }
        if (ids.isNotEmpty()) entries.addTags(ids.map { EntryTagCrossRef(entryId, it) })
    }

    // ------------------------------------------------------------ Stammdaten

    suspend fun saveClient(client: ClientEntity) = catalog.upsertClient(client.copy(updatedAt = clock()))
    suspend fun saveProject(project: ProjectEntity) = catalog.upsertProject(project.copy(updatedAt = clock()))
    suspend fun saveTag(tag: TagEntity) = catalog.upsertTag(tag.copy(updatedAt = clock()))

    suspend fun deleteClient(client: ClientEntity) = db.withTransaction {
        catalog.deleteClient(client)
        sync.upsertTombstones(listOf(TombstoneEntity(client.id, "client", clock())))
    }

    suspend fun deleteProject(project: ProjectEntity) = db.withTransaction {
        catalog.deleteProject(project)
        sync.upsertTombstones(listOf(TombstoneEntity(project.id, "project", clock())))
    }

    suspend fun deleteTag(tag: TagEntity) = db.withTransaction {
        catalog.deleteTag(tag)
        sync.upsertTombstones(listOf(TombstoneEntity(tag.id, "tag", clock())))
    }

    // ------------------------------------------------------------ Backup / Sync

    suspend fun exportSnapshot(): Snapshot = db.withTransaction {
        val tagsByEntry = sync.entryTags().groupBy({ it.entryId }, { it.tagId })
        Snapshot(
            exportedAt = clock(),
            deviceId = settings.current.deviceId,
            clients = sync.clients(),
            projects = sync.projects(),
            tags = sync.tags(),
            entries = sync.entries().map { SyncEntry(it, tagsByEntry[it.id].orEmpty().sorted()) },
            tombstones = sync.tombstones(),
        )
    }

    /**
     * Führt einen entfernten Stand (z. B. aus der Nextcloud) atomar mit dem lokalen zusammen.
     * @return zusammengeführter Stand (zum Zurückschreiben) und Anzahl lokaler Änderungen.
     */
    suspend fun mergeRemote(remote: Snapshot?): Pair<Snapshot, Int> = db.withTransaction {
        val local = exportSnapshot()
        if (remote == null) return@withTransaction local to 0
        val merged = SyncMerge.merge(local, remote, clock(), settings.current.deviceId)
        val plan = SyncMerge.plan(local, merged)
        applySyncPlan(plan)
        merged to plan.changeCount
    }

    /**
     * Übernimmt einen zusammengeführten Stand. Erzeugt bewusst keine Schnittstellen-Ereignisse:
     * das Gerät, auf dem die Änderung entstand, hat sie bereits gemeldet.
     */
    suspend fun applySyncPlan(plan: SyncMerge.Plan) = db.withTransaction {
        sync.deleteEntries(plan.deleteEntries)
        sync.deleteProjects(plan.deleteProjects)
        sync.deleteClients(plan.deleteClients)
        sync.deleteTags(plan.deleteTags)
        sync.upsertClients(plan.upsertClients)
        sync.upsertTags(plan.upsertTags)
        sync.upsertProjects(plan.upsertProjects)
        sync.upsertEntries(plan.upsertEntries.map { it.entry })
        val ids = plan.upsertEntries.map { it.entry.id }
        if (ids.isNotEmpty()) sync.clearEntryTags(ids)
        sync.insertEntryTags(plan.upsertEntries.flatMap { e -> e.tagIds.map { EntryTagCrossRef(e.entry.id, it) } })
        val keep = plan.tombstones.map { it.id }.toSet()
        sync.deleteTombstones(sync.tombstones().map { it.id }.filter { it !in keep })
        sync.upsertTombstones(plan.tombstones)
    }
    suspend fun findProject(idOrName: String) = catalog.findProject(idOrName)

    /** Sucht ein Projekt per ID oder Name; legt es bei Bedarf an (für Befehle von außen). */
    suspend fun findOrCreateProject(idOrName: String): ProjectEntity =
        catalog.findProject(idOrName) ?: ProjectEntity(UUID.randomUUID().toString(), idOrName.trim()).also {
            catalog.upsertProject(it)
        }

    // ------------------------------------------------------------ Schnittstellen

    /** Wird nach dem Speichern einer Verbindung aufgerufen (z. B. um Verknüpfungen aus einem Backup zuzuordnen). */
    var connectorSaved: (suspend (ConnectorEntity) -> Unit)? = null

    suspend fun saveConnector(connector: ConnectorEntity) {
        integration.upsertConnector(connector)
        connectorSaved?.invoke(connector)
        onEventsQueued()
    }

    suspend fun deleteConnector(connector: ConnectorEntity) = db.withTransaction {
        integration.deleteConnector(connector)
        integration.deleteLinks(connector.id)
    }

    /**
     * Schickt vorhandene, abgeschlossene Einträge ab [fromMs] erneut an genau eine Schnittstelle
     * (z. B. nach dem Einrichten). @return Anzahl der Einträge.
     */
    suspend fun resendEntries(connectorId: String, fromMs: Long): Int =
        resend(connectorId, entries.getRange(fromMs, Long.MAX_VALUE).filter { it.entry.endEpochMs != null })

    /**
     * Nach geänderten Übertragungsregeln: Einträge der betroffenen Projekte ([projectIds], null = ohne Projekt)
     * erneut an die Schnittstelle geben – bereits übertragene (damit sie dort ggf. gelöscht werden) und alle
     * ab [fromMs] (damit nun eingeschlossene nachgeliefert werden). @return Anzahl.
     */
    suspend fun resendProjects(connectorId: String, projectIds: Set<String?>, fromMs: Long): Int {
        if (projectIds.isEmpty()) return 0
        val linked = integration.linkedEntryIds(connectorId).toSet()
        val list = entries.getAll().filter {
            it.entry.endEpochMs != null && it.entry.projectId in projectIds &&
                (it.entry.id in linked || it.entry.startEpochMs >= fromMs)
        }
        return resend(connectorId, list)
    }

    private suspend fun resend(connectorId: String, list: List<EntryWithDetails>): Int {
        val now = clock()
        db.withTransaction {
            for (details in list) {
                val eventId = UUID.randomUUID().toString()
                val event = EventMapper.toEvent(
                    EventType.ENTRY_UPDATED, eventId, EventMapper.toEntryDto(details), now,
                    settings.current.deviceId, appVersion,
                )
                integration.insertEvent(
                    OutboxEventEntity(
                        eventId = eventId,
                        type = EventType.ENTRY_UPDATED.wire,
                        entryId = details.entry.id,
                        payloadJson = PayloadJson.encodeToString(EventDto.serializer(), event),
                        createdAt = now,
                    ),
                )
                integration.insertDeliveries(
                    listOf(DeliveryEntity(eventId = eventId, connectorId = connectorId, nextAttemptAt = now, updatedAt = now)),
                )
            }
        }
        if (list.isNotEmpty()) onEventsQueued()
        return list.size
    }
    suspend fun getConnector(id: String) = integration.getConnector(id)

    /**
     * TMetric-Zuordnung eines Projekts festlegen (aus dem Projekt-Dialog): [choice] ist eine TMetric-Projekt-ID,
     * -1 für „automatisch“ oder -2 für „nicht übertragen“. Gilt für alle TMetric-Schnittstellen; vorhandene
     * Einträge des Projekts werden bei einer Änderung nachgezogen.
     */
    suspend fun setTMetricChoice(projectId: String, choice: Long?) {
        val json = app.tikr.integration.PayloadJson
        val serializer = app.tikr.tmetric.TMetricConfig.serializer()
        for (c in integration.observeConnectors().first().filter { it.type == app.tikr.integration.ConnectorType.TMETRIC.name }) {
            val old = runCatching { json.decodeFromString(serializer, c.configJson) }.getOrNull() ?: continue
            val next = when (choice) {
                -2L -> old.copy(projectMap = old.projectMap - projectId, excludedProjects = old.excludedProjects + projectId)
                null, -1L -> old.copy(projectMap = old.projectMap - projectId, excludedProjects = old.excludedProjects - projectId)
                else -> old.copy(projectMap = old.projectMap + (projectId to choice), excludedProjects = old.excludedProjects - projectId)
            }
            if (next == old) continue
            saveConnector(c.copy(configJson = json.encodeToString(serializer, next)))
            resendProjects(c.id, setOf(projectId), clock() - 30L * 24 * 3600 * 1000)
        }
    }

    suspend fun retryFailedDeliveries() {
        integration.retryFailed(clock())
        onEventsQueued()
    }

    fun buildTestEvent(): EventDto {
        val now = clock()
        val zone = ZoneId.systemDefault()
        return EventMapper.toEvent(
            EventType.TEST,
            UUID.randomUUID().toString(),
            app.tikr.integration.EntryDto(
                id = "test-" + UUID.randomUUID().toString().take(8),
                start = EventMapper.isoAt(now - 3_600_000, zone),
                end = EventMapper.isoAt(now, zone),
                timezone = zone.id,
                localDate = java.time.LocalDate.now(zone).toString(),
                breakSeconds = 0,
                durationSeconds = 3600,
                running = false,
                billable = false,
                note = tr(R.string.repo_test_event_note),
                tags = listOf("test"),
                project = null,
                createdAt = EventMapper.isoAt(now, zone),
                updatedAt = EventMapper.isoAt(now, zone),
            ),
            now,
            settings.current.deviceId,
            appVersion,
        )
    }

    /**
     * Legt ein Ereignis im Ausgang an, mit einer Zustellung je aktiver, passender Schnittstelle.
     * @return true, wenn mindestens eine Zustellung angelegt wurde.
     */
    private suspend fun enqueueInTx(
        type: EventType,
        entryId: String,
        now: Long,
        preloaded: EntryWithDetails? = null,
    ): Boolean {
        val connectors = integration.getEnabledConnectors().filter { ConnectorFactory.accepts(it, type.wire) }
        if (connectors.isEmpty()) return false
        val details = preloaded ?: entries.getDetails(entryId) ?: return false
        val eventId = UUID.randomUUID().toString()
        val event = EventMapper.toEvent(
            type, eventId, EventMapper.toEntryDto(details), now, settings.current.deviceId, appVersion,
        )
        integration.insertEvent(
            OutboxEventEntity(
                eventId = eventId,
                type = type.wire,
                entryId = entryId,
                payloadJson = PayloadJson.encodeToString(EventDto.serializer(), event),
                createdAt = now,
            ),
        )
        integration.insertDeliveries(
            connectors.map { DeliveryEntity(eventId = eventId, connectorId = it.id, nextAttemptAt = now, updatedAt = now) },
        )
        return true
    }

    companion object {
    }
}
