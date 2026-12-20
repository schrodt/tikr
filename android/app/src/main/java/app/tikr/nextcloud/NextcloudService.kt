package app.tikr.nextcloud

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tikr.R
import app.tikr.TikrApp
import app.tikr.data.TimeRepository
import app.tikr.data.db.ConnectorEntity
import app.tikr.export.ExportFormat
import app.tikr.export.ExportService
import app.tikr.export.Exporters
import app.tikr.i18n.tr
import app.tikr.i18n.trPlural
import app.tikr.integration.EventMapper
import app.tikr.integration.PayloadJson
import app.tikr.sync.Snapshot
import okhttp3.OkHttpClient
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/** Bündelt alles, was die App mit der Nextcloud macht: Kalender einrichten, Berichte ablegen, Daten abgleichen. */
class NextcloudService(
    private val store: NextcloudStore,
    private val repo: TimeRepository,
    private val exporter: ExportService,
    private val http: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
    private val importer: CalendarImporter? = null,
    private val health: app.tikr.health.HealthFlags? = null,
) {
    fun client(): NextcloudClient =
        NextcloudClient(http, store.current.account ?: throw NextcloudException(401, tr(R.string.nc_err_not_connected)))

    /** Prüft die Zugangsdaten, ergänzt Benutzer-ID/Namen und speichert das Konto. */
    suspend fun connect(account: NextcloudAccount): NextcloudAccount {
        val full = NextcloudClient(http, account).fetchUser()
        store.update { it.copy(account = full, lastMessage = "", lastFailed = false) }
        health?.clear(app.tikr.health.HealthFlags.NEXTCLOUD_AUTH, app.tikr.health.HealthFlags.NEXTCLOUD_SYNC, app.tikr.health.HealthFlags.NEXTCLOUD_IMPORT)
        return full
    }

    suspend fun disconnect() {
        store.update { NextcloudSettings(folder = it.folder) }
        health?.clear(app.tikr.health.HealthFlags.NEXTCLOUD_AUTH, app.tikr.health.HealthFlags.NEXTCLOUD_SYNC, app.tikr.health.HealthFlags.NEXTCLOUD_IMPORT)
        importer?.clearOpen()
        repo.getConnector(CalendarConnector.ID)?.let { repo.deleteConnector(it) }
    }

    // ------------------------------------------------------------------ Kalender

    /** Kalender wählen (oder mit [href] = null abschalten); richtet die Schnittstelle dafür ein. */
    suspend fun selectCalendar(href: String?, name: String) {
        store.update { it.copy(calendarHref = href, calendarName = if (href == null) "" else name) }
        val existing = repo.getConnector(CalendarConnector.ID)
        if (href == null) {
            existing?.let { repo.deleteConnector(it) }
            return
        }
        repo.saveConnector(
            ConnectorEntity(
                id = CalendarConnector.ID,
                name = tr(R.string.nc_connector_name, name),
                type = app.tikr.integration.ConnectorType.NEXTCLOUD_CALENDAR.name,
                enabled = true,
                configJson = PayloadJson.encodeToString(CalendarConfig.serializer(), CalendarConfig(href)),
                eventFilter = CalendarConnector.EVENTS,
                createdAt = existing?.createdAt ?: clock(),
            ),
        )
    }

    /** Legt den Kalender „Arbeitszeit“ an (oder nimmt einen freien Namen) und wählt ihn aus. */
    suspend fun createAndSelectCalendar(name: String = tr(R.string.nc_default_calendar_name)): NcCalendar {
        val client = client()
        val existing = client.listCalendars()
        val base = "zeiterfassung"
        // Gelöschte Kalender liegen noch im Papierkorb der Nextcloud und belegen ihren Namen (405);
        // dann einfach den nächsten freien versuchen.
        val candidates = generateSequence(1) { it + 1 }.map { if (it == 1) base else "$base-$it" }
            .filter { s -> existing.none { it.href.trimEnd('/').endsWith("/$s") } }
            .take(30)
        var href: String? = null
        for (slug in candidates) {
            try {
                href = client.createCalendar(slug, name)
                break
            } catch (e: NextcloudException) {
                if (e.code != 405) throw e
            }
        }
        if (href == null) throw NextcloudException(405, tr(R.string.nc_err_no_free_calendar_name))
        selectCalendar(href, name)
        return NcCalendar(href, name, "#1F5F8B", true)
    }

    /** Schreibt alle abgeschlossenen Einträge in den gewählten Kalender. @return Anzahl. */
    suspend fun pushAllToCalendar(onProgress: (Int, Int) -> Unit = { _, _ -> }): Int {
        val href = store.current.calendarHref ?: return 0
        val client = client()
        val entries = repo.getAll().map(EventMapper::toEntryDto).filter { !it.running && it.end != null }
        entries.forEachIndexed { i, e ->
            client.putEvent(href, e.id, Exporters.ical(listOf(e)))
            onProgress(i + 1, entries.size)
        }
        return entries.size
    }

    // ------------------------------------------------------------------ Dateien & Abgleich

    val dataFile get() = store.current.folder.trim('/') + "/" + DATA_FILE

    /**
     * Gleicht alle Daten mit der Datei in der Nextcloud ab: herunterladen, zusammenführen,
     * zurückschreiben. Schreibt nur, wenn die Datei seit dem Lesen unverändert ist (ETag),
     * sonst wird neu gelesen. @return Anzahl der lokal übernommenen Änderungen.
     */
    suspend fun syncData(): Int {
        val client = client()
        client.ensureFolder(store.current.folder)
        repeat(3) {
            val remoteFile = client.getFile(dataFile)
            val remote = remoteFile?.let { Snapshot.decode(it.bytes.toString(Charsets.UTF_8)) }
            val (merged, changes) = repo.mergeRemote(remote)
            try {
                client.putFile(
                    dataFile, merged.encode().toByteArray(), "application/json",
                    ifMatch = remoteFile?.etag, ifNoneMatch = remoteFile == null,
                )
                return changes
            } catch (e: NextcloudException) {
                if (e.code != 412) throw e
            }
        }
        throw NextcloudException(409, tr(R.string.nc_err_concurrent_changes))
    }

    /** Legt PDF- und CSV-Bericht für den aktuellen und den Vormonat in den Ordner „Berichte“. */
    suspend fun uploadReports(
        today: LocalDate = LocalDate.now(ZoneId.systemDefault()),
        formats: List<ExportFormat> = listOf(ExportFormat.PDF, ExportFormat.CSV),
    ): List<String> {
        val client = client()
        val folder = store.current.folder.trim('/') + "/" + tr(R.string.nc_reports_folder)
        client.ensureFolder(folder)
        val uploaded = mutableListOf<String>()
        for (month in listOf(YearMonth.from(today).minusMonths(1), YearMonth.from(today))) {
            val from = month.atDay(1)
            val to = month.atEndOfMonth()
            for (format in formats) {
                val name = "$folder/" + tr(R.string.nc_report_file_name, month.toString()) + ".${format.extension}"
                client.putFile(name, exporter.render(format, from, to), format.mimeType)
                uploaded += name
            }
        }
        return uploaded
    }

    /** Führt alle eingeschalteten Dateiaufgaben aus und merkt sich das Ergebnis. */
    suspend fun runScheduled(): Result<String> {
        val s = store.current
        if (!s.connected) return Result.success("")
        if (!s.syncData && !s.uploadReports) return Result.success("")
        val result = runCatching {
            buildList {
                if (s.syncData) {
                    val n = syncData()
                    add(if (n == 0) tr(R.string.nc_data_synced) else trPlural(R.plurals.nc_data_synced_changes, n))
                }
                if (s.uploadReports) add(uploadReports().size.let { trPlural(R.plurals.nc_reports_uploaded, it) })
            }.joinToString(" · ")
        }
        store.update {
            it.copy(
                lastRunAt = clock(),
                lastMessage = result.getOrElse { e -> e.message ?: e.javaClass.simpleName },
                lastFailed = result.isFailure,
            )
        }
        health?.let { h ->
            h.record(app.tikr.health.HealthFlags.NEXTCLOUD_SYNC, result.isFailure, clock())
            val e = result.exceptionOrNull()
            if (e is NextcloudException && e.code == 401) h.mark(app.tikr.health.HealthFlags.NEXTCLOUD_AUTH, clock())
            else if (result.isSuccess) h.clear(app.tikr.health.HealthFlags.NEXTCLOUD_AUTH)
        }
        return result
    }

    companion object {
        const val DATA_FILE = "zeiterfassung-daten.json"
    }
}

class NextcloudWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val service = (applicationContext as TikrApp).container.nextcloud
        val result = service.runScheduled()
        val temporary = (result.exceptionOrNull() as? NextcloudException)?.temporary ?: false
        return if (result.isFailure && temporary && runAttemptCount < 5) Result.retry() else Result.success()
    }
}

/** Ruft die Kalender für Terminvorschläge im Hintergrund ab (eigener Abstand, siehe [CalendarImportScheduler]). */
class CalendarImportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as app.tikr.TikrApp).container
        val s = container.nextcloudStore.current
        if (!s.connected || s.importCalendars.isEmpty()) return Result.success()
        val r = container.calendarImport.fetchAndRecord()
        val temporary = (r.exceptionOrNull() as? NextcloudException)?.temporary ?: false
        return if (r.isFailure && temporary && runAttemptCount < 3) Result.retry() else Result.success()
    }
}

object CalendarImportScheduler {
    private const val PERIODIC = "calendar-import-periodic"
    private const val NOW = "calendar-import-now"
    /** Auswahl in den Einstellungen; Android führt Hintergrundjobs höchstens alle 15 Minuten aus. */
    val INTERVALS = listOf(15, 30, 60, 120, 360, 720, 1440)
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun label(minutes: Int): String = when {
        minutes < 60 -> trPlural(R.plurals.nc_interval_minutes, minutes)
        minutes == 60 -> tr(R.string.nc_interval_hourly)
        minutes == 1440 -> tr(R.string.nc_interval_daily)
        else -> trPlural(R.plurals.nc_interval_hours, minutes / 60)

    }

    /** Hintergrundabruf an die Einstellungen anpassen: aus, wenn nicht verbunden oder kein Kalender gewählt. */
    fun update(context: Context, enabled: Boolean, intervalMinutes: Int) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC)
            return
        }
        val minutes = intervalMinutes.coerceIn(15, 1440).toLong()
        wm.enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
            PeriodicWorkRequestBuilder<CalendarImportWorker>(minutes, TimeUnit.MINUTES)
                .setInitialDelay(minutes, TimeUnit.MINUTES)
                .setConstraints(network).build(),
        )
    }

    /** Einmal bald abrufen, z. B. nach geänderter Kalenderauswahl. */
    fun now(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            NOW, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<CalendarImportWorker>().setConstraints(network).build(),
        )
    }
}

object NextcloudScheduler {
    private const val PERIODIC = "nextcloud-periodic"
    private const val NOW = "nextcloud-now"
    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun ensurePeriodic(context: Context) {
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NextcloudWorker>(6, TimeUnit.HOURS).setConstraints(network).build(),
        )
    }

    /** Abgleich bald ausführen; mehrere Aufrufe kurz hintereinander werden zusammengefasst. */
    fun soon(context: Context, delayMinutes: Long = 0) {
        WorkManager.getInstance(context).enqueueUniqueWork(
            NOW, ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<NextcloudWorker>().setConstraints(network)
                .setInitialDelay(delayMinutes, TimeUnit.MINUTES).build(),
        )
    }
}
