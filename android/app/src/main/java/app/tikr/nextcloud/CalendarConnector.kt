package app.tikr.nextcloud

import app.tikr.R
import app.tikr.export.Exporters
import app.tikr.integration.Connector
import app.tikr.integration.DeliveryResult
import app.tikr.integration.EventDto
import app.tikr.integration.EventType
import app.tikr.i18n.tr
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
        val acc = account() ?: return DeliveryResult.Fatal(tr(R.string.nc_err_not_connected))
        if (config.calendarHref.isBlank()) return DeliveryResult.Fatal(tr(R.string.nc_err_no_calendar))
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
            if (e.temporary) DeliveryResult.retry(e.code, e.message ?: tr(R.string.common_error))
            else DeliveryResult.Fatal(e.message ?: tr(R.string.common_error))

        }
    }

    companion object {
        const val ID = "nextcloud-calendar"
        const val EVENTS = "timer.stopped,entry.created,entry.updated,entry.deleted"
    }
}
