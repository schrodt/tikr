package app.tikr.tmetric

import app.tikr.R
import app.tikr.data.db.IntegrationDao
import app.tikr.data.db.RemoteLinkEntity
import app.tikr.i18n.tr
import app.tikr.integration.Connector
import app.tikr.integration.DeliveryResult
import app.tikr.integration.EntryDto
import app.tikr.integration.EventDto
import app.tikr.integration.EventType
import java.io.IOException
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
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
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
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
    /** In TMetric gestartete Timer regelmäßig abfragen und in tikr übernehmen. */
    val pullTimer: Boolean = false,
    /**
     * Einträge von Projekten ohne Gegenstück in TMetric übertragen (dann ohne Projekt, der Projektname steht in
     * der Notiz). Aus: Sie bleiben nur in tikr, bis das Projekt zugeordnet ist.
     */
    val sendUnmatched: Boolean = true,
    /** Projekte ohne Gegenstück, die trotz ausgeschaltetem [sendUnmatched] bewusst angehakt wurden. */
    val includedUnmatched: Set<String> = emptySet(),
    /** tikr-Projekte ohne Gegenstück in TMetric. Wird zur Anzeige aus dem Projekt-Cache ergänzt, nicht gespeichert. */
    @kotlinx.serialization.Transient val unmatched: Set<String> = emptySet(),
) {
    /** Vorgabe für Einträge eines Projekts (null = ohne Projekt). */
    fun projectDefault(projectId: String?) =
        if (projectId == null) sendWithoutProject
        else projectId !in excludedProjects && (sendUnmatched || projectId !in unmatched)

    /** Ob ein tikr-Projekt in TMetric ein Gegenstück hat: feste Zuordnung, Kennung „tmetric:…“ oder gleicher Name. */
    fun hasCounterpart(projectId: String, name: String, client: String?, externalRef: String?, remote: List<TMetricProject>) =
        projectId in projectMap ||
            externalRef?.trim()?.removePrefix("tmetric:")?.toLongOrNull() != null ||
            TMetricConnector.matchProject(name, client, remote) != null

    /** Ergänzt [unmatched] anhand der lokalen Projekte und der (zwischengespeicherten) TMetric-Projekte. */
    fun withUnmatched(local: List<app.tikr.data.db.ProjectWithClient>, remote: List<TMetricProject>?): TMetricConfig {
        if (remote == null) return this
        return copy(
            unmatched = local.filter { !it.project.archived && it.project.id !in excludedProjects && it.project.id !in includedUnmatched }
                .filter { !hasCounterpart(it.project.id, it.project.name, it.client?.name, it.project.externalRef, remote) }
                .map { it.project.id }.toSet(),
        )
    }

    /**
     * Zugeordnete tikr-Projekte, deren TMetric-Projekt nicht mehr buchbar ist (in TMetric archiviert oder gelöscht).
     * Nur mit bekannter Liste der buchbaren Projekte; in tikr archivierte und ausgeschlossene Projekte zählen nicht.
     */
    fun archivedMapped(local: List<app.tikr.data.db.ProjectWithClient>, remote: List<TMetricProject>?): List<app.tikr.data.db.ProjectWithClient> {
        if (remote == null) return emptyList()
        val ids = remote.map { it.id }.toSet()
        return local.filter { p ->
            !p.project.archived && p.project.id !in excludedProjects && projectMap[p.project.id]?.let { it !in ids } == true
        }
    }

    /** Ob ein Eintrag übertragen wird: eigene Einstellung des Eintrags, sonst die Vorgabe seines Projekts. */
    fun shouldSend(projectId: String?, override: Boolean?) = override ?: projectDefault(projectId)

    /** Projekte (null = ohne Projekt), für die sich die Vorgabe gegenüber [old] geändert hat. */
    fun changedProjects(old: TMetricConfig): Set<String?> = buildSet {
        addAll((excludedProjects - old.excludedProjects) + (old.excludedProjects - excludedProjects))
        if (sendWithoutProject != old.sendWithoutProject) add(null)
        // Neu zugeordnete Projekte: Einträge ins richtige TMetric-Projekt verschieben bzw. jetzt übertragen.
        addAll((projectMap.keys + old.projectMap.keys).filter { projectMap[it] != old.projectMap[it] })
        if (sendUnmatched != old.sendUnmatched) addAll(unmatched + old.unmatched)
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
@Serializable
data class TMetricProject(
    val id: Long,
    val name: String,
    val client: String?,
    val billable: Boolean = true,
    val active: Boolean = true,
)
data class TMetricEntry(
    val id: Long,
    val start: LocalDateTime,
    val end: LocalDateTime?,
    val note: String,
    val project: TMetricProject? = null,
    val tags: List<String> = emptyList(),
    val billable: Boolean = false,
)

class TMetricException(val code: Int, message: String, val projectInactive: Boolean = false) : IOException(message) {
    val temporary get() = code == 0 || code == 408 || code == 429 || code >= 500
}

/** Was tikr zu einem Eintrag in TMetric geschrieben hat. */
@Serializable
data class TMetricLink(
    /** Zeiträume des fertigen Eintrags. */
    val slots: List<Slot> = emptyList(),
    /** Stücke eines laufenden Timers vor Pausen. */
    val pieces: List<Slot> = emptyList(),
    /** Beginn des Timers, der gerade in TMetric läuft (lokale Zeit in der TMetric-Zeitzone). */
    val running: String? = null,
    /** Aus TMetric übernommen: wird dort beim Abwählen eines Projekts nie gelöscht (#55). */
    val imported: Boolean = false,
    /**
     * Inhalt (Projekt, Notiz, Tags, abrechenbar), mit dem [slots] zuletzt geschrieben wurden; siehe
     * [TMetricConnector.fingerprint]. Stimmen Zeiträume und Inhalt überein, wird nichts erneut gesendet –
     * so bleiben aus TMetric übernommene Einträge dort unangetastet.
     */
    val sent: String? = null,
)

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
         * Tages an, und Pausen kennt es nicht als Feld. Gestempelte Pausen (mit Uhrzeit) werden als
         * Lücke ausgespart; der Rest der Pause ohne Uhrzeit (nachgetragen oder gesetzlich) wird vom
         * Ende abgezogen – die Summe stimmt, diese Lücke liegt dann am Schluss.
         */
        fun fromEntry(entry: EntryDto, targetZone: String? = null): List<Slot> {
            val zone = listOfNotNull(targetZone?.takeIf { it.isNotBlank() }, entry.timezone)
                .firstNotNullOfOrNull { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()
            // TMetric speichert minutengenau (Sekunden werden abgeschnitten), daher gleich auf Minuten.
            val start = OffsetDateTime.parse(entry.start).atZoneSameInstant(zone).toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)
            val end = OffsetDateTime.parse(entry.end ?: return emptyList()).atZoneSameInstant(zone).toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)
            if (!end.isAfter(start)) return emptyList()
            fun local(iso: String) = OffsetDateTime.parse(iso).atZoneSameInstant(zone).toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)
            // Gestempelte Pausen innerhalb des Eintrags, sortiert und ohne Überschneidung.
            val gaps = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
            for (b in entry.breaks) {
                val bs = runCatching { local(b.start) }.getOrNull() ?: continue
                val be = runCatching { local(b.end) }.getOrNull() ?: continue
                val s = maxOf(bs, start)
                val e = minOf(be, end)
                if (e.isAfter(s)) gaps += s to e
            }
            gaps.sortBy { it.first }
            val merged = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
            for (g in gaps) {
                val last = merged.lastOrNull()
                if (last != null && !g.first.isAfter(last.second)) merged[merged.lastIndex] = last.first to maxOf(last.second, g.second)
                else merged += g
            }
            // Arbeitszeiten zwischen den Pausen.
            val work = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
            var from = start
            for ((gs, ge) in merged) {
                if (gs.isAfter(from)) work += from to gs
                from = ge
            }
            if (end.isAfter(from)) work += from to end
            // Bis 23:59 des Tages, ab 00:00:00 weiter (TMetric verlangt Beginn und Ende am selben Tag).
            val pieces = mutableListOf<Pair<LocalDateTime, LocalDateTime>>()
            for ((ws, we) in work) {
                var cursor = ws
                while (cursor < we) {
                    val midnight = cursor.toLocalDate().plusDays(1).atStartOfDay()
                    if (we < midnight) {
                        pieces += cursor to we
                        break
                    }
                    pieces += cursor to midnight.minusMinutes(1)
                    cursor = midnight
                }
            }
            // Rest der Pause ohne Uhrzeit von hinten abziehen.
            val gapSeconds = merged.sumOf { (gs, ge) -> Duration.between(gs, ge).seconds }
            var rest = (entry.breakSeconds - gapSeconds).coerceAtLeast(0)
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
                throw TMetricException(0, tr(R.string.tm_error_unreachable, e.message.orEmpty()))
            }
            resp.use {
                val text = it.body.string().orEmpty()
                if (!it.isSuccessful) throw TMetricException(it.code, describe(it.code, text), projectInactive(it.code, text))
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

    suspend fun entries(accountId: Long, day: LocalDate): List<TMetricEntry> = entries(accountId, day, day)

    /** Einträge von [from] bis einschließlich [to]. */
    suspend fun entries(accountId: Long, from: LocalDate, to: LocalDate): List<TMetricEntry> =
        call("GET", "/accounts/$accountId/timeentries", query = mapOf("startDate" to from.toString(), "endDate" to to.toString()))!!
            .jsonArray.map { e ->
                val o = e.jsonObject
                TMetricEntry(
                    id = o["id"]!!.jsonPrimitive.long,
                    start = LocalDateTime.parse(o["startTime"]!!.jsonPrimitive.content),
                    end = o["endTime"]?.jsonPrimitive?.content?.takeIf { it != "null" }?.let(LocalDateTime::parse),
                    note = o["note"]?.jsonPrimitive?.content.orEmpty(),
                    project = (o["project"] as? JsonObject)?.let { p ->
                        TMetricProject(
                            id = p["id"]!!.jsonPrimitive.long,
                            name = p["name"]?.jsonPrimitive?.content.orEmpty(),
                            client = (p["client"] as? JsonObject)?.get("name")?.jsonPrimitive?.content,
                            billable = p["isBillable"]?.jsonPrimitive?.booleanOrNull ?: true,
                        )
                    },
                    tags = (o["tags"] as? JsonArray)?.mapNotNull { (it as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull }.orEmpty(),
                    billable = o["isBillable"]?.jsonPrimitive?.booleanOrNull ?: false,
                )
            }

    private fun body(start: String, end: String?, note: String, projectId: Long?, tags: List<String>, billable: Boolean) =
        buildJsonObject {
            put("startTime", start)
            if (end != null) put("endTime", end)
            put("note", note)
            if (projectId != null) put("project", buildJsonObject { put("id", projectId) })
            put("tags", buildJsonArray { tags.forEach { t -> add(buildJsonObject { put("name", t) }) } })
            put("isBillable", billable)
        }

    /** Legt einen Zeitraum an. Vorsicht: TMetric kürzt oder ersetzt dabei überlappende Einträge. */
    suspend fun create(accountId: Long, slot: Slot, note: String, projectId: Long?, tags: List<String>, billable: Boolean) {
        call("POST", "/accounts/$accountId/timeentries", body(slot.start, slot.end, note, projectId, tags, billable))
    }

    /** Startet einen laufenden Timer (Eintrag ohne Ende). Ein anderer laufender Timer endet dabei. */
    suspend fun startTimer(accountId: Long, start: String, note: String, projectId: Long?, tags: List<String>, billable: Boolean) {
        call("POST", "/accounts/$accountId/timeentries", body(start, null, note, projectId, tags, billable))
    }

    /** Ändert einen Eintrag; end = null lässt ihn weiterlaufen. TMetric vergibt dabei eine neue ID. */
    suspend fun update(accountId: Long, id: Long, start: String, end: String?, note: String, projectId: Long?, tags: List<String>, billable: Boolean) {
        call("PUT", "/accounts/$accountId/timeentries/$id", body(start, end, note, projectId, tags, billable))
    }

    suspend fun delete(accountId: Long, id: Long) {
        call("DELETE", "/accounts/$accountId/timeentries/$id")
    }

    companion object {
        const val BASE_URL = "https://app.tmetric.com/api/v3"

        private fun message(body: String): String? = runCatching {
            Json.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.content
        }.getOrNull()

        /** TMetric lehnt Buchungen auf archivierte Projekte mit 403 „'X' project is not active.“ ab. */
        fun projectInactive(code: Int, body: String): Boolean =
            code == 403 && message(body)?.contains("project is not active", ignoreCase = true) == true

        fun describe(code: Int, body: String): String {
            val msg = message(body)
            if (projectInactive(code, body)) {
                val name = msg?.let { Regex("^'(.+)' project is not active", RegexOption.IGNORE_CASE).find(it)?.groupValues?.get(1) }
                return if (name != null) tr(R.string.tm_error_project_archived, name) else tr(R.string.tm_error_project_archived_unnamed)
            }
            val hint = when (code) {
                401 -> tr(R.string.tm_error_401)
                403 -> tr(R.string.tm_error_403)
                404 -> tr(R.string.tm_error_404)
                429 -> tr(R.string.tm_error_429)
                else -> tr(R.string.tm_error_http, code)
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
    private val health: app.tikr.health.HealthFlags? = null,
    /** Zwischenspeicher der buchbaren Projekte, um in TMetric archivierte Projekte zu erkennen (#34). */
    private val projectCache: ProjectCacheAccess? = null,
) : Connector {
    interface ProjectCacheAccess {
        fun stale(accountId: Long): Boolean
        fun put(accountId: Long, projects: List<TMetricProject>)
    }

    private val client = TMetricClient(http, config.token, baseUrl)
    private var projects: List<TMetricProject>? = null
    private val slotsJson = Json { ignoreUnknownKeys = true }

    override suspend fun deliver(event: EventDto): DeliveryResult {
        if (config.token.isBlank() || config.accountId == 0L) return DeliveryResult.Fatal(tr(R.string.tm_error_not_configured))
        return try {
            val entry = event.entry
            refreshProjectsIfStale()
            when {
                event.event == EventType.TEST.wire -> client.user()
                entry == null -> Unit
                event.event == EventType.ENTRY_DELETED.wire -> remove(entry.id)
                // Projekt ohne Gegenstück in TMetric und „nicht übertragen“ eingestellt (Eintrag ohne eigene Einstellung).
                entry.project != null && entry.sendToTMetric == null && !config.sendUnmatched &&
                    resolveProject(entry) == null -> remove(entry.id)
                entry.running || entry.end == null -> running(entry, event.occurredAt)
                else -> upsert(entry)
            }
            health?.clear(app.tikr.health.HealthFlags.TMETRIC_AUTH)
            DeliveryResult.Success
        } catch (e: TMetricException) {
            if (e.code == 401) health?.mark(app.tikr.health.HealthFlags.TMETRIC_AUTH)
            // Projekt wurde in TMetric archiviert: Liste neu laden, damit der Hinweis erscheint.
            if (e.projectInactive) runCatching { loadProjects() }
            if (e.temporary) DeliveryResult.retry(e.code, e.message ?: tr(R.string.common_error)) else DeliveryResult.Fatal(e.message ?: tr(R.string.common_error))
        }
    }

    private suspend fun stored(entryId: String): TMetricLink {
        val raw = links.getLink(connectorId, entryId)?.dataJson ?: return TMetricLink()
        return runCatching { slotsJson.decodeFromString(TMetricLink.serializer(), raw) }.getOrNull()
            // Format bis 0.5: nur die Liste der Zeiträume
            ?: runCatching { TMetricLink(slots = slotsJson.decodeFromString(ListSerializer(Slot.serializer()), raw)) }.getOrNull()
            ?: TMetricLink()
    }

    private suspend fun save(entryId: String, link: TMetricLink) =
        links.upsertLink(RemoteLinkEntity(connectorId, entryId, slotsJson.encodeToString(TMetricLink.serializer(), link), clock()))

    private var zone: String? = config.timeZone.takeIf { it.isNotBlank() }

    private suspend fun zone(): String = zone ?: client.user().timeZone.also { zone = it }

    private fun local(iso: String, tz: String): LocalDateTime {
        val z = runCatching { ZoneId.of(tz) }.getOrNull() ?: ZoneId.systemDefault()
        return OffsetDateTime.parse(iso).atZoneSameInstant(z).toLocalDateTime().truncatedTo(ChronoUnit.MINUTES)
    }

    private suspend fun note(entry: EntryDto, projectId: Long?) = buildString {
        if (projectId == null && entry.project != null) append(entry.project.name).append(": ")
        append(entry.note)
    }.trim().trimEnd(':')

    private fun tags(entry: EntryDto) = if (config.sendTags) entry.tags else emptyList()

    private suspend fun remove(entryId: String) {
        val link = stored(entryId)
        clearRun(link)
        clear(link.slots)
        links.deleteLink(connectorId, entryId)
    }

    /**
     * Laufender Timer: In TMetric läuft dann ebenfalls ein Timer. Eine Pause beendet ihn dort (das
     * Stück bis zur Pause bleibt stehen), danach startet ein neuer. Beim Stoppen ersetzt der fertige
     * Eintrag diese Stücke.
     */
    private suspend fun running(entry: EntryDto, occurredAt: String) {
        val tz = zone()
        val link = stored(entry.id)
        val at = local(occurredAt, tz)
        val projectId = resolveProject(entry)
        val note = note(entry, projectId)
        if (entry.paused) {
            val start = link.running ?: return
            val remote = findOwn(start)?.takeIf { it.end == null }
            val startTime = LocalDateTime.parse(start)
            if (remote != null) {
                if (at.isAfter(startTime)) {
                    client.update(config.accountId, remote.id, start, Slot.of(startTime, at).end, note, projectId, tags(entry), entry.billable)
                } else {
                    client.delete(config.accountId, remote.id)
                }
            }
            val pieces = if (at.isAfter(startTime)) link.pieces + Slot.of(startTime, at) else link.pieces
            save(entry.id, link.copy(running = null, pieces = pieces))
        } else {
            // Ein laufender Timer in TMetric überschreibt alles zwischen seinem Beginn und jetzt. Deshalb nur
            // für frische Ereignisse und kurze Zeiträume; verspätet zugestellte Ereignisse (z. B. nach
            // längerer Zeit offline) überspringen, der fertige Eintrag wird beim Stoppen übertragen.
            val now = clock()
            val eventAge = now - OffsetDateTime.parse(occurredAt).toInstant().toEpochMilli()
            val runAge = now - OffsetDateTime.parse(entry.start).toInstant().toEpochMilli()
            if (link.running == null && (eventAge > MAX_EVENT_AGE_MS || runAge > MAX_RUN_AGE_MS)) return
            val start = link.running
                ?: if (link.pieces.isEmpty()) Slot.of(local(entry.start, tz), at).start else Slot.of(at, at).start
            val remote = findOwn(start)?.takeIf { it.end == null }
            if (remote != null) {
                client.update(config.accountId, remote.id, start, null, note, projectId, tags(entry), entry.billable)
            } else {
                client.startTimer(config.accountId, start, note, projectId, tags(entry), entry.billable)
            }
            save(entry.id, link.copy(running = start))
        }
    }

    /** Der von tikr geschriebene Eintrag, der zu dieser Minute beginnt (laufend oder schon beendet). */
    private suspend fun findOwn(start: String): TMetricEntry? {
        val t = LocalDateTime.parse(start)
        return client.entries(config.accountId, t.toLocalDate())
            .filter { !it.start.isBefore(t.minusMinutes(1)) && !it.start.isAfter(t.plusMinutes(1)) }
            .sortedBy { if (it.end == null) 0 else 1 }
            .firstOrNull()
    }

    /** Entfernt den laufenden Timer und die Stücke vor Pausen, die tikr während der Laufzeit geschrieben hat. */
    private suspend fun clearRun(link: TMetricLink) {
        for (start in link.pieces.map { it.start } + listOfNotNull(link.running)) {
            val t = LocalDateTime.parse(start)
            client.entries(config.accountId, t.toLocalDate())
                .filter { !it.start.isBefore(t.minusMinutes(1)) && !it.start.isAfter(t.plusMinutes(1)) }
                .forEach { client.delete(config.accountId, it.id) }
        }
    }

    private suspend fun upsert(entry: EntryDto) {
        val tz = zone()
        val slots = Slot.fromEntry(entry, tz)
        val link = stored(entry.id)
        clearRun(link)
        // Zeiträume, die es nicht mehr gibt, abräumen; die neuen überschreiben den Rest ohnehin.
        clear(link.slots.filter { it !in slots })
        val projectId = resolveProject(entry)
        val note = note(entry, projectId)
        val fp = fingerprint(projectId, note, tags(entry), entry.billable)
        if (link.running == null && link.pieces.isEmpty() && link.slots == slots && link.sent == fp) return
        for (slot in slots) {
            client.create(config.accountId, slot, note, projectId, tags(entry), entry.billable)
        }
        save(entry.id, TMetricLink(slots = slots, sent = fp, imported = link.imported))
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

    private suspend fun loadProjects(): List<TMetricProject> =
        client.projects(config.accountId).also { list ->
            projects = list
            projectCache?.put(config.accountId, list)
        }

    /** Hält die Projektliste aktuell (höchstens alle paar Stunden), ohne die Übertragung daran scheitern zu lassen. */
    private suspend fun refreshProjectsIfStale() {
        val cache = projectCache ?: return
        if (projects != null || config.projectMap.isEmpty() || !cache.stale(config.accountId)) return
        try {
            loadProjects()
        } catch (e: TMetricException) {
            if (e.code == 401) throw e
        }
    }

    private suspend fun resolveProject(entry: EntryDto): Long? {
        val p = entry.project ?: return null
        config.projectMap[p.id]?.let { return it }
        p.externalRef?.trim()?.removePrefix("tmetric:")?.toLongOrNull()?.let { return it }
        val list = projects ?: loadProjects()
        return matchProject(p.name, p.client?.name, list)?.id
    }

    companion object {
        const val MAX_EVENT_AGE_MS = 15 * 60 * 1000L
        const val MAX_RUN_AGE_MS = 24 * 60 * 60 * 1000L

        /** Kurzform des Inhalts eines Eintrags, wie er in TMetric liegt (für [TMetricLink.sent]). */
        fun fingerprint(projectId: Long?, note: String, tags: List<String>, billable: Boolean): String =
            listOf(projectId?.toString().orEmpty(), note.trim(), tags.map { it.trim().lowercase() }.sorted().joinToString(","), billable.toString())
                .joinToString("|")

        /** Gleicher Name (ohne Groß/Klein), bei mehreren Treffern der mit passendem Kunden. */
        fun matchProject(name: String, client: String?, list: List<TMetricProject>): TMetricProject? {
            val same = list.filter { it.name.trim().equals(name.trim(), ignoreCase = true) }
            return same.firstOrNull { client != null && it.client.equals(client, ignoreCase = true) } ?: same.firstOrNull()
        }
    }
}
