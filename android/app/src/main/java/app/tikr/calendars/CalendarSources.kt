package app.tikr.calendars

import android.content.Context
import app.tikr.nextcloud.ImportCalendar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Ein auf dem Gerät eingerichteter Kalender (Android-Kalenderanbieter). */
@Serializable
data class DeviceCalendarRef(val id: Long, val name: String, val account: String = "")

/** Ein CalDAV-Konto außerhalb von Nextcloud, z. B. iCloud, mailbox.org oder Radicale. */
@Serializable
data class CalDavAccount(
    val id: String,
    val name: String,
    /** Adresse, wie eingegeben; die Kalender werden darüber gesucht. */
    val server: String,
    val user: String,
    val password: String,
    /** Gewählte Kalender; `href` ist die vollständige Adresse. */
    val calendars: List<ImportCalendar> = emptyList(),
) {
    /** Für das Erkennen abgelehnter Einladungen, falls der Benutzername eine E-Mail-Adresse ist. */
    val email get() = user.takeIf { '@' in it }.orEmpty()
}

@Serializable
data class CalendarSourcesSettings(
    val device: List<DeviceCalendarRef> = emptyList(),
    val caldav: List<CalDavAccount> = emptyList(),
) {
    val anySelected get() = device.isNotEmpty() || caldav.any { it.calendars.isNotEmpty() }
}

/**
 * Kalenderquellen außer Nextcloud. Liegen wie die Nextcloud-Einstellungen in einer eigenen Datei,
 * damit Passwörter nicht ins Android-Backup gelangen.
 */
class CalendarSourcesStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val state = MutableStateFlow(
        prefs.getString("config", null)?.let { runCatching { json.decodeFromString(CalendarSourcesSettings.serializer(), it) }.getOrNull() }
            ?: CalendarSourcesSettings(),
    )
    val settings: StateFlow<CalendarSourcesSettings> = state.asStateFlow()
    val current get() = state.value

    @Synchronized
    fun update(transform: (CalendarSourcesSettings) -> CalendarSourcesSettings) {
        val next = transform(state.value)
        prefs.edit().putString("config", json.encodeToString(CalendarSourcesSettings.serializer(), next)).apply()
        state.value = next
    }

    companion object {
        const val PREFS = "calendars"

        /** Schlüssel, unter dem Vorschläge einer Quelle gespeichert werden. */
        fun deviceKey(id: Long) = "device:$id"
        fun caldavKey(accountId: String, href: String) = "caldav:$accountId|$href"
    }
}
