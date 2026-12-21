package app.tikr.nextcloud

import app.tikr.R
import app.tikr.i18n.tr
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.w3c.dom.Element
import java.io.IOException
import java.net.URLEncoder
import javax.xml.parsers.DocumentBuilderFactory

/** Zugangsdaten eines Nextcloud-Kontos (App-Passwort aus dem Login-Flow). */
@Serializable
data class NextcloudAccount(
    val server: String,
    val loginName: String,
    val appPassword: String,
    /** Interne Benutzer-ID für DAV-Pfade; kann vom Anmeldenamen abweichen. */
    val userId: String = loginName,
    val displayName: String = "",
    /** Für das Erkennen abgelehnter Einladungen. */
    val email: String = "",
)

data class NcCalendar(val href: String, val name: String, val color: String?, val writable: Boolean)

/** HTTP-Fehler mit Statuscode, damit Aufrufer zwischen vorübergehend und dauerhaft unterscheiden können. */
class NextcloudException(val code: Int, message: String) : IOException(message) {
    val temporary get() = code == 0 || code == 408 || code == 425 || code == 429 || code >= 500
}

data class RemoteFile(val bytes: ByteArray, val etag: String?)

/**
 * Schlanker Client für die Nextcloud-Schnittstellen, die die App braucht:
 * Login-Flow v2, OCS (Benutzer), CalDAV (Kalender) und WebDAV (Dateien).
 */
class NextcloudClient(private val http: OkHttpClient, val account: NextcloudAccount) {
    private val base = normalizeServer(account.server)
    private val auth = Credentials.basic(account.loginName, account.appPassword)

    val calendarsHome get() = "/remote.php/dav/calendars/${seg(account.userId)}/"
    val filesRoot get() = "/remote.php/dav/files/${seg(account.userId)}/"

    private fun request(path: String) = Request.Builder()
        .url(if (path.startsWith("http")) path else base + path)
        .header("Authorization", auth)
        .header("User-Agent", "tikr-Android")
        .header("OCS-APIRequest", "true")

    /** Wie [callOnce], wiederholt aber kurze Aussetzer (Netz, 5xx) bis zu zweimal. Alle Anfragen hier sind idempotent. */
    private suspend fun call(req: Request, ok: (Int) -> Boolean = { it in 200..299 }): Response {
        var attempt = 0
        while (true) {
            try {
                return callOnce(req, ok)
            } catch (e: NextcloudException) {
                if (!e.temporary || e.code == 429 || attempt >= 2) throw e
                attempt++
                kotlinx.coroutines.delay(1000L * attempt)
            }
        }
    }

    private suspend fun callOnce(req: Request, ok: (Int) -> Boolean): Response =
        withContext(Dispatchers.IO) {
            val resp = try {
                http.newCall(req).execute()
            } catch (e: IOException) {
                throw NextcloudException(0, e.message ?: e.javaClass.simpleName)
            }
            if (!ok(resp.code)) {
                val body = resp.body?.string().orEmpty()
                resp.close()
                throw NextcloudException(resp.code, describe(resp.code, body))
            }
            resp
        }

    /** Prüft die Anmeldung und liefert Benutzer-ID und Anzeigenamen. */
    suspend fun fetchUser(): NextcloudAccount {
        val resp = call(request("/ocs/v1.php/cloud/user?format=json").get().build())
        val data = resp.use { Json.parseToJsonElement(it.body!!.string()) }
            .jsonObject["ocs"]!!.jsonObject["data"]!!.jsonObject
        return account.copy(
            userId = data["id"]?.jsonPrimitive?.content ?: account.loginName,
            displayName = data["display-name"]?.jsonPrimitive?.content
                ?: data["displayname"]?.jsonPrimitive?.content ?: "",
            email = (data["email"] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content.orEmpty(),
        )
    }

    // ------------------------------------------------------------------ CalDAV

    suspend fun listCalendars(): List<NcCalendar> {
        val body = """<?xml version="1.0"?>
<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:a="http://apple.com/ns/ical/">
 <d:prop><d:displayname/><d:resourcetype/><c:supported-calendar-component-set/><a:calendar-color/><d:current-user-privilege-set/></d:prop>
</d:propfind>"""
        val xml = call(
            request(calendarsHome).header("Depth", "1")
                .method("PROPFIND", body.toRequestBody(XML)).build(),
        ).use { it.body!!.string() }
        return parseCalendars(xml)
    }

    /** Kalender unter einer beliebigen Adresse (für CalDAV-Konten außerhalb von Nextcloud). */
    suspend fun listCalendarsAt(home: String): List<NcCalendar> {
        val xml = propfind(home, 1, "<d:displayname/><d:resourcetype/><c:supported-calendar-component-set/><a:calendar-color/><d:current-user-privilege-set/>")
        return parseCalendars(xml)
    }

    /** PROPFIND mit den angegebenen Eigenschaften (Präfixe d, c, a wie oben); liefert die XML-Antwort. */
    suspend fun propfind(url: String, depth: Int, props: String): String {
        val body = """<?xml version="1.0"?>
<d:propfind xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:a="http://apple.com/ns/ical/">
 <d:prop>$props</d:prop>
</d:propfind>"""
        return call(
            request(url).header("Depth", depth.toString()).method("PROPFIND", body.toRequestBody(XML)).build(),
        ).use { it.body!!.string() }
    }

    /** Legt einen Kalender an und gibt seinen Pfad zurück. */
    suspend fun createCalendar(slug: String, name: String, color: String = "#1F5F8B"): String {
        val href = calendarsHome + seg(slug) + "/"
        val body = """<?xml version="1.0"?>
<c:mkcalendar xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:a="http://apple.com/ns/ical/">
 <d:set><d:prop>
  <d:displayname>${xmlEscape(name)}</d:displayname>
  <a:calendar-color>$color</a:calendar-color>
  <c:supported-calendar-component-set><c:comp name="VEVENT"/></c:supported-calendar-component-set>
 </d:prop></d:set>
</c:mkcalendar>"""
        call(request(href).method("MKCALENDAR", body.toRequestBody(XML)).build()).close()
        return href
    }

    suspend fun putEvent(calendarHref: String, uid: String, ics: String) {
        val req = request(calendarHref + seg(uid) + ".ics")
            .put(ics.toRequestBody("text/calendar; charset=utf-8".toMediaType())).build()
        try {
            call(req).close()
        } catch (e: NextcloudException) {
            // Zwei gleichzeitige Erst-Uploads desselben Termins: der zweite scheitert mit 400.
            // Danach existiert die Datei, ein erneuter PUT überschreibt sie regulär.
            if (e.code != 400 || e.message?.contains("already exists") != true) throw e
            kotlinx.coroutines.delay(500)
            call(req).close()
        }
    }

    /**
     * Liest alle Termine im Zeitraum [fromMs, toMs). Serientermine liefert der Server dabei als
     * einzelne Vorkommen (CalDAV „expand“), jeweils mit RECURRENCE-ID.
     */
    suspend fun queryEvents(calendarHref: String, fromMs: Long, toMs: Long): List<CalendarEvent> {
        val from = davTime(fromMs)
        val to = davTime(toMs)
        val body = """<?xml version="1.0"?>
<c:calendar-query xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav">
 <d:prop><d:getetag/><c:calendar-data><c:expand start="$from" end="$to"/></c:calendar-data></d:prop>
 <c:filter><c:comp-filter name="VCALENDAR"><c:comp-filter name="VEVENT">
  <c:time-range start="$from" end="$to"/>
 </c:comp-filter></c:comp-filter></c:filter>
</c:calendar-query>"""
        val xml = call(
            request(calendarHref).header("Depth", "1")
                .method("REPORT", body.toRequestBody(XML)).build(),
        ).use { it.body!!.string() }
        return parseCalendarData(xml).flatMap { IcsParser.parse(it) }
    }

    /** Löscht einen Termin; ein bereits fehlender Termin gilt als erledigt. */
    suspend fun deleteEvent(calendarHref: String, uid: String) {
        call(request(calendarHref + seg(uid) + ".ics").delete().build()) { it in 200..299 || it == 404 }.close()
    }

    // ------------------------------------------------------------------ WebDAV

    fun filePath(relative: String) = filesRoot + relative.trim('/').split('/').joinToString("/") { seg(it) }

    /** Legt einen Ordner samt Elternordnern an (vorhandene werden übersprungen). */
    suspend fun ensureFolder(relative: String) {
        var path = ""
        for (part in relative.trim('/').split('/').filter { it.isNotBlank() }) {
            path += "/$part"
            call(request(filePath(path)).method("MKCOL", null).build()) { it == 201 || it == 405 }.close()
        }
    }

    /** @return Datei und ETag, oder null wenn sie nicht existiert. */
    suspend fun getFile(relative: String): RemoteFile? {
        // Unkomprimiert anfordern: Apache hängt sonst "-gzip" an den ETag, und If-Match schlägt fehl.
        val resp = call(request(filePath(relative)).header("Accept-Encoding", "identity").get().build()) {
            it in 200..299 || it == 404
        }
        return resp.use {
            if (it.code == 404) null
            else RemoteFile(it.body!!.bytes(), (it.header("OC-ETag") ?: it.header("ETag"))?.replace("-gzip\"", "\""))
        }
    }

    /**
     * Lädt eine Datei hoch. Mit [ifMatch] nur, wenn sich die Datei seitdem nicht geändert hat;
     * mit [ifNoneMatch] = true nur, wenn sie noch nicht existiert. Konflikt → Code 412.
     */
    suspend fun putFile(
        relative: String,
        bytes: ByteArray,
        contentType: String,
        ifMatch: String? = null,
        ifNoneMatch: Boolean = false,
    ): String? {
        val req = request(filePath(relative)).put(bytes.toRequestBody(contentType.toMediaType()))
        ifMatch?.let { req.header("If-Match", it) }
        if (ifNoneMatch) req.header("If-None-Match", "*")
        return call(req.build()).use { it.header("ETag") ?: it.header("OC-ETag") }
    }

    companion object {
        private val XML = "application/xml; charset=utf-8".toMediaType()

        fun normalizeServer(input: String): String {
            var s = input.trim().trimEnd('/')
            if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://$s"
            s = s.removeSuffix("/index.php")
            return s.toHttpUrl().toString().trimEnd('/')
        }

        private fun davTime(ms: Long) = java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(java.time.ZoneOffset.UTC).format(java.time.Instant.ofEpochMilli(ms))

        fun parseCalendarData(xml: String): List<String> {
            val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
                .newDocumentBuilder().parse(xml.byteInputStream())
            val nodes = doc.getElementsByTagNameNS(CALDAV, "calendar-data")
            return (0 until nodes.length).map { nodes.item(it).textContent }.filter { it.isNotBlank() }
        }

        private fun seg(s: String) =URLEncoder.encode(s, "UTF-8").replace("+", "%20")

        private fun xmlEscape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

        fun describe(code: Int, body: String): String {
            val hint = when (code) {
                401 -> tr(R.string.nc_http_401)
                403 -> tr(R.string.nc_http_403)
                404 -> tr(R.string.nc_http_404)
                405 -> tr(R.string.nc_http_405)
                412 -> tr(R.string.nc_http_412)
                507 -> tr(R.string.nc_http_507)
                else -> "HTTP $code"
            }
            val detail = Regex("<s:message>(.*?)</s:message>").find(body)?.groupValues?.get(1)
            return if (detail.isNullOrBlank()) hint else "$hint ($detail)"
        }

        fun parseCalendars(xml: String): List<NcCalendar> {
            val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
                .newDocumentBuilder().parse(xml.byteInputStream())
            val out = mutableListOf<NcCalendar>()
            val responses = doc.getElementsByTagNameNS("DAV:", "response")
            for (i in 0 until responses.length) {
                val r = responses.item(i) as Element
                val href = r.getElementsByTagNameNS("DAV:", "href").item(0)?.textContent ?: continue
                val isCalendar = r.getElementsByTagNameNS(CALDAV, "calendar").length > 0
                if (!isCalendar) continue
                val comps = r.getElementsByTagNameNS(CALDAV, "comp")
                val supportsEvents = comps.length == 0 ||
                    (0 until comps.length).any { (comps.item(it) as Element).getAttribute("name") == "VEVENT" }
                if (!supportsEvents) continue
                val privileges = r.getElementsByTagNameNS("DAV:", "privilege")
                val writable = (0 until privileges.length).any { idx ->
                    val p = privileges.item(idx) as Element
                    (0 until p.childNodes.length).any { c ->
                        val n = p.childNodes.item(c)
                        n.namespaceURI == "DAV:" && (n.localName == "write" || n.localName == "write-content" || n.localName == "all")
                    }
                }
                val name = r.getElementsByTagNameNS("DAV:", "displayname").item(0)?.textContent
                    ?.takeIf { it.isNotBlank() } ?: href.trimEnd('/').substringAfterLast('/')
                val color = r.getElementsByTagNameNS("http://apple.com/ns/ical/", "calendar-color").item(0)
                    ?.textContent?.takeIf { it.isNotBlank() }
                out += NcCalendar(href, name, color, writable)
            }
            return out
        }

        /** Erster `href` innerhalb der Eigenschaft [ns]:[local], z. B. `calendar-home-set`. */
        fun hrefIn(xml: String, ns: String, local: String): String? {
            val doc = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
                .newDocumentBuilder().parse(xml.byteInputStream())
            val props = doc.getElementsByTagNameNS(ns, local)
            for (i in 0 until props.length) {
                val href = (props.item(i) as Element).getElementsByTagNameNS("DAV:", "href").item(0)?.textContent?.trim()
                if (!href.isNullOrEmpty()) return href
            }
            return null
        }

        const val CALDAV = "urn:ietf:params:xml:ns:caldav"
    }
}

/** Anmeldung per Nextcloud Login Flow v2: Browser öffnen, App-Passwort abholen. */
class NextcloudLoginFlow(private val http: OkHttpClient) {
    data class Started(val loginUrl: String, val pollEndpoint: String, val token: String)

    suspend fun start(server: String): Started = withContext(Dispatchers.IO) {
        val base = NextcloudClient.normalizeServer(server)
        val req = Request.Builder().url("$base/index.php/login/v2")
            .header("User-Agent", "tikr-Android")
            .post(ByteArray(0).toRequestBody(null)).build()
        val resp = try { http.newCall(req).execute() } catch (e: IOException) {
            throw NextcloudException(0, tr(R.string.nc_err_server_unreachable_detail, e.message.toString()))

        }
        resp.use {
            if (!it.isSuccessful) throw NextcloudException(it.code, NextcloudClient.describe(it.code, ""))
            val o = Json.parseToJsonElement(it.body!!.string()).jsonObject
            val poll = o["poll"]!!.jsonObject
            Started(
                loginUrl = o["login"]!!.jsonPrimitive.content,
                pollEndpoint = poll["endpoint"]!!.jsonPrimitive.content,
                token = poll["token"]!!.jsonPrimitive.content,
            )
        }
    }

    /** @return Konto, sobald der Nutzer im Browser zugestimmt hat; sonst null (noch warten). */
    suspend fun poll(started: Started): NextcloudAccount? = withContext(Dispatchers.IO) {
        val req = Request.Builder().url(started.pollEndpoint)
            .header("User-Agent", "tikr-Android")
            .post("token=${URLEncoder.encode(started.token, "UTF-8")}".toRequestBody("application/x-www-form-urlencoded".toMediaType()))
            .build()
        val resp = try { http.newCall(req).execute() } catch (e: IOException) { return@withContext null }
        resp.use {
            if (it.code == 404) return@withContext null
            if (!it.isSuccessful) throw NextcloudException(it.code, NextcloudClient.describe(it.code, ""))
            val o = Json.parseToJsonElement(it.body!!.string()).jsonObject
            NextcloudAccount(
                server = o["server"]!!.jsonPrimitive.content,
                loginName = o["loginName"]!!.jsonPrimitive.content,
                appPassword = o["appPassword"]!!.jsonPrimitive.content,
            )
        }
    }
}
