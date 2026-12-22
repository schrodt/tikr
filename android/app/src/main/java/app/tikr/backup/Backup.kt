package app.tikr.backup

import app.tikr.data.db.AssignmentRuleEntity
import app.tikr.data.db.CalendarSuggestionEntity
import app.tikr.sync.Snapshot
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Lokales Backup als Datei. Enthält Daten, Regeln, Entscheidungen zu Kalendervorschlägen, Einstellungen
 * und die Verknüpfungen zu TMetric – aber keine Geräte-ID und keinen laufenden Timer. Verbindungen samt
 * Zugangsdaten sind nur auf Wunsch dabei und dann verschlüsselt ([secure]).
 *
 * Versionierung: [format] steigt nur bei inkompatiblen Änderungen; solche Dateien werden abgelehnt.
 * [formatMinor] steigt bei Ergänzungen, die ältere App-Versionen gefahrlos überspringen können.
 */
@Serializable
data class BackupFile(
    val kind: String = KIND,
    val format: Int = FORMAT,
    val formatMinor: Int = FORMAT_MINOR,
    val appVersion: String,
    val createdAt: Long,
    val data: Snapshot,
    val rules: List<AssignmentRuleEntity> = emptyList(),
    /** Übernommene und verworfene Kalendervorschläge, damit sie nicht erneut auftauchen. */
    val suggestions: List<CalendarSuggestionEntity> = emptyList(),
    val settings: BackupSettings? = null,
    val tmetric: List<BackupTMetric> = emptyList(),
    /** Seit Format 1.11: [BackupConnections], mit einem Passwort verschlüsselt. */
    val secure: SecureBlock? = null,
) {
    companion object {
        const val KIND = "tikr-backup"
        const val FORMAT = 1
        const val FORMAT_MINOR = 11 // 11: verschlüsselte Verbindungen (#78), 10: Position und Art an Einträgen (#59, #60), 9: Tage ohne Soll (#64), 8: private Projekte (#63), 7: angehakte Projekte ohne Gegenstück, 6: Ziele je Projekt (#55), 5: Erinnerungen (#24), 4: Dezimalstunden (#21), 2: Pausen mit Uhrzeit an Einträgen (#45), 3: Update-Einstellungen (#47)

        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            prettyPrint = true
        }

        fun fileName(date: java.time.LocalDate) = "tikr-backup-$date.json"
    }

    fun encode(): String = json.encodeToString(serializer(), this)
}

@Serializable
data class BackupSettings(
    val weeklyTargetMinutes: Int,
    val workdays: List<String>,
    val showTimerNotification: Boolean,
    val autoLegalBreaks: Boolean,
    val reportName: String,
    val themeMode: String,
    val dynamicColors: Boolean,
    val minEntryMinutes: Int,
    val notifyProblems: Boolean,
    /** Gewählte App-Sprache, leer = Gerätesprache. */
    val language: String = "",
    /** Seit Format 1.1: Barrierefreiheit. Fehlt in älteren Backups → bisheriger Wert bleibt. */
    val colorVision: String? = null,
    val highContrast: Boolean? = null,
    val vibrate: Boolean? = null,
    /** Seit Format 1.3: Suche nach Updates. */
    val checkUpdates: Boolean? = null,
    val updatePrereleases: Boolean? = null,
    /** Seit Format 1.4. */
    val decimalHours: Boolean? = null,
    /** Seit Format 1.5: Erinnerungen. */
    val remindLong: Boolean? = null,
    val remindLongHours: Int? = null,
    val remindClockOut: Boolean? = null,
    val remindClockOutMinute: Int? = null,
    val remindClockIn: Boolean? = null,
    val remindClockInMinute: Int? = null,
)

/** Verknüpfungen und Zuordnungen eines TMetric-Kontos – ohne Token. */
@Serializable
data class BackupTMetric(
    val accountId: Long,
    val accountName: String = "",
    val links: List<BackupLink> = emptyList(),
    val projectMap: Map<String, Long> = emptyMap(),
    val excludedProjects: Set<String> = emptySet(),
    /** Seit Format 1.6: Projektwahl der Verbindung. */
    val projectRules: String? = null,
    /** Seit Format 1.7: trotz fehlendem Gegenstück angehakte Projekte. */
    val includedUnmatched: Set<String> = emptySet(),
)

@Serializable
data class BackupLink(val entryId: String, val dataJson: String, val updatedAt: Long)

/** Ergebnis des Einlesens einer Datei, bevor etwas geändert wird. */
sealed interface BackupRead {
    data class Ok(val file: BackupFile, val newerMinor: Boolean) : BackupRead
    /** Keine tikr-Backup-Datei (oder beschädigt). */
    data object NotABackup : BackupRead
    /** Aus einer neueren App-Version mit inkompatiblem Format. */
    data class TooNew(val appVersion: String) : BackupRead
}

object BackupCodec {
    fun read(text: String): BackupRead {
        val obj: JsonObject = runCatching { BackupFile.json.parseToJsonElement(text).jsonObject }
            .getOrElse { return BackupRead.NotABackup }
        if (obj["kind"]?.jsonPrimitive?.contentOrNull != BackupFile.KIND) return BackupRead.NotABackup
        val format = obj["format"]?.jsonPrimitive?.intOrNull ?: return BackupRead.NotABackup
        val version = obj["appVersion"]?.jsonPrimitive?.contentOrNull.orEmpty()
        if (format > BackupFile.FORMAT) return BackupRead.TooNew(version)
        val minor = obj["formatMinor"]?.jsonPrimitive?.intOrNull ?: 0
        val file = runCatching { BackupFile.json.decodeFromJsonElement(BackupFile.serializer(), obj) }
            .getOrElse { return BackupRead.NotABackup }
        return BackupRead.Ok(file, newerMinor = format == BackupFile.FORMAT && minor > BackupFile.FORMAT_MINOR)
    }
}

/** Kurzinfo für die Vorschau vor dem Einspielen. */
data class BackupSummary(
    val createdAt: Long,
    val appVersion: String,
    val entries: Int,
    val projects: Int,
    val clients: Int,
    val firstStartMs: Long?,
    val lastStartMs: Long?,
    val hasSettings: Boolean,
) {
    companion object {
        fun of(file: BackupFile): BackupSummary {
            val starts = file.data.entries.map { it.entry.startEpochMs }
            return BackupSummary(
                createdAt = file.createdAt,
                appVersion = file.appVersion,
                entries = file.data.entries.size,
                projects = file.data.projects.size,
                clients = file.data.clients.size,
                firstStartMs = starts.minOrNull(),
                lastStartMs = starts.maxOrNull(),
                hasSettings = file.settings != null,
            )
        }
    }
}

enum class ImportMode { MERGE, REPLACE }

data class ImportResult(
    /** Anzahl lokaler Änderungen an Kunden, Projekten, Tags und Einträgen. */
    val changes: Int,
    val rules: Int,
    /** TMetric-Verknüpfungen, die sofort zugeordnet wurden. */
    val linksAttached: Int,
    /** TMetric-Verknüpfungen, die auf das Einrichten der Verbindung warten. */
    val linksPending: Int,
    val settingsApplied: Boolean,
    val languageChanged: Boolean,
)
