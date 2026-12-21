package app.tikr.calendars

import android.Manifest
import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import app.tikr.nextcloud.CalendarEvent

/** Ein Kalender, wie ihn Android kennt. */
data class DeviceCalendar(
    val id: Long,
    val name: String,
    val account: String,
    val accountType: String,
    val color: Int?,
    /** Bei DAVx⁵ die Adresse der Sammlung auf dem Server, sonst leer. */
    val url: String,
)

/** Liest Kalender und Termine über den Android-Kalenderanbieter (Google, Exchange, DAVx⁵ …). */
object DeviceCalendars {
    const val DAVX5 = "bitfire.at.davdroid"

    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun list(resolver: ContentResolver): List<DeviceCalendar> {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.CALENDAR_COLOR,
            CalendarContract.Calendars.NAME,
            CalendarContract.Calendars.VISIBLE,
        )
        val out = mutableListOf<DeviceCalendar>()
        resolver.query(CalendarContract.Calendars.CONTENT_URI, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                if (!c.isNull(6) && c.getInt(6) == 0) continue
                val type = c.getString(3).orEmpty()
                out += DeviceCalendar(
                    id = c.getLong(0),
                    name = c.getString(1)?.takeIf { it.isNotBlank() } ?: c.getString(5).orEmpty(),
                    account = c.getString(2).orEmpty(),
                    accountType = type,
                    color = if (c.isNull(4)) null else c.getInt(4),
                    url = if (type == DAVX5) c.getString(5).orEmpty() else "",
                )
            }
        }
        return out.sortedWith(compareBy({ it.account.lowercase() }, { it.name.lowercase() }))
    }

    /** Alle Vorkommen im Zeitraum [fromMs, toMs) aus einem Kalender. */
    fun events(resolver: ContentResolver, calendarId: Long, fromMs: Long, toMs: Long): List<CalendarEvent> {
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, fromMs)
            ContentUris.appendId(it, toMs)
        }.build()
        val projection = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.DESCRIPTION,
            CalendarContract.Instances.STATUS,
            CalendarContract.Instances.AVAILABILITY,
            CalendarContract.Instances.SELF_ATTENDEE_STATUS,
            CalendarContract.Instances.UID_2445,
            CalendarContract.Instances.ORIGINAL_ID,
        )
        val out = mutableListOf<CalendarEvent>()
        resolver.query(
            uri, projection, "${CalendarContract.Instances.CALENDAR_ID} = ?", arrayOf(calendarId.toString()),
            "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { c ->
            while (c.moveToNext()) {
                val eventId = c.getLong(0)
                val begin = c.getLong(1)
                val status = if (c.isNull(7)) -1 else c.getInt(7)
                out += CalendarEvent(
                    uid = c.getString(10)?.takeIf { it.isNotBlank() } ?: "device-${if (c.isNull(11)) eventId else c.getLong(11)}",
                    recurrenceId = begin.toString(),
                    title = c.getString(4).orEmpty(),
                    location = c.getString(5).orEmpty(),
                    description = c.getString(6).orEmpty(),
                    startEpochMs = begin,
                    endEpochMs = c.getLong(2),
                    allDay = c.getInt(3) == 1,
                    status = when (status) {
                        CalendarContract.Events.STATUS_CANCELED -> "CANCELLED"
                        CalendarContract.Events.STATUS_TENTATIVE -> "TENTATIVE"
                        CalendarContract.Events.STATUS_CONFIRMED -> "CONFIRMED"
                        else -> ""
                    },
                    free = !c.isNull(8) && c.getInt(8) == CalendarContract.Events.AVAILABILITY_FREE,
                    declinedBySelf = !c.isNull(9) && c.getInt(9) == CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED,
                )
            }
        }
        return out
    }

    /** Ein DAVx⁵-Kalender, der auf denselben Nextcloud-Server zeigt, ist dort vermutlich schon gewählt. */
    /**
     * Ist der Gerätekalender (z. B. über DAVx⁵) derselbe wie der Nextcloud-Kalender [href]?
     * Verglichen werden Server und Pfad; [href] darf relativ zur Nextcloud-Adresse sein.
     */
    fun sameCalendar(calendar: DeviceCalendar, nextcloudServer: String?, href: String): Boolean {
        if (!sameServer(calendar, nextcloudServer)) return false
        fun path(u: String) = (if (u.contains("://")) "/" + u.substringAfter("://").substringAfter('/', "") else u)
            .let { runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
            .trimEnd('/').lowercase()
        return path(calendar.url) == path(href)
    }

    /** IDs der Gerätekalender, die schon als Nextcloud-Kalender ([hrefs]) gewählt sind. */
    fun duplicatesOfNextcloud(calendars: List<DeviceCalendar>, nextcloudServer: String?, hrefs: List<String>): Set<Long> =
        if (nextcloudServer == null || hrefs.isEmpty()) emptySet()
        else calendars.filter { d -> hrefs.any { sameCalendar(d, nextcloudServer, it) } }.map { it.id }.toSet()

    fun sameServer(calendar: DeviceCalendar, nextcloudServer: String?): Boolean {
        if (calendar.url.isBlank() || nextcloudServer.isNullOrBlank()) return false
        fun host(u: String) = u.substringAfter("://").substringBefore('/').substringBefore(':').lowercase()
        return host(calendar.url) == host(nextcloudServer)
    }
}
