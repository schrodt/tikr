package app.zeiterfassung.integration

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Version des Ereignisformats. Bei inkompatiblen Änderungen erhöhen. */
const val SCHEMA_VERSION = 1

enum class EventType(val wire: String, val label: String) {
    TIMER_STARTED("timer.started", "Timer gestartet"),
    TIMER_STOPPED("timer.stopped", "Timer gestoppt"),
    PAUSE_STARTED("pause.started", "Pause begonnen"),
    PAUSE_ENDED("pause.ended", "Pause beendet"),
    ENTRY_CREATED("entry.created", "Eintrag angelegt"),
    ENTRY_UPDATED("entry.updated", "Eintrag geändert"),
    ENTRY_DELETED("entry.deleted", "Eintrag gelöscht"),
    TEST("test", "Testereignis"),
    ;

    companion object {
        fun fromWire(value: String): EventType? = entries.firstOrNull { it.wire == value }
    }
}

@OptIn(ExperimentalSerializationApi::class)
val PayloadJson = Json {
    encodeDefaults = true
    explicitNulls = true
    ignoreUnknownKeys = true
    prettyPrint = false
}

@Serializable
data class ClientDto(
    val id: String,
    val name: String,
)

@Serializable
data class ProjectDto(
    val id: String,
    val name: String,
    val color: String? = null,
    val client: ClientDto? = null,
    @SerialName("hourly_rate") val hourlyRate: Double? = null,
    @SerialName("external_ref") val externalRef: String? = null,
)

@Serializable
data class EntryDto(
    val id: String,
    /** ISO-8601 mit Offset, z. B. 2026-12-01T08:00:00+01:00 */
    val start: String,
    val end: String?,
    val timezone: String,
    @SerialName("local_date") val localDate: String,
    @SerialName("break_seconds") val breakSeconds: Long,
    /** Nettodauer (ohne Pause); null solange der Timer läuft. */
    @SerialName("duration_seconds") val durationSeconds: Long?,
    val running: Boolean,
    /** true, solange gerade eine Pause läuft. */
    val paused: Boolean = false,
    val billable: Boolean,
    val note: String,
    val tags: List<String>,
    val project: ProjectDto?,
    @SerialName("created_at") val createdAt: String,
    @SerialName("updated_at") val updatedAt: String,
    /** Abweichung von der TMetric-Vorgabe des Projekts; null = Vorgabe. */
    @SerialName("send_to_tmetric") val sendToTMetric: Boolean? = null,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class EventDto(
    @EncodeDefault @SerialName("schema_version") val schemaVersion: Int = SCHEMA_VERSION,
    @SerialName("event_id") val eventId: String,
    val event: String,
    @SerialName("occurred_at") val occurredAt: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("app_version") val appVersion: String,
    val entry: EntryDto?,
)
