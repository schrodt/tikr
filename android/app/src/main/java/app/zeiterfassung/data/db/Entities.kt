package app.zeiterfassung.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Junction
import androidx.room.PrimaryKey
import androidx.room.Relation
import kotlinx.serialization.Serializable

@Serializable
@Entity(tableName = "clients")
data class ClientEntity(
    @PrimaryKey val id: String,
    val name: String,
    val archived: Boolean = false,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Serializable
@Entity(
    tableName = "projects",
    foreignKeys = [
        ForeignKey(
            entity = ClientEntity::class,
            parentColumns = ["id"],
            childColumns = ["clientId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("clientId")],
)
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val clientId: String? = null,
    /** ARGB-Farbe. */
    val color: Long = 0xFF1F5F8B,
    val hourlyRate: Double? = null,
    val billable: Boolean = true,
    val archived: Boolean = false,
    /** Frei wählbare Kennung im Zielsystem (z. B. Jira-Ticket, Kostenstelle). */
    val externalRef: String? = null,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Serializable
@Entity(tableName = "tags", indices = [Index(value = ["name"], unique = true)])
data class TagEntity(
    @PrimaryKey val id: String,
    val name: String,
    @ColumnInfo(defaultValue = "0") val updatedAt: Long = 0,
)

@Serializable
@Entity(
    tableName = "time_entries",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("projectId"), Index("startEpochMs"), Index("endEpochMs")],
)
data class TimeEntryEntity(
    @PrimaryKey val id: String,
    val projectId: String?,
    val startEpochMs: Long,
    /** null = Timer läuft. */
    val endEpochMs: Long?,
    val breakSeconds: Long = 0,
    val note: String = "",
    val billable: Boolean = false,
    /** Zeitzone, in der der Eintrag erfasst wurde (für Tageszuordnung). */
    val zoneId: String,
    val createdAt: Long,
    val updatedAt: Long,
    /** Gesetzt, solange gerade eine Pause läuft (Beginn der Pause). */
    @ColumnInfo(defaultValue = "NULL") val pauseStartedAtMs: Long? = null,
)

/** Merkt sich Löschungen, damit sie beim Gerätesync auf andere Geräte übertragen werden. */
@Serializable
@Entity(tableName = "tombstones")
data class TombstoneEntity(
    @PrimaryKey val id: String,
    /** entry, project, client oder tag */
    val kind: String,
    val deletedAt: Long,
)

@Entity(
    tableName = "entry_tags",
    primaryKeys = ["entryId", "tagId"],
    foreignKeys = [
        ForeignKey(
            entity = TimeEntryEntity::class,
            parentColumns = ["id"],
            childColumns = ["entryId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = TagEntity::class,
            parentColumns = ["id"],
            childColumns = ["tagId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("tagId")],
)
data class EntryTagCrossRef(
    val entryId: String,
    val tagId: String,
)

/** Eine eingerichtete Schnittstelle (Webhook, Broadcast, ...). */
@Entity(tableName = "connectors")
data class ConnectorEntity(
    @PrimaryKey val id: String,
    val name: String,
    /** Siehe [app.zeiterfassung.integration.ConnectorType]. */
    val type: String,
    val enabled: Boolean = true,
    /** Typabhängige Einstellungen als JSON. */
    val configJson: String,
    /** Kommagetrennte Ereignistypen; leer = alle. */
    val eventFilter: String = "",
    val createdAt: Long,
)

/** Transaktionaler Ausgang: jedes Ereignis wird zusammen mit der Datenänderung gespeichert. */
@Entity(tableName = "outbox_events", indices = [Index("createdAt")])
data class OutboxEventEntity(
    @PrimaryKey val eventId: String,
    val type: String,
    val entryId: String?,
    val payloadJson: String,
    val createdAt: Long,
)

@Entity(
    tableName = "deliveries",
    primaryKeys = ["eventId", "connectorId"],
    foreignKeys = [
        ForeignKey(
            entity = OutboxEventEntity::class,
            parentColumns = ["eventId"],
            childColumns = ["eventId"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = ConnectorEntity::class,
            parentColumns = ["id"],
            childColumns = ["connectorId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("connectorId"), Index("status", "nextAttemptAt")],
)
data class DeliveryEntity(
    val eventId: String,
    val connectorId: String,
    val status: String = DeliveryStatus.PENDING,
    val attempts: Int = 0,
    val nextAttemptAt: Long,
    val lastError: String? = null,
    val updatedAt: Long,
)

object DeliveryStatus {
    const val PENDING = "PENDING"
    const val DONE = "DONE"
    const val FAILED = "FAILED"
}

// ------------------------------------------------------------------ Relationen

data class ProjectWithClient(
    @Embedded val project: ProjectEntity,
    @Relation(parentColumn = "clientId", entityColumn = "id")
    val client: ClientEntity?,
)

data class EntryWithDetails(
    @Embedded val entry: TimeEntryEntity,
    @Relation(entity = ProjectEntity::class, parentColumn = "projectId", entityColumn = "id")
    val project: ProjectWithClient?,
    @Relation(
        parentColumn = "id",
        entityColumn = "id",
        associateBy = Junction(EntryTagCrossRef::class, parentColumn = "entryId", entityColumn = "tagId"),
    )
    val tags: List<TagEntity>,
)

data class PendingDelivery(
    @Embedded val delivery: DeliveryEntity,
    val payloadJson: String,
    val type: String,
    val createdAt: Long,
)

data class DeliveryStats(
    val connectorId: String,
    val pending: Int,
    val failed: Int,
    val done: Int,
    val lastError: String?,
)

/**
 * Merkt sich je Schnittstelle, was für einen Eintrag beim Ziel liegt (z. B. die in TMetric
 * geschriebenen Zeiträume), damit Änderungen und Löschungen nachgezogen werden können.
 */
@Entity(tableName = "remote_links", primaryKeys = ["connectorId", "entryId"])
data class RemoteLinkEntity(
    val connectorId: String,
    val entryId: String,
    /** Zielabhängige Daten als JSON. */
    val dataJson: String,
    val updatedAt: Long,
)
