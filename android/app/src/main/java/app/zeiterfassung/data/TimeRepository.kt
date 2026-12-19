package app.zeiterfassung.data

import androidx.room.withTransaction
import app.zeiterfassung.data.db.AppDatabase
import app.zeiterfassung.data.db.ClientEntity
import app.zeiterfassung.data.db.ConnectorEntity
import app.zeiterfassung.data.db.DeliveryEntity
import app.zeiterfassung.data.db.EntryTagCrossRef
import app.zeiterfassung.data.db.EntryWithDetails
import app.zeiterfassung.data.db.OutboxEventEntity
import app.zeiterfassung.data.db.ProjectEntity
import app.zeiterfassung.data.db.TagEntity
import app.zeiterfassung.data.db.TimeEntryEntity
import app.zeiterfassung.integration.ConnectorFactory
import app.zeiterfassung.integration.EventMapper
import app.zeiterfassung.integration.EventType
import app.zeiterfassung.integration.PayloadJson
import app.zeiterfassung.integration.EventDto
import kotlinx.coroutines.flow.Flow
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
    ): String {
        val now = clock()
        val id = UUID.randomUUID().toString()
        val queued = db.withTransaction {
            val q = stopRunningInTx(now)
            val project = projectId?.let { catalog.findProject(it) }
            entries.upsert(
                TimeEntryEntity(
                    id = id,
                    projectId = project?.id,
                    startEpochMs = now,
                    endEpochMs = null,
                    note = note,
                    billable = billable ?: project?.billable ?: false,
                    zoneId = ZoneId.systemDefault().id,
                    createdAt = now,
                    updatedAt = now,
                ),
            )
            setTags(id, tagNames)
            q or enqueueInTx(EventType.TIMER_STARTED, id, now)
        }
        if (queued) onEventsQueued()
        return id
    }

    /** @return true, wenn ein laufender Timer gestoppt wurde. */
    suspend fun stopTimer(): Boolean {
        val now = clock()
        var stopped = false
        val queued = db.withTransaction {
            stopped = entries.getRunning().isNotEmpty()
            stopRunningInTx(now)
        }
        if (queued) onEventsQueued()
        return stopped
    }

    private suspend fun stopRunningInTx(now: Long): Boolean {
        var queued = false
        for (running in entries.getRunning()) {
            entries.upsert(running.copy(endEpochMs = maxOf(now, running.startEpochMs), updatedAt = now))
            queued = enqueueInTx(EventType.TIMER_STOPPED, running.id, now) || queued
        }
        return queued
    }

    // ------------------------------------------------------------ Einträge

    suspend fun saveEntry(draft: EntryDraft): String {
        require(draft.endEpochMs == null || draft.endEpochMs >= draft.startEpochMs) {
            "Ende liegt vor dem Beginn"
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
                        entries.upsert(other.copy(endEpochMs = maxOf(now, other.startEpochMs), updatedAt = now))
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
            q
        }
        if (queued) onEventsQueued()
    }

    private suspend fun setTags(entryId: String, names: List<String>) {
        entries.clearTags(entryId)
        val ids = names.map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }.map { name ->
            catalog.findTagByName(name)?.id ?: UUID.randomUUID().toString().also {
                catalog.upsertTag(TagEntity(it, name))
            }
        }
        if (ids.isNotEmpty()) entries.addTags(ids.map { EntryTagCrossRef(entryId, it) })
    }

    // ------------------------------------------------------------ Stammdaten

    suspend fun saveClient(client: ClientEntity) = catalog.upsertClient(client)
    suspend fun deleteClient(client: ClientEntity) = catalog.deleteClient(client)
    suspend fun saveProject(project: ProjectEntity) = catalog.upsertProject(project)
    suspend fun deleteProject(project: ProjectEntity) = catalog.deleteProject(project)
    suspend fun saveTag(tag: TagEntity) = catalog.upsertTag(tag)
    suspend fun deleteTag(tag: TagEntity) = catalog.deleteTag(tag)
    suspend fun findProject(idOrName: String) = catalog.findProject(idOrName)

    /** Sucht ein Projekt per ID oder Name; legt es bei Bedarf an (für Befehle von außen). */
    suspend fun findOrCreateProject(idOrName: String): ProjectEntity =
        catalog.findProject(idOrName) ?: ProjectEntity(UUID.randomUUID().toString(), idOrName.trim()).also {
            catalog.upsertProject(it)
        }

    // ------------------------------------------------------------ Schnittstellen

    suspend fun saveConnector(connector: ConnectorEntity) {
        integration.upsertConnector(connector)
        onEventsQueued()
    }

    suspend fun deleteConnector(connector: ConnectorEntity) = integration.deleteConnector(connector)
    suspend fun getConnector(id: String) = integration.getConnector(id)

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
            app.zeiterfassung.integration.EntryDto(
                id = "test-" + UUID.randomUUID().toString().take(8),
                start = EventMapper.isoAt(now - 3_600_000, zone),
                end = EventMapper.isoAt(now, zone),
                timezone = zone.id,
                localDate = java.time.LocalDate.now(zone).toString(),
                breakSeconds = 0,
                durationSeconds = 3600,
                running = false,
                billable = false,
                note = "Testereignis aus der Zeiterfassung",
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
}
