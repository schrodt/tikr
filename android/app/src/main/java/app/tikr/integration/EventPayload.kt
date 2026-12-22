package app.tikr.integration

import androidx.annotation.StringRes
import app.tikr.R
import app.tikr.i18n.tr
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Version des Ereignisformats. Bei inkompatiblen Änderungen erhöhen. */
const val SCHEMA_VERSION = 1

enum class EventType(val wire: String, @StringRes val labelRes: Int) {
    TIMER_STARTED("timer.started", R.string.conn_event_timer_started),
    TIMER_STOPPED("timer.stopped", R.string.conn_event_timer_stopped),
    PAUSE_STARTED("pause.started", R.string.conn_event_pause_started),
    PAUSE_ENDED("pause.ended", R.string.conn_event_pause_ended),
    ENTRY_CREATED("entry.created", R.string.conn_event_entry_created),
    ENTRY_UPDATED("entry.updated", R.string.conn_event_entry_updated),
    ENTRY_DELETED("entry.deleted", R.string.conn_event_entry_deleted),
    TEST("test", R.string.conn_event_test),
    ;

    /** Anzeigename in der App-Sprache (nicht Teil des Ereignisformats). */
    val label: String get() = tr(labelRes)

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

@OptIn(ExperimentalSerializationApi::class)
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
    /** Gestempelte Pausen mit Uhrzeit; ihre Summe ist Teil von [breakSeconds], der Rest hat keine Uhrzeit. */
    val breaks: List<BreakDto> = emptyList(),
    /** Auftragsposition (#59); nur vorhanden, wenn gewählt. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("order_line") val orderLine: String? = null,
    /** Art der Zeit (#60), stabile Kennung; nur vorhanden, wenn gewählt. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) @SerialName("time_type") val timeType: String? = null,
)

/** Eine Pause mit Uhrzeit, ISO-8601 mit Offset wie [EntryDto.start]. */
@Serializable
data class BreakDto(val start: String, val end: String)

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
