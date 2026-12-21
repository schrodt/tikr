package app.tikr.calendars

import app.tikr.nextcloud.CalendarEvent
import app.tikr.nextcloud.NcCalendar
import app.tikr.nextcloud.NextcloudAccount
import app.tikr.nextcloud.NextcloudClient
import app.tikr.nextcloud.NextcloudException
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient

/**
 * Zugriff auf CalDAV-Konten außerhalb von Nextcloud. Die Kalender werden nach RFC 6764 gesucht:
 * eingegebene Adresse bzw. `/.well-known/caldav` → `current-user-principal` → `calendar-home-set`.
 */
class CalDav(private val http: OkHttpClient, server: String, user: String, password: String) {
    private val root = NextcloudClient.normalizeServer(server)
    private val client = NextcloudClient(http, NextcloudAccount(server = root, loginName = user, appPassword = password))

    /** Alle Kalender mit Terminen; `href` ist jeweils die vollständige Adresse. */
    suspend fun calendars(): List<NcCalendar> {
        val home = homeFrom(root)
            ?: runCatching { homeFrom(resolve(root, "/.well-known/caldav")) }.getOrNull()
            ?: root
        var list = client.listCalendarsAt(withSlash(home)).map { it.copy(href = resolve(home, it.href)) }
        // Die eingegebene Adresse ist selbst ein Kalender
        if (list.isEmpty()) list = client.listCalendarsAt(withSlash(root)).map { it.copy(href = resolve(root, it.href)) }
        return list.distinctBy { it.href }
    }

    suspend fun events(calendarUrl: String, fromMs: Long, toMs: Long): List<CalendarEvent> =
        client.queryEvents(calendarUrl, fromMs, toMs)

    private suspend fun homeFrom(url: String): String? {
        val xml = try {
            client.propfind(url, 0, "<d:current-user-principal/><c:calendar-home-set/>")
        } catch (e: NextcloudException) {
            if (e.code == 401) throw e
            return null
        }
        NextcloudClient.hrefIn(xml, NextcloudClient.CALDAV, "calendar-home-set")?.let { return resolve(url, it) }
        val principal = NextcloudClient.hrefIn(xml, "DAV:", "current-user-principal")?.let { resolve(url, it) } ?: return null
        val x2 = client.propfind(principal, 0, "<c:calendar-home-set/>")
        return NextcloudClient.hrefIn(x2, NextcloudClient.CALDAV, "calendar-home-set")?.let { resolve(principal, it) }
    }

    companion object {
        fun resolve(base: String, href: String): String =
            withSlash(base).toHttpUrlOrNull()?.resolve(href)?.toString() ?: href

        private fun withSlash(u: String) = if (u.endsWith("/")) u else "$u/"
    }
}
