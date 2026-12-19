package app.tikr.tmetric

import app.tikr.data.db.IntegrationDao
import app.tikr.data.db.RemoteLinkEntity
import app.tikr.integration.Connector
import app.tikr.integration.DeliveryResult
import app.tikr.integration.EntryDto
import app.tikr.integration.EventDto
import app.tikr.integration.EventType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

@Serializable
data class TMetricConfig(
    val token: String = "",
    val accountId: Long = 0,
    val accountName: String = "",
    /** Lokale Projekt-ID → TMetric-Projekt-ID. Nicht zugeordnete Projekte werden per Name gesucht. */
    val projectMap: Map<String, Long> = emptyMap(),
    val sendTags: Boolean = true,
    /** Zeitzone aus dem TMetric-Profil; TMetric versteht alle Uhrzeiten in dieser Zone. Leer = beim Senden abfragen. */
    val timeZone: String = "",
    /** Lokale Projekte, deren Einträge nicht übertragen werden. */
    val excludedProjects: Set<String> = emptySet(),
    /** Einträge ohne Projekt übertragen. */
    val sendWithoutProject: Boolean = true,
) {
    /** Vorgabe für Einträge eines Projekts (null = ohne Projekt). */
    fun projectDefault(projectId: String?) = if (projectId == null) sendWithoutProject else projectId !in excludedProjects

    /** Ob ein Eintrag übertragen wird: eigene Einstellung des Eintrags, sonst die Vorgabe seines Projekts. */
    fun shouldSend(projectId: String?, override: Boolean?) = override ?: projectDefault(projectId)

    /** Projekte (null = ohne Projekt), für die sich die Vorgabe gegenüber [old] geändert hat. */
    fun changedProjects(old: TMetricConfig): Set<String?> = buildSet {
        addAll((excludedProjects - old.excludedProjects) + (old.excludedProjects - excludedProjects))
        if (sendWithoutProject != old.sendWithoutProject) add(null)
    }
}

data class TMetricAccount(val id: Long, val name: String)
data class TMetricUser(
    val id: Long,
    val name: String,
    val activeAccountId: Long,
    val accounts: List<TMetricAccount>,
    val timeZone: String = "",
)
data class TMetricProject(
    val id: Long,
    val name: String,
    val client: String?,
    val billable: Boolean = true,
    val active: Boolean = true,
)
data class TMetricEntry(val id: Long, val start: LocalDateTime, val end: LocalDateTime?, val note: String)

class TMetricException(val code: Int, message: String) : IOException(message) {
    val temporary get() = code == 0 || code == 408 || code == 429 || code >= 500
}

/** Ein Zeitraum innerhalb eines Tages, so wie er in TMetric liegt (lokale Zeit). */
@Serializable
data class Slot(val start: String, val end: String) {
    val startTime: LocalDateTime get() = LocalDateTime.parse(start)
    val endTime: LocalDateTime get() = LocalDateTime.parse(end)
    val day: LocalDate get() = startTime.toLocalDate()

    companion object {
        private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:00")
        fun of(start: LocalDateTime, end: LocalDateTime) = Slot(fmt.format(start), fmt.format(end))

        /**
         * Zerlegt einen Eintrag in Zeiträume für TMetric: TMetric nimmt nur Einträge innerhalb eines
         * Tages an, und Pausen kennt es nicht als Feld. Die Pause wird deshalb vom Ende abgezogen
         * (die Summe stimmt, die Lücke liegt dann am Schluss).
         */
        fun fromEntry(entry: EntryDto, targetZone: String? = null): List<Slot> {
            val zone = listOfNotNull(targetZone?.takeIf { it.isNotBlank() }, entry.timezone)
                .firstNotNullOfOrNull { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
            // TMetric speichert minutengenau (Sekunden werden abgeschnitten), daher gleich auf Minuten.
            val start = OffsetDateTime.parse(entry.start).atZoneSameInstant(zone).toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)
            val end = OffsetDateTime.parse(entry.end ?: return emptyList()).atZoneSameInstant(zone).toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)
            if (!end.isAfter(start)) return emptyList()
            // Bis 23:59 des Tages, ab 00:00:00 weiter (TMetric verlangt Beginn und Ende am selben Tag).
            val pieces = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
            var cursor = start
            while (cursor < end) {
                val midnight = cursor.toLocalDate().plusDays(1).atStartOfDay()
                if (end < midnight) {
                    pieces += cursor to end
                    break
                }
                pieces += cursor to midnight.minusMinutes(1)
                cursor = midnight
            }
            // Pause von hinten abziehen
            var rest = entry.breakSeconds.coerceAtLeast(0)
            for (i in pieces.indices.reversed()) {
                if (rest <= 0) break
                val (s, e) = pieces[i]
                val len = Duration.between(s, e).seconds
                val cut = minOf(rest, len)
                pieces[i] = s to e.minusSeconds(cut).truncatedTo(ChronoUnit.MINUTES)
                rest -= cut
            }
            return pieces.filter { (s, e) -> e.isAfter(s) }.map { (s, e) -> of(s, e) }
        }
    }
}

/** HTTP-Client für die TMetric REST API v3 (https://app.tmetric.com/api-docs/). */
class TMetricClient(
    private val http: OkHttpClient,
    private val token: String,
    private val baseUrl: String = BASE_URL,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private suspend fun call(method: String, path: String, body: JsonElement? = null, query: Map<String, String> = emptyMap()): JsonElement? =
        withContext(Dispatchers.IO) {
            val url = (baseUrl + path).toHttpUrl().newBuilder().apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
            val req = Request.Builder().url(url)
                .header("Authorization", "Bearer ${token.trim()}")
                .header("Accept", "application/json")
                .method(method, body?.toString()?.toRequestBody("application/json".toMediaType()))
                .build()
            val resp = try {
                http.newCall(req).execute()
            } catch (e: IOException) {
                throw TMetricException(0, "TMetric nicht erreichbar: ${e.message}")
            }
            resp.use {
                val text = it.body?.string().orEmpty()
                if (!it.isSuccessful) throw TMetricException(it.code, describe(it.code, text))
                if (text.isBlank()) null else json.parseToJsonElement(text)
            }
        }

    suspend fun user(): TMetricUser {
        val o = call("GET", "/user")!!.jsonObject
        return TMetricUser(
            id = o["id"]!!.jsonPrimitive.long,
            name = o["name"]?.jsonPrimitive?.content.orEmpty(),
            activeAccountId = o["activeAccountId"]?.jsonPrimitive?.longOrNull ?: 0,
            accounts = o["accounts"]?.jsonArray?.map { a ->
                TMetricAccount(a.jsonObject["id"]!!.jsonPrimitive.long, a.jsonObject["name"]?.jsonPrimitive?.content.orEmpty())
            }.orEmpty(),
            timeZone = (o["timeZone"] as? JsonObject)?.get("id")?.jsonPrimitive?.content.orEmpty(),
        )
    }

    /** Projekte, auf die der Nutzer buchen darf. */
    suspend fun projects(accountId: Long): List<TMetricProject> =
        call("GET", "/accounts/$accountId/timeentries/projects")!!.jsonArray.map { p ->
            val o = p.jsonObject
            TMetricProject(
                id = o["id"]!!.jsonPrimitive.long,
                name = o["name"]?.jsonPrimitive?.content.orEmpty(),
                client = (o["client"] as? JsonObject)?.get("name")?.jsonPrimitive?.content,
                billable = o["isBillable"]?.jsonPrimitive?.booleanOrNull ?: true,
                active = (o["status"]?.jsonPrimitive?.contentOrNull ?: "active") == "active",
            )
        }

    suspend fun entries(accountId: Long, day: LocalDate): List<TMetricEntry> =
        call("GET", "/accounts/$accountId/timeentries", query = mapOf("startDate" to day.toString(), "endDate" to day.toString()))!!
            .jsonArray.map { e ->
                val o = e.jsonObject
                TMetricEntry(
                    id = o["id"]!!.jsonPrimitive.long,
                    start = LocalDateTime.parse(o["startTime"]!!.jsonPrimitive.content),
                    end = o["endTime"]?.jsonPrimitive?.content?.takeIf { it != "null" }?.let(LocalDateTime::parse),
                    note = o["note"]?.jsonPrimitive?.content.orEmpty(),
                )
            }

    /** Legt einen Zeitraum an. Vorsicht: TMetric kürzt oder ersetzt dabei überlappende Einträge. */
    suspend fun create(accountId: Long, slot: Slot, note: String, projectId: Long?, tags: List<String>, billable: Boolean) {
        val body = buildJsonObject {
            put("startTime", slot.start)
            put("endTime", slot.end)
            put("note", note)
            if (projectId != null) put("project", buildJsonObject { put("id", projectId) })
            put("tags", buildJsonArray { tags.forEach { t -> add(buildJsonObject { put("name", t) }) } })
            put("isBillable", billable)
        }
        call("POST", "/accounts/$accountId/timeentries", body)
    }

    suspend fun delete(accountId: Long, id: Long) {
        call("DELETE", "/accounts/$accountId/timeentries/$id")
    }

    companion object {
        const val BASE_URL = "https://app.tmetric.com/api/v3"

        fun describe(code: Int, body: String): String {
            val msg = runCatching {
                Json.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.content
            }.getOrNull()
            val hint = when (code) {
                401 -> "TMetric lehnt das Token ab (ungültig oder abgelaufen)"
                403 -> "Keine Berechtigung in TMetric"
                404 -> "In TMetric nicht gefunden"
                429 -> "Zu viele Anfragen an TMetric"
                else -> "TMetric: HTTP $code"
            }
            return if (msg.isNullOrBlank()) hint else "$hint ($msg)"
        }
    }
}

/**
 * Überträgt abgeschlossene Einträge nach TMetric.
 *
 * TMetric führt je Nutzer eine lückenlose Zeitleiste: Ein neuer Eintrag kürzt überlappende, und
 * dabei ändern sich deren IDs. Die Schnittstelle merkt sich deshalb nicht IDs, sondern die
 * geschriebenen Zeiträume, und räumt beim Ändern oder Löschen genau diese Zeiträume wieder ab.
 */
class TMetricConnector(
    private val connectorId: String,
    private val config: TMetricConfig,
    http: OkHttpClient,
    private val links: IntegrationDao,
    baseUrl: String = TMetricClient.BASE_URL,
    private val clock: () -> Long = System::currentTimeMillis,
) : Connector {
    private val client = TMetricClient(http, config.token, baseUrl)
    private var projects: List<TMetricProject>? = null
    private val slotsJson = Json { ignoreUnknownKeys = true }

    override suspend fun deliver(event: EventDto): DeliveryResult {
        if (config.token.isBlank() || config.accountId == 0L) return DeliveryResult.Fatal("TMetric ist nicht eingerichtet")
        return try {
            val entry = event.entry
            when {
                event.event == EventType.TEST.wire -> client.user()
                entry == null -> Unit
                event.event == EventType.ENTRY_DELETED.wire -> {
                    clear(storedSlots(entry.id))
                    links.deleteLink(connectorId, entry.id)
                }
                // Ausgeschlossen (Projektvorgabe oder eigene Einstellung): ggf. schon Übertragenes wieder entfernen.
                !config.shouldSend(entry.project?.id, entry.sendToTMetric) -> {
                    clear(storedSlots(entry.id))
                    links.deleteLink(connectorId, entry.id)
                }
                entry.running || entry.end == null -> Unit
                else -> upsert(entry)
            }
            DeliveryResult.Success
        } catch (e: TMetricException) {
            if (e.temporary) DeliveryResult.Retry(e.message ?: "Fehler") else DeliveryResult.Fatal(e.message ?: "Fehler")
        }
    }

    private suspend fun storedSlots(entryId: String): List<Slot> =
        links.getLink(connectorId, entryId)?.let {
            runCatching { slotsJson.decodeFromString(ListSerializer(Slot.serializer()), it.dataJson) }.getOrNull()
        }.orEmpty()

    private var zone: String? = config.timeZone.takeIf { it.isNotBlank() }

    private suspend fun upsert(entry: EntryDto) {
        val tz = zone ?: client.user().timeZone.also { zone = it }
        val slots = Slot.fromEntry(entry, tz)
        val old = storedSlots(entry.id)
        // Zeiträume, die es nicht mehr gibt, abräumen; die neuen überschreiben den Rest ohnehin.
        clear(old.filter { it !in slots })
        val projectId = resolveProject(entry)
        val note = buildString {
            if (projectId == null && entry.project != null) append(entry.project.name).append(": ")
            append(entry.note)
        }.trim().trimEnd(':')
        for (slot in slots) {
            client.create(config.accountId, slot, note, projectId, if (config.sendTags) entry.tags else emptyList(), entry.billable)
        }
        links.upsertLink(
            RemoteLinkEntity(connectorId, entry.id, slotsJson.encodeToString(ListSerializer(Slot.serializer()), slots), clock()),
        )
    }

    /** Löscht in TMetric alles, was vollständig in den angegebenen Zeiträumen liegt. */
    private suspend fun clear(slots: List<Slot>) {
        for ((day, daySlots) in slots.groupBy { it.day }) {
            val remote = client.entries(config.accountId, day)
            for (r in remote) {
                val end = r.end ?: continue
                // eine Minute Spielraum, falls TMetric Zeiten anders rundet
                if (daySlots.any { s -> !r.start.isBefore(s.startTime.minusMinutes(1)) && !end.isAfter(s.endTime.plusMinutes(1)) }) {
                    client.delete(config.accountId, r.id)
                }
            }
        }
    }

    private suspend fun resolveProject(entry: EntryDto): Long? {
        val p = entry.project ?: return null
        config.projectMap[p.id]?.let { return it }
        p.externalRef?.trim()?.removePrefix("tmetric:")?.toLongOrNull()?.let { return it }
        val list = projects ?: client.projects(config.accountId).also { projects = it }
        return matchProject(p.name, p.client?.name, list)?.id
    }

    companion object {
        /** Gleicher Name (ohne Groß/Klein), bei mehreren Treffern der mit passendem Kunden. */
        fun matchProject(name: String, client: String?, list: List<TMetricProject>): TMetricProject? {
            val same = list.filter { it.name.trim().equals(name.trim(), ignoreCase = true) }
            return same.firstOrNull { client != null && it.client.equals(client, ignoreCase = true) } ?: same.firstOrNull()
        }
    }
}
