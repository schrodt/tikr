package app.tikr.nextcloud

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class NextcloudSettings(
    val account: NextcloudAccount? = null,
    /** Pfad des Kalenders, in den Einträge geschrieben werden; null = aus. */
    val calendarHref: String? = null,
    val calendarName: String = "",
    /** Ordner in "Dateien", relativ zum Benutzerordner. */
    val folder: String = "tikr",
    /** Monatsberichte (PDF + CSV) in den Ordner legen. */
    val uploadReports: Boolean = false,
    /** Alle Daten als Backup ablegen und mit anderen Geräten abgleichen. */
    val syncData: Boolean = false,
    val lastRunAt: Long = 0,
    val lastMessage: String = "",
    val lastFailed: Boolean = false,
    /** Kalender, deren Termine als Arbeitszeit vorgeschlagen werden. */
    val importCalendars: List<ImportCalendar> = emptyList(),
    /** Kommagetrennte Stichwörter; Termine mit einem davon im Titel oder in den Kategorien werden übersprungen. */
    val importExclude: String = "privat",
    /** Wie viele Tage zurück Termine vorgeschlagen werden. */
    val importDays: Int = 14,
    /** Abstand des Kalenderabrufs im Hintergrund in Minuten (Android erlaubt mindestens 15). */
    val importIntervalMinutes: Int = 360,
    val importLastRunAt: Long = 0,
    val importMessage: String = "",
    val importFailed: Boolean = false,
) {
    val connected get() = account != null
}

@Serializable
data class ImportCalendar(val href: String, val name: String)

/** Nextcloud-Einstellungen; liegen getrennt von den übrigen, damit sie nicht ins Android-Backup gelangen. */
class NextcloudStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val state = MutableStateFlow(
        prefs.getString("config", null)?.let { runCatching { json.decodeFromString(NextcloudSettings.serializer(), it) }.getOrNull() }
            ?: NextcloudSettings(),
    )
    val settings: StateFlow<NextcloudSettings> = state.asStateFlow()
    val current get() = state.value

    @Synchronized
    fun update(transform: (NextcloudSettings) -> NextcloudSettings) {
        val next = transform(state.value)
        prefs.edit().putString("config", json.encodeToString(NextcloudSettings.serializer(), next)).apply()
        state.value = next
    }

    companion object {
        const val PREFS = "nextcloud"
    }
}
