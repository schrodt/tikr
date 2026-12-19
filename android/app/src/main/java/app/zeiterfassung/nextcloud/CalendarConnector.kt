package app.zeiterfassung.nextcloud

import app.zeiterfassung.export.Exporters
import app.zeiterfassung.integration.Connector
import app.zeiterfassung.integration.DeliveryResult
import app.zeiterfassung.integration.EventDto
import app.zeiterfassung.integration.EventType
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient

@Serializable
data class CalendarConfig(val calendarHref: String = "")

/**
 * Schreibt abgeschlossene Einträge als Termine in einen Nextcloud-Kalender (CalDAV).
 * Jeder Eintrag ist genau ein Termin (Dateiname = Eintrags-ID), Änderungen überschreiben ihn,
 * Löschungen entfernen ihn. Laufende Einträge erscheinen erst nach dem Ausstempeln.
 */
class CalendarConnector(
    private val config: CalendarConfig,
    private val account: () -> NextcloudAccount?,
    private val http: OkHttpClient,
) : Connector {
    override suspend fun deliver(event: EventDto): DeliveryResult {
        val acc = account() ?: return DeliveryResult.Fatal("Nextcloud ist nicht verbunden")
        if (config.calendarHref.isBlank()) return DeliveryResult.Fatal("Kein Kalender ausgewählt")
        val client = NextcloudClient(http, acc)
        return try {
            val entry = event.entry
            when {
                event.event == EventType.TEST.wire -> client.fetchUser()
                entry == null -> Unit
                event.event == EventType.ENTRY_DELETED.wire -> client.deleteEvent(config.calendarHref, entry.id)
                entry.running || entry.end == null -> Unit
                else -> client.putEvent(config.calendarHref, entry.id, Exporters.ical(listOf(entry)))
            }
            DeliveryResult.Success
        } catch (e: NextcloudException) {
            if (e.temporary) DeliveryResult.Retry(e.message ?: "Fehler") else DeliveryResult.Fatal(e.message ?: "Fehler")
        }
    }

    companion object {
        const val ID = "nextcloud-calendar"
        const val EVENTS = "timer.stopped,entry.created,entry.updated,entry.deleted"
    }
}
