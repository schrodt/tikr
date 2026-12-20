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
        myEmail.isNotBlank() && myEmail.lowercase() in e.declinedBy -> "abgelehnt"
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
) {
    private val dao = db.importDao()

    data class Result(val added: Int, val updated: Int, val skipped: Int)

    fun observeSuggestions(): Flow<List<Suggestion>> =
        combine(dao.observeOpen(), dao.observeRules()) { items, rules ->
            items.map { s ->
                val m = SuggestionRules.match(s, rules)
                Suggestion(s, m?.first, m?.second)
            }
        }

    fun observeRules() = dao.observeRules()

    /** Ruft die gewählten Kalender ab und aktualisiert die offenen Vorschläge. */
    suspend fun fetch(): Result {
        val settings = store.current
        val account = settings.account ?: throw NextcloudException(401, tr(R.string.nc_err_not_connected))
        var client = NextcloudClient(http, account)
        // Ältere Anmeldungen kennen die E-Mail-Adresse noch nicht; sie wird für abgelehnte Einladungen gebraucht.
        if (account.email.isBlank()) {
            runCatching { client.fetchUser() }.getOrNull()?.takeIf { it.email.isNotBlank() }?.let { full ->
                store.update { it.copy(account = full) }
                client = NextcloudClient(http, full)
            }
        }
        val email = store.current.account?.email.orEmpty()
        val now = clock()
        val from = now - settings.importDays.coerceIn(1, 90) * DAY
        val exclude = SuggestionRules.keywords(settings.importExclude)
        var added = 0
        var updated = 0
        var skipped = 0
        for (cal in settings.importCalendars) {
            val events = client.queryEvents(cal.href, from, now)
            db.withTransaction {
                val known = dao.inWindow(cal.href, from).associateBy { it.id }
                val seen = mutableSetOf<String>()
                val changes = mutableListOf<CalendarSuggestionEntity>()
                for (e in events) {
                    val id = "${cal.href}|${e.uid}|${e.recurrenceId}"
                    // Termine, die diese App selbst geschrieben hat, sind schon Einträge – weder Vorschlag noch „übersprungen“.
                    if (SuggestionRules.isOwn(e)) continue
                    if (SuggestionRules.skipReason(e, exclude, email, now) != null) {
                        skipped++
                        continue
                    }
                    seen += id
                    val old = known[id]
                    val fresh = CalendarSuggestionEntity(
                        id = id, calendarHref = cal.href, calendarName = cal.name, uid = e.uid,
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
                if (gone.isNotEmpty()) dao.delete(gone)
            }
        }
        dao.prune(settings.importCalendars.map { it.href }.ifEmpty { listOf("") }, from - 60 * DAY)
        return Result(added, updated, skipped)
    }

    /** Ruft ab und merkt sich das Ergebnis für die Anzeige. */
    suspend fun fetchAndRecord(): kotlin.Result<Result> {
        val r = runCatching { fetch() }
        store.update {
            it.copy(
                importLastRunAt = clock(),
                importMessage = r.fold({ res -> describe(res) }, { e -> e.message ?: e.javaClass.simpleName }),
                importFailed = r.isFailure,
            )
        }
        if (store.current.connected) health?.let { h ->
            h.record(app.tikr.health.HealthFlags.NEXTCLOUD_IMPORT, r.isFailure, clock())
            val e = r.exceptionOrNull()
            if (e is NextcloudException && e.code == 401) h.mark(app.tikr.health.HealthFlags.NEXTCLOUD_AUTH, clock())
            else if (r.isSuccess) h.clear(app.tikr.health.HealthFlags.NEXTCLOUD_AUTH)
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

        }.joinToString(" · ")
    }
}
