package app.tikr.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface CatalogDao {
    @Query("SELECT date FROM days_off WHERE off = 1 ORDER BY date DESC")
    fun observeDaysOff(): Flow<List<String>>

    @Query("SELECT date FROM days_off WHERE off = 1")
    suspend fun daysOff(): List<String>

    @Upsert suspend fun upsertDayOff(item: DayOffEntity)

    @Query("SELECT * FROM clients ORDER BY archived, name COLLATE NOCASE")
    fun observeClients(): Flow<List<ClientEntity>>

    @Transaction
    @Query("SELECT * FROM projects ORDER BY archived, name COLLATE NOCASE")
    fun observeProjects(): Flow<List<ProjectWithClient>>

    @Query("SELECT * FROM tags ORDER BY name COLLATE NOCASE")
    fun observeTags(): Flow<List<TagEntity>>

    @Upsert suspend fun upsertClient(client: ClientEntity)
    @Upsert suspend fun upsertProject(project: ProjectEntity)
    @Upsert suspend fun upsertTag(tag: TagEntity)
    @Delete suspend fun deleteClient(client: ClientEntity)
    @Delete suspend fun deleteProject(project: ProjectEntity)
    @Delete suspend fun deleteTag(tag: TagEntity)

    @Query("SELECT * FROM projects WHERE id = :idOrName OR name = :idOrName COLLATE NOCASE LIMIT 1")
    suspend fun findProject(idOrName: String): ProjectEntity?

    @Query("SELECT * FROM tags WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun findTagByName(name: String): TagEntity?
}

@Dao
interface EntryDao {
    @Transaction
    @Query(
        """SELECT * FROM time_entries
           WHERE startEpochMs < :toMs AND (endEpochMs IS NULL OR endEpochMs > :fromMs)
           ORDER BY startEpochMs DESC""",
    )
    fun observeRange(fromMs: Long, toMs: Long): Flow<List<EntryWithDetails>>

    @Transaction
    @Query(
        """SELECT * FROM time_entries
           WHERE startEpochMs < :toMs AND (endEpochMs IS NULL OR endEpochMs > :fromMs)
           ORDER BY startEpochMs""",
    )
    suspend fun getRange(fromMs: Long, toMs: Long): List<EntryWithDetails>

    @Transaction
    @Query("SELECT * FROM time_entries ORDER BY startEpochMs")
    suspend fun getAll(): List<EntryWithDetails>

    @Transaction
    @Query("SELECT * FROM time_entries WHERE endEpochMs IS NULL ORDER BY startEpochMs DESC LIMIT 1")
    fun observeRunning(): Flow<EntryWithDetails?>

    @Query("SELECT * FROM time_entries WHERE endEpochMs IS NULL")
    suspend fun getRunning(): List<TimeEntryEntity>

    @Transaction
    @Query("SELECT * FROM time_entries WHERE id = :id")
    suspend fun getDetails(id: String): EntryWithDetails?

    @Query("SELECT * FROM time_entries WHERE id = :id")
    suspend fun get(id: String): TimeEntryEntity?

    @Upsert suspend fun upsert(entry: TimeEntryEntity)
    @Delete suspend fun delete(entry: TimeEntryEntity)

    @Query("DELETE FROM entry_tags WHERE entryId = :entryId")
    suspend fun clearTags(entryId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTags(refs: List<EntryTagCrossRef>)

    /** Zuletzt verwendete Projekte, für die Schnellauswahl beim Timer. */
    @Query(
        """SELECT projectId FROM time_entries WHERE projectId IS NOT NULL
           GROUP BY projectId ORDER BY MAX(startEpochMs) DESC LIMIT :limit""",
    )
    fun observeRecentProjectIds(limit: Int): Flow<List<String>>
}

@Dao
interface IntegrationDao {
    @Query("SELECT * FROM connectors ORDER BY name COLLATE NOCASE")
    fun observeConnectors(): Flow<List<ConnectorEntity>>

    @Query("SELECT * FROM connectors WHERE enabled = 1")
    suspend fun getEnabledConnectors(): List<ConnectorEntity>

    @Query("SELECT * FROM connectors WHERE id = :id")
    suspend fun getConnector(id: String): ConnectorEntity?

    @Upsert suspend fun upsertConnector(connector: ConnectorEntity)

    @Query("SELECT * FROM remote_links WHERE connectorId = :connectorId AND entryId = :entryId")
    suspend fun getLink(connectorId: String, entryId: String): RemoteLinkEntity?

    @Upsert suspend fun upsertLink(link: RemoteLinkEntity)

    @Query("DELETE FROM remote_links WHERE connectorId = :connectorId AND entryId = :entryId")
    suspend fun deleteLink(connectorId: String, entryId: String)

    /** Zustellungen an eine Verbindung, die noch nicht angekommen sind. */
    @Query(
        "SELECT DISTINCT e.entryId FROM outbox_events e JOIN deliveries d ON d.eventId = e.eventId " +
            "WHERE d.connectorId = :connectorId AND d.status != 'DONE' AND e.entryId IS NOT NULL",
    )
    suspend fun openEntryIds(connectorId: String): List<String>

    @Query(
        "DELETE FROM deliveries WHERE connectorId = :connectorId AND status != 'DONE' AND eventId IN " +
            "(SELECT eventId FROM outbox_events WHERE entryId IN (:entryIds))",
    )
    suspend fun dropOpenDeliveries(connectorId: String, entryIds: List<String>)

    @Query("SELECT entryId FROM remote_links WHERE connectorId = :connectorId")
    suspend fun linkedEntryIds(connectorId: String): List<String>

    @Query("SELECT * FROM remote_links WHERE connectorId = :connectorId")
    suspend fun getLinks(connectorId: String): List<RemoteLinkEntity>

    @Upsert suspend fun upsertLinks(links: List<RemoteLinkEntity>)

    @Query("SELECT * FROM connectors WHERE type = :type")
    suspend fun connectorsOfType(type: String): List<ConnectorEntity>

    @Query("DELETE FROM remote_links WHERE connectorId = :connectorId")
    suspend fun deleteLinks(connectorId: String)
    @Delete suspend fun deleteConnector(connector: ConnectorEntity)

    @Insert suspend fun insertEvent(event: OutboxEventEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertDeliveries(deliveries: List<DeliveryEntity>)

    /** Fällige Zustellungen, pro Schnittstelle in Entstehungsreihenfolge. */
    @Query(
        """SELECT d.*, e.payloadJson AS payloadJson, e.type AS type, e.createdAt AS createdAt
           FROM deliveries d JOIN outbox_events e ON e.eventId = d.eventId
           WHERE d.status = 'PENDING'
           ORDER BY d.connectorId, e.createdAt""",
    )
    suspend fun getPending(): List<PendingDelivery>

    @Query(
        """UPDATE deliveries SET status = :status, attempts = :attempts, nextAttemptAt = :nextAttemptAt,
           lastError = :error, updatedAt = :now WHERE eventId = :eventId AND connectorId = :connectorId""",
    )
    suspend fun updateDelivery(
        eventId: String,
        connectorId: String,
        status: String,
        attempts: Int,
        nextAttemptAt: Long,
        error: String?,
        now: Long,
    )

    @Query(
        """UPDATE deliveries SET status = 'PENDING', attempts = 0, nextAttemptAt = :now, updatedAt = :now
           WHERE status = 'FAILED'""",
    )
    suspend fun retryFailed(now: Long)

    @Query("UPDATE deliveries SET nextAttemptAt = :now, attempts = 0 WHERE connectorId = :connectorId AND status = 'PENDING'")
    suspend fun retryPending(connectorId: String, now: Long)

    @Query(
        """SELECT connectorId,
             SUM(CASE WHEN status = 'PENDING' THEN 1 ELSE 0 END) AS pending,
             SUM(CASE WHEN status = 'FAILED' THEN 1 ELSE 0 END) AS failed,
             SUM(CASE WHEN status = 'DONE' THEN 1 ELSE 0 END) AS done,
             (SELECT lastError FROM deliveries d2 WHERE d2.connectorId = deliveries.connectorId
                AND lastError IS NOT NULL ORDER BY updatedAt DESC LIMIT 1) AS lastError,
             MIN(CASE WHEN status = 'FAILED' THEN updatedAt END) AS firstFailedAt,
             (SELECT MIN(o.createdAt) FROM deliveries d3 JOIN outbox_events o ON o.eventId = d3.eventId
                WHERE d3.connectorId = deliveries.connectorId AND d3.status = 'PENDING') AS oldestPendingAt
           FROM deliveries GROUP BY connectorId""",
    )
    fun observeStats(): Flow<List<DeliveryStats>>

    /** Alte, vollständig zugestellte Ereignisse aufräumen. */
    @Query(
        """DELETE FROM outbox_events WHERE createdAt < :before AND eventId NOT IN
           (SELECT eventId FROM deliveries WHERE status != 'DONE')""",
    )
    suspend fun pruneDelivered(before: Long)
}

/** Vollständiger Datenbestand für Backup und Gerätesync. */
@Dao
interface SyncDao {
    @Query("SELECT * FROM days_off") suspend fun daysOff(): List<DayOffEntity>
    @Upsert suspend fun upsertDaysOff(items: List<DayOffEntity>)
    @Query("SELECT * FROM clients") suspend fun clients(): List<ClientEntity>
    @Query("SELECT * FROM projects") suspend fun projects(): List<ProjectEntity>
    @Query("SELECT * FROM tags") suspend fun tags(): List<TagEntity>
    @Query("SELECT * FROM time_entries") suspend fun entries(): List<TimeEntryEntity>
    @Query("SELECT * FROM entry_tags") suspend fun entryTags(): List<EntryTagCrossRef>
    @Query("SELECT * FROM tombstones") suspend fun tombstones(): List<TombstoneEntity>

    @Upsert suspend fun upsertClients(items: List<ClientEntity>)
    @Upsert suspend fun upsertProjects(items: List<ProjectEntity>)
    @Upsert suspend fun upsertTags(items: List<TagEntity>)
    @Upsert suspend fun upsertEntries(items: List<TimeEntryEntity>)
    @Upsert suspend fun upsertTombstones(items: List<TombstoneEntity>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertEntryTags(items: List<EntryTagCrossRef>)

    @Query("DELETE FROM entry_tags WHERE entryId IN (:entryIds)") suspend fun clearEntryTags(entryIds: List<String>)
    @Query("DELETE FROM time_entries WHERE id IN (:ids)") suspend fun deleteEntries(ids: List<String>)
    @Query("DELETE FROM projects WHERE id IN (:ids)") suspend fun deleteProjects(ids: List<String>)
    @Query("DELETE FROM clients WHERE id IN (:ids)") suspend fun deleteClients(ids: List<String>)
    @Query("DELETE FROM tags WHERE id IN (:ids)") suspend fun deleteTags(ids: List<String>)
    @Query("DELETE FROM tombstones WHERE id IN (:ids)") suspend fun deleteTombstones(ids: List<String>)
}

@Dao
interface ImportDao {
    @Query("SELECT * FROM calendar_suggestions WHERE status = 'OPEN' ORDER BY startEpochMs")
    fun observeOpen(): Flow<List<CalendarSuggestionEntity>>

    @Query("SELECT * FROM calendar_suggestions WHERE id = :id")
    suspend fun get(id: String): CalendarSuggestionEntity?

    @Query("SELECT * FROM calendar_suggestions WHERE calendarHref = :href AND endEpochMs >= :fromMs")
    suspend fun inWindow(href: String, fromMs: Long): List<CalendarSuggestionEntity>

    @Upsert suspend fun upsert(items: List<CalendarSuggestionEntity>)

    /** Übernommene und verworfene Vorschläge (für das lokale Backup). */
    @Query("SELECT * FROM calendar_suggestions WHERE status != 'OPEN'")
    suspend fun decided(): List<CalendarSuggestionEntity>

    @Query("SELECT id FROM calendar_suggestions WHERE status != 'OPEN'")
    suspend fun decidedIds(): List<String>

    @Query("UPDATE calendar_suggestions SET status = :status, entryId = :entryId, updatedAt = :now WHERE id = :id")
    suspend fun setStatus(id: String, status: String, entryId: String?, now: Long)

    @Query("DELETE FROM calendar_suggestions WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    /** Offene Vorschläge nicht mehr gewählter Kalender und alte erledigte Vorschläge entfernen. */
    @Query("DELETE FROM calendar_suggestions WHERE (status = 'OPEN' AND calendarHref NOT IN (:keepHrefs)) OR endEpochMs < :before")
    suspend fun prune(keepHrefs: List<String>, before: Long)

    @Query("SELECT * FROM assignment_rules ORDER BY learned, keyword COLLATE NOCASE")
    fun observeRules(): Flow<List<AssignmentRuleEntity>>

    @Query("SELECT * FROM assignment_rules")
    suspend fun rules(): List<AssignmentRuleEntity>

    @Upsert suspend fun upsertRule(rule: AssignmentRuleEntity)

    @Query("DELETE FROM assignment_rules WHERE id = :id")
    suspend fun deleteRule(id: String)

    @Query("DELETE FROM assignment_rules WHERE learned = 1 AND keyword = :keyword")
    suspend fun deleteLearned(keyword: String)
}
