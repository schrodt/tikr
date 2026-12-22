package app.tikr.nextcloud

import androidx.room.withTransaction
import app.tikr.R
import app.tikr.data.EntryDraft
import app.tikr.data.TimeRepository
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.AssignmentRuleEntity
import app.tikr.data.db.CalendarSuggestionEntity
import app.tikr.data.db.SuggestionStatus
import app.tikr.i18n.tr
import app.tikr.i18n.trPlural
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import android.content.ContentResolver
import app.tikr.calendars.CalDav
import app.tikr.calendars.CalendarSourcesStore
import app.tikr.calendars.DeviceCalendars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.util.UUID

/** Ein offener Vorschlag mit dem Projekt, das die Regeln dafür vorsehen. */
data class Suggestion(
    val item: CalendarSuggestionEntity,
    val projectId: String?,
    /** Woher die Zuordnung kommt: gelernte Regel, Stichwort oder keine. */
    val reason: String?,
)

/** Entscheidet, welche Termine Arbeitszeit sein können und welchem Projekt sie gehören. */
object SuggestionRules {
    fun normalizeTitle(title: String) = title.trim().lowercase().replace(Regex("\\s+"), " ")

    fun keywords(csv: String) = csv.split(',', ';', '\n').map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    fun isOwn(e: CalendarEvent) = e.uid.endsWith("@zeiterfassung")

    /** @return Grund, warum der Termin übersprungen wird, oder null. */
    fun skipReason(e: CalendarEvent, exclude: List<String>, myEmail: String, nowMs: Long): String? = when {
        e.allDay -> "ganztägig"
        e.status == "CANCELLED" -> "abgesagt"
        e.declinedBySelf || (myEmail.isNotBlank() && myEmail.lowercase() in e.declinedBy) -> "abgelehnt"
        e.free -> "als frei markiert"
        e.endEpochMs <= e.startEpochMs -> "ohne Dauer"
        e.endEpochMs > nowMs -> "noch nicht vorbei"
        e.uid.endsWith("@zeiterfassung") -> "von dieser App"
        exclude.any { k -> e.title.lowercase().contains(k) || e.categories.any { it.lowercase().contains(k) } } ->
            "Ausschluss-Stichwort"
        else -> null
    }

    /**
     * Gelernte Regeln (genauer Titel) gehen vor; sonst gewinnt die eigene Regel mit dem längsten Stichwort,
     * das in Titel, Ort, Beschreibung oder Kategorien vorkommt.
     */
    fun match(s: CalendarSuggestionEntity, rules: List<AssignmentRuleEntity>): Pair<String, String>? {
        val title = normalizeTitle(s.title)
        rules.firstOrNull { it.learned && it.keyword == title }?.let { return it.projectId to "gelernt" }
        val haystack = listOf(s.title, s.location, s.description, s.categories).joinToString("\n").lowercase()
        return rules.filter { !it.learned && it.keyword.isNotBlank() && haystack.contains(it.keyword.trim().lowercase()) }
            .maxByOrNull { it.keyword.trim().length }
            ?.let { it.projectId to "Regel „${it.keyword.trim()}“" }
    }
}

/** Holt Termine aus Nextcloud-Kalendern und macht daraus Vorschläge für Arbeitszeiten. */
class CalendarImporter(
    private val store: NextcloudStore,
    private val db: AppDatabase,
    private val repo: TimeRepository,
    private val http: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
    private val health: app.tikr.health.HealthFlags? = null,
    private val calendarSources: CalendarSourcesStore? = null,
    private val resolver: ContentResolver? = null,
    private val devicePermission: () -> Boolean = { false },
) {
    private val dao = db.importDao()

    data class Result(val added: Int, val updated: Int, val skipped: Int, val failures: List<SourceFailure> = emptyList())

    fun observeSuggestions(): Flow<List<Suggestion>> =
        combine(dao.observeOpen(), dao.observeRules()) { items, rules ->
            items.map { s ->
                val m = SuggestionRules.match(s, rules)
                Suggestion(s, m?.first, m?.second)
            }
        }

    fun observeRules() = dao.observeRules()

    /** Ist mindestens ein Kalender gewählt, aus dem Vorschläge kommen können? */
    fun hasSources(): Boolean {
        val nc = store.current
        val more = calendarSources?.current
        return (nc.connected && nc.importCalendars.isNotEmpty()) ||
            more?.caldav?.any { it.calendars.isNotEmpty() } == true ||
            (more?.device?.isNotEmpty() == true && devicePermission())
    }

    /** Namen aller gewählten Kalender, für Hinweistexte. */
    fun sourceNames(): List<String> {
        val nc = store.current
        val more = calendarSources?.current
        return buildList {
            if (nc.connected) addAll(nc.importCalendars.map { it.name })
            if (devicePermission()) more?.device?.forEach { add(it.name) }
            more?.caldav?.forEach { a -> a.calendars.forEach { add("${a.name} · ${it.name}") } }
        }
    }

    /** Ein Kalender, aus dem Vorschläge kommen; [key] ist zugleich `calendarHref` der Vorschläge. */
    private class Source(
        val key: String,
        val name: String,
        val email: String,
        val nextcloud: Boolean,
        val load: suspend (Long, Long) -> List<CalendarEvent>,
    )

    /** Fehler der Nextcloud-Kalender beim letzten Abruf (für die Hinweise), auch wenn andere Quellen klappten. */
    @Volatile private var lastNextcloudError: Throwable? = null

    /** Fehler einer einzelnen Quelle; die übrigen Quellen werden trotzdem abgerufen. */
    class SourceFailure(val name: String, val error: Throwable, val nextcloud: Boolean)

    private suspend fun sources(): List<Source> = buildList {
        val settings = store.current
        settings.account?.let { account ->
            if (settings.importCalendars.isEmpty()) return@let
            var client = NextcloudClient(http, account)
            // Ältere Anmeldungen kennen die E-Mail-Adresse noch nicht; sie wird für abgelehnte Einladungen gebraucht.
            if (account.email.isBlank()) {
                runCatching { client.fetchUser() }.getOrNull()?.takeIf { it.email.isNotBlank() }?.let { full ->
                    store.update { it.copy(account = full) }
                    client = NextcloudClient(http, full)
                }
            }
            val email = store.current.account?.email.orEmpty()
            val c = client
            settings.importCalendars.forEach { cal ->
                add(Source(cal.href, cal.name, email, nextcloud = true) { f, t -> c.queryEvents(cal.href, f, t) })
            }
        }
        val more = calendarSources?.current ?: return@buildList
        val r = resolver
        if (r != null && devicePermission()) {
            // Derselbe Kalender über DAVx⁵ und über Nextcloud: nur einmal abrufen (über Nextcloud).
            val ncServer = settings.account?.server
            val dup = if (ncServer == null || settings.importCalendars.isEmpty() || more.device.isEmpty()) emptySet() else
                DeviceCalendars.duplicatesOfNextcloud(
                    withContext(Dispatchers.IO) { runCatching { DeviceCalendars.list(r) }.getOrDefault(emptyList()) },
                    ncServer, settings.importCalendars.map { it.href },
                )
            more.device.filterNot { it.id in dup }.forEach { cal ->
                add(Source(CalendarSourcesStore.deviceKey(cal.id), cal.name, "", nextcloud = false) { f, t ->
                    withContext(Dispatchers.IO) { DeviceCalendars.events(r, cal.id, f, t) }
                })
            }
        }
        more.caldav.forEach { acc ->
            val dav = CalDav(http, acc.server, acc.user, acc.password)
            acc.calendars.forEach { cal ->
                add(Source(CalendarSourcesStore.caldavKey(acc.id, cal.href), "${acc.name} · ${cal.name}", acc.email, nextcloud = false) { f, t ->
                    dav.events(cal.href, f, t)
                })
            }
        }
    }

    /** Ruft die gewählten Kalender aller Quellen ab und aktualisiert die offenen Vorschläge. */
    suspend fun fetch(): Result {
        val settings = store.current
        if (settings.account == null && settings.importCalendars.isNotEmpty() && calendarSources?.current?.anySelected != true) {
            throw NextcloudException(401, tr(R.string.nc_err_not_connected))
        }
        val now = clock()
        val from = now - settings.importDays.coerceIn(1, 90) * DAY
        val exclude = SuggestionRules.keywords(settings.importExclude)
        var added = 0
        var updated = 0
        var skipped = 0
        val failures = mutableListOf<SourceFailure>()
        lastNextcloudError = null
        val all = sources()
        for (cal in all) {
            val events = try {
                cal.load(from, now)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                failures += SourceFailure(cal.name, e, cal.nextcloud)
                continue
            }
            db.withTransaction {
                val known = dao.inWindow(cal.key, from).associateBy { it.id }
                val seen = mutableSetOf<String>()
                val changes = mutableListOf<CalendarSuggestionEntity>()
                for (e in events) {
                    val id = "${cal.key}|${e.uid}|${e.recurrenceId}"
                    // Termine, die diese App selbst geschrieben hat, sind schon Einträge – weder Vorschlag noch „übersprungen“.
                    if (SuggestionRules.isOwn(e)) continue
                    if (SuggestionRules.skipReason(e, exclude, cal.email, now) != null) {
                        skipped++
                        continue
                    }
                    seen += id
                    val old = known[id]
                    val fresh = CalendarSuggestionEntity(
                        id = id, calendarHref = cal.key, calendarName = cal.name, uid = e.uid,
                        title = e.title, location = e.location, description = e.description.take(2000),
                        categories = e.categories.joinToString(", "),
                        startEpochMs = e.startEpochMs, endEpochMs = e.endEpochMs, updatedAt = now,
                    )
                    when {
                        old == null -> { changes += fresh; added++ }
                        // Bereits übernommen oder verworfen: nicht wieder anbieten.
                        old.status != SuggestionStatus.OPEN -> Unit
                        old.copy(updatedAt = now) != fresh -> { changes += fresh; updated++ }
                    }
                }
                if (changes.isNotEmpty()) dao.upsert(changes)
                // Offene Vorschläge, deren Termin gelöscht, abgesagt oder ausgeschlossen wurde, verschwinden.
                val gone = known.values.filter { it.status == SuggestionStatus.OPEN && it.id !in seen }.map { it.id }
                gone.chunked(500).forEach { dao.delete(it) }
            }
        }
        lastNextcloudError = failures.firstOrNull { it.nextcloud }?.error
        // Schlägt alles fehl, gilt der Abruf als gescheitert (z. B. abgelaufene Anmeldung).
        if (all.isNotEmpty() && failures.size == all.size) throw failures.first().error
        dao.prune(all.map { it.key }.ifEmpty { listOf("") }, from - 60 * DAY)
        return Result(added, updated, skipped, failures)
    }

    /** Ruft ab und merkt sich das Ergebnis für die Anzeige. */
    suspend fun fetchAndRecord(): kotlin.Result<Result> {
        val r = runCatching { fetch() }
        store.update {
            it.copy(
                importLastRunAt = clock(),
                importMessage = r.fold({ res -> describe(res) }, { e -> e.message ?: e.javaClass.simpleName }),
                importFailed = r.isFailure || r.getOrNull()?.failures?.isNotEmpty() == true,
            )
        }
        if (store.current.connected) health?.let { h ->
            // Nur Fehler der Nextcloud-Kalender zählen hier; andere Quellen zeigt die Seite „Kalender“.
            val ncFailure = lastNextcloudError
                ?: r.exceptionOrNull()?.takeIf { calendarSources?.current?.anySelected != true }
            h.record(app.tikr.health.HealthFlags.NEXTCLOUD_IMPORT, ncFailure != null, clock())
            if (ncFailure is NextcloudException && ncFailure.code == 401) h.mark(app.tikr.health.HealthFlags.NEXTCLOUD_AUTH, clock())
            else if (ncFailure == null && store.current.importCalendars.isNotEmpty()) h.clear(app.tikr.health.HealthFlags.NEXTCLOUD_AUTH)
        }
        return r
    }

    /** Übernimmt einen Vorschlag als Eintrag und merkt sich die Projektwahl für Termine mit gleichem Titel. */
    suspend fun accept(id: String, projectId: String?): String? {
        val s = dao.get(id)?.takeIf { it.status == SuggestionStatus.OPEN } ?: return null
        val entryId = UUID.randomUUID().toString()
        repo.saveEntry(
            EntryDraft(
                id = entryId,
                projectId = projectId,
                startEpochMs = s.startEpochMs,
                endEpochMs = s.endEpochMs,
                note = s.title,
            ),
        )
        val now = clock()
        db.withTransaction {
            dao.setStatus(id, SuggestionStatus.ACCEPTED, entryId, now)
            learn(s.title, projectId, now)
        }
        return entryId
    }

    /** Offene Vorschläge verwerfen, z. B. nach dem Trennen der Nextcloud. */
    suspend fun clearOpen() = dao.prune(listOf(""), 0)

    suspend fun dismiss(id: String) = dao.setStatus(id, SuggestionStatus.DISMISSED, null, clock())

    private suspend fun learn(title: String, projectId: String?, now: Long) {
        val key = SuggestionRules.normalizeTitle(title)
        if (key.isEmpty()) return
        dao.deleteLearned(key)
        if (projectId != null) dao.upsertRule(AssignmentRuleEntity(UUID.randomUUID().toString(), key, projectId, true, now))
    }

    suspend fun saveRule(keyword: String, projectId: String, id: String? = null) {
        require(keyword.isNotBlank()) { tr(R.string.nc_err_keyword_missing) }
        dao.upsertRule(AssignmentRuleEntity(id ?: UUID.randomUUID().toString(), keyword.trim(), projectId, false, clock()))
    }

    suspend fun deleteRule(id: String) = dao.deleteRule(id)

    companion object {
        private const val DAY = 24 * 60 * 60 * 1000L

        fun describe(r: Result) = buildList {
            add(trPlural(R.plurals.nc_import_new_suggestions, r.added))
            if (r.updated > 0) add(tr(R.string.nc_import_updated, r.updated))
            if (r.skipped > 0) add(trPlural(R.plurals.nc_import_skipped, r.skipped))
            r.failures.forEach { add("${it.name}: ${it.error.message ?: it.error.javaClass.simpleName}") }

        }.joinToString(" · ")
    }
}
