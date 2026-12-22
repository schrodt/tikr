package app.tikr.data

import kotlinx.coroutines.flow.map
import java.time.LocalDate
import app.tikr.data.db.DayOffEntity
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
import app.tikr.integration.EventMapper.withoutContent
import app.tikr.integration.EventType
import app.tikr.integration.OwnServer
import app.tikr.integration.ProjectDirectory
import app.tikr.integration.TargetStep
import app.tikr.integration.Targets
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.integration.EventDto
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import app.tikr.data.db.BreakPeriod
import app.tikr.domain.validBreaks
import app.tikr.overview.OverviewStore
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
    /** Abweichungen je Verbindung außer TMetric; null = bisherige behalten. */
    val targetOverrides: Map<String, Boolean>? = null,
    /** Position und Art (#59, #60) ausdrücklich setzen. */
    val orderLine: String? = null,
    val timeType: String? = null,
    val setOverview: Boolean = false,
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
    /** Zuletzt geladene Liste der Projektübersicht, für Position und Art. */
    private val overviewList: () -> app.tikr.overview.OverviewList? = { null },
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

    // ------------------------------------------------------------ Tage ohne Soll (#64)

    /** Markierte Tage, neuester zuerst. */
    fun observeDaysOff(): Flow<List<LocalDate>> = catalog.observeDaysOff().map { list -> list.mapNotNull(::parseDay) }

    suspend fun daysOff(): Set<LocalDate> = catalog.daysOff().mapNotNull(::parseDay).toSet()

    suspend fun setDayOff(date: LocalDate, off: Boolean) = catalog.upsertDayOff(DayOffEntity(date.toString(), off, clock()))

    private fun parseDay(text: String) = runCatching { LocalDate.parse(text) }.getOrNull()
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
            val (orderLine, timeType) = overviewFields(project, null, null)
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
                    orderLine = orderLine,
                    timeType = timeType,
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
            val done = finish(running, end, isPrivate(running.projectId)).copy(updatedAt = now)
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

    /** Position und Art passend zum Projekt; ohne eingeschaltete Projektübersicht bleibt alles, wie es ist. */
    private suspend fun overviewFields(project: ProjectEntity?, line: String?, type: String?): Pair<String?, String?> {
        if (integration.getEnabledConnectors().none { it.type == ConnectorType.PROJECT_OVERVIEW.name }) return line to type
        val list = overviewList() ?: return line to type
        return app.tikr.overview.overviewFields(list, project != null, app.tikr.overview.overviewNumber(project?.externalRef), line, type)
    }

    /** Position und Art des Eintrags ändern (Schnellwahl auf „Heute“). */
    suspend fun setOverviewFields(entryId: String, line: String?, type: String?) {
        val now = clock()
        val queued = db.withTransaction {
            val entry = entries.get(entryId) ?: return@withTransaction false
            val (l, t) = overviewFields(entry.projectId?.let { catalog.findProject(it) }, line, type)
            entries.upsert(entry.copy(orderLine = l, timeType = t, updatedAt = now))
            enqueueInTx(EventType.ENTRY_UPDATED, entryId, now, previous = entry)
        }
        if (queued) onEventsQueued()
    }

    /** Tage ohne Soll aus der Projektübersicht (#64). Eine Wahl von Hand hat Vorrang. */
    suspend fun applyRemoteDaysOff(dates: List<String>) = db.withTransaction {
        val known = sync.daysOff().map { it.date }.toSet()
        dates.mapNotNull(::parseDay).map { it.toString() }.filter { it !in known }
            // updatedAt 0 = von außen; jede Wahl von Hand ist neuer.
            .forEach { catalog.upsertDayOff(DayOffEntity(it, true, 0)) }
    }

    private suspend fun isPrivate(projectId: String?): Boolean =
        projectId != null && catalog.findProject(projectId)?.isPrivate == true

    /** Laufenden Eintrag beenden: offene Pause abschließen, ggf. gesetzliche Mindestpause anwenden. */
    private fun finish(running: TimeEntryEntity, now: Long, private: Boolean): TimeEntryEntity {
        val end = maxOf(now, running.startEpochMs)
        var breakSeconds = running.copy(endEpochMs = end).effectiveBreakSeconds(end)
        val breaks = running.breaks + listOfNotNull(running.pauseStartedAtMs?.let { BreakPeriod(it, end) })
        // Gesetzliche Pausen gelten nur für Arbeitszeit.
        if (settings.current.autoLegalBreaks && !private) {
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
            // Ohne eigene Angabe bleiben Position und Art; bei Projektwechsel gilt wieder die Voreinstellung.
            val moved = existing != null && existing.projectId != project?.id
            val (orderLine, timeType) = overviewFields(
                project,
                if (draft.setOverview) draft.orderLine else existing?.orderLine.takeUnless { moved },
                if (draft.setOverview) draft.timeType else existing?.timeType.takeUnless { moved },
            )
            if (draft.endEpochMs == null) {
                // Ein Eintrag ohne Ende ist ein laufender Timer; es darf nur einen geben.
                for (other in entries.getRunning()) {
                    if (other.id != id) {
                        entries.upsert(finish(other, now, isPrivate(other.projectId)))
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
                    targetOverrides = draft.targetOverrides ?: existing?.targetOverrides.orEmpty(),
                    orderLine = orderLine,
                    timeType = timeType,
                ),
            )
            setTags(id, draft.tagNames)
            val type = when {
                existing == null && draft.endEpochMs == null -> EventType.TIMER_STARTED
                existing == null -> EventType.ENTRY_CREATED
                existing.endEpochMs == null && draft.endEpochMs != null -> EventType.TIMER_STOPPED
                else -> EventType.ENTRY_UPDATED
            }
            enqueueInTx(type, id, now, previous = existing) || q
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
            daysOff = sync.daysOff().sortedBy { it.date },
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
        plan.deleteEntries.chunked(SQL_CHUNK).forEach { sync.deleteEntries(it) }
        plan.deleteProjects.chunked(SQL_CHUNK).forEach { sync.deleteProjects(it) }
        plan.deleteClients.chunked(SQL_CHUNK).forEach { sync.deleteClients(it) }
        plan.deleteTags.chunked(SQL_CHUNK).forEach { sync.deleteTags(it) }
        sync.upsertDaysOff(plan.upsertDaysOff)
        sync.upsertClients(plan.upsertClients)
        sync.upsertTags(plan.upsertTags)
        sync.upsertProjects(plan.upsertProjects)
        sync.upsertEntries(plan.upsertEntries.map { it.entry })
        val ids = plan.upsertEntries.map { it.entry.id }
        ids.chunked(SQL_CHUNK).forEach { sync.clearEntryTags(it) }
        sync.insertEntryTags(plan.upsertEntries.flatMap { e -> e.tagIds.map { EntryTagCrossRef(e.entry.id, it) } })
        val keep = plan.tombstones.map { it.id }.toSet()
        sync.tombstones().map { it.id }.filter { it !in keep }.chunked(SQL_CHUNK).forEach { sync.deleteTombstones(it) }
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
        // Wer die Verbindung neu aufbaut (Einstellungen, Nextcloud), kennt die Projektwahl nicht: behalten.
        val keep = connector.projectRules ?: integration.getConnector(connector.id)?.projectRules
        val next = connector.copy(projectRules = keep)
        integration.upsertConnector(next)
        connectorSaved?.invoke(next)
        onEventsQueued()
    }

    // ------------------------------------------------------------ Ziele je Projekt (#55)

    /** Was die Ziel-Regeln über die Projekte wissen müssen. */
    suspend fun projectDirectory(): ProjectDirectory =
        Targets.directory(catalog.observeProjects().first().map { it.project }, integration.observeConnectors().first())

    /**
     * Was eine Änderung der Verbindung von [old] zu [new] für vorhandene Einträge bedeutet: was dort schon
     * liegen kann und wegfällt, und was neu dazukommt. Leer = keine Rückfrage nötig.
     */
    suspend fun planTargetChange(
        old: ConnectorEntity,
        new: ConnectorEntity,
        /** Projektangaben nach der Änderung, falls sich auch ein Projekt ändert (z. B. privat wird). */
        after: ProjectDirectory? = null,
    ): List<TargetStep> {
        val all = entries.getAll().map { it.entry }
        val before = projectDirectory()
        val then = after ?: before
        var removed = all.filter { Targets.sends(old, it, before) && !Targets.sends(new, it, then) }
        if (old.type == ConnectorType.TMETRIC.name) {
            // TMetric merkt sich, was dort liegt. Von dort Übernommenes bleibt unangetastet.
            val links = integration.getLinks(old.id).associateBy { it.entryId }
            val open = integration.openEntryIds(old.id).toSet()
            removed = removed.filter { e ->
                val link = links[e.id]
                (link != null || e.id in open) && link?.dataJson?.contains("\"imported\":true") != true
            }
        }
        val forced = Targets.newlyForced(old, new)
        val added = if (!new.enabled) emptyList()
        else all.filter {
            it.endEpochMs != null && Targets.sends(new, it, then) &&
                (!Targets.sends(old, it, before) || (it.projectId in forced && it.sendToTMetric == null))
        }
        val reportOnly = new.type == ConnectorType.BROADCAST.name ||
            (new.type == ConnectorType.WEBHOOK.name && !OwnServer.isOwnServer(new))
        fun step(list: List<TimeEntryEntity>, remove: Boolean) = TargetStep(
            new.id, new.name, remove, list.map { it.id }, list.minOf { it.startEpochMs }, reportOnly,
            canRemove = ConnectorFactory.accepts(new, EventType.ENTRY_DELETED.wire),
        )
        return listOfNotNull(
            removed.takeIf { it.isNotEmpty() }?.let { step(it, remove = true) },
            added.takeIf { it.isNotEmpty() }?.let { step(it, remove = false) },
        )
    }

    /**
     * Speichert die geänderten Verbindungen. [confirmed] sind die Rückfragen, die bejaht wurden: dort
     * entfernen bzw. vorhandene Einträge nachliefern. Alles andere bleibt im Ziel unangetastet.
     */
    suspend fun applyTargetChange(connectors: List<ConnectorEntity>, confirmed: List<TargetStep> = emptyList()) {
        connectors.forEach { saveConnector(it) }
        for (step in confirmed) {
            val ids = step.entryIds.toSet()
            val list = entries.getAll().filter { it.entry.id in ids }
            if (step.remove) {
                // Noch nicht Zugestelltes darf den Eintrag nicht nachträglich wieder anlegen.
                db.withTransaction { ids.chunked(SQL_CHUNK).forEach { integration.dropOpenDeliveries(step.connectorId, it) } }
                queue(step.connectorId, list, EventType.ENTRY_DELETED)
            } else {
                queue(step.connectorId, list, EventType.ENTRY_UPDATED)
            }
        }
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
        val c = integration.getConnector(connectorId) ?: return 0
        if (Targets.isOverview(c) && OverviewStore.active(integration.getEnabledConnectors())?.id != c.id) return 0
        val projects = projectDirectory()
        return queue(connectorId, list.filter { Targets.sends(c, it.entry, projects) }, EventType.ENTRY_UPDATED)
    }

    private suspend fun queue(connectorId: String, list: List<EntryWithDetails>, type: EventType): Int {
        val now = clock()
        db.withTransaction {
            for (details in list) {
                val eventId = UUID.randomUUID().toString()
                val event = EventMapper.toEvent(
                    type, eventId, EventMapper.toEntryDto(details).let { if (type == EventType.ENTRY_DELETED) it.withoutContent() else it }, now,
                    settings.current.deviceId, appVersion,
                )
                integration.insertEvent(
                    OutboxEventEntity(
                        eventId = eventId,
                        type = type.wire,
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
    /** Wartende Zustellungen sofort erneut versuchen, z. B. nachdem die Einrichtung ergänzt wurde. */
    suspend fun retryWaiting(connectorId: String) {
        integration.retryPending(connectorId, clock())
        onEventsQueued()
    }

    suspend fun getConnector(id: String) = integration.getConnector(id)

    /**
     * TMetric-Zuordnung eines Projekts festlegen (aus dem Projekt-Dialog): [choice] ist eine TMetric-Projekt-ID
     * oder -1 für „automatisch“. Ob das Projekt übertragen wird, regelt „Übertragen an“ ([Targets]).
     * Gilt für alle TMetric-Schnittstellen; vorhandene Einträge des Projekts werden nachgezogen.
     */
    suspend fun setTMetricChoice(projectId: String, choice: Long?) {
        val json = app.tikr.integration.PayloadJson
        val serializer = app.tikr.tmetric.TMetricConfig.serializer()
        for (c in integration.observeConnectors().first().filter { it.type == ConnectorType.TMETRIC.name }) {
            val old = runCatching { json.decodeFromString(serializer, c.configJson) }.getOrNull() ?: continue
            val next = old.copy(
                projectMap = if (choice == null || choice < 0) old.projectMap - projectId else old.projectMap + (projectId to choice),
            )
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
        /** Stand vor der Änderung, um Verbindungen zu erkennen, die den Eintrag jetzt nicht mehr bekommen. */
        previous: TimeEntryEntity? = null,
    ): Boolean {
        val enabled = integration.getEnabledConnectors().let { all ->
            // Geteilte Zeiten gehen nur an die Projektübersicht, von der auch die Liste stammt.
            val overview = OverviewStore.active(all)?.id
            all.filter { !Targets.isOverview(it) || it.id == overview }
        }
        if (enabled.isEmpty()) return false
        val details = preloaded ?: entries.getDetails(entryId) ?: return false
        val projects = projectDirectory()
        val receivers = enabled.filter { Targets.sends(it, details.entry, projects) && ConnectorFactory.accepts(it, type.wire) }
        // Durch Projektwechsel oder eigene Wahl herausgefallen: dort entfernen.
        val dropped = if (previous == null) emptyList() else enabled.filter {
            Targets.sends(it, previous, projects) && !Targets.sends(it, details.entry, projects) &&
                ConnectorFactory.accepts(it, EventType.ENTRY_DELETED.wire)
        }
        for ((eventType, connectors) in listOf(type to receivers, EventType.ENTRY_DELETED to dropped)) {
            if (connectors.isEmpty()) continue
            val eventId = UUID.randomUUID().toString()
            val dto = EventMapper.toEntryDto(details)
            val event = EventMapper.toEvent(
                // Herausgefallene Ziele erfahren nur, welcher Eintrag weg ist, nicht seinen neuen Inhalt.
                eventType, eventId, if (connectors === dropped) dto.withoutContent() else dto, now,
                settings.current.deviceId, appVersion,
            )
            integration.insertEvent(
                OutboxEventEntity(
                    eventId = eventId,
                    type = eventType.wire,
                    entryId = entryId,
                    payloadJson = PayloadJson.encodeToString(EventDto.serializer(), event),
                    createdAt = now,
                ),
            )
            integration.insertDeliveries(
                connectors.map { DeliveryEntity(eventId = eventId, connectorId = it.id, nextAttemptAt = now, updatedAt = now) },
            )
        }
        return receivers.isNotEmpty() || dropped.isNotEmpty()
    }

    private companion object {
        /** SQLite erlaubt je Abfrage nur begrenzt viele Werte (bis Android 11: 999). */
        const val SQL_CHUNK = 500
    }
}
