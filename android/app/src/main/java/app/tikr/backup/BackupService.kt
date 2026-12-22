package app.tikr.backup

import androidx.room.withTransaction
import app.tikr.data.SettingsStore
import app.tikr.data.ColorVision
import app.tikr.data.ThemeMode
import app.tikr.data.TimeRepository
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.RemoteLinkEntity
import app.tikr.data.db.SuggestionStatus
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.sync.Snapshot
import app.tikr.sync.SyncMerge
import app.tikr.tmetric.TMetricConfig
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.time.DayOfWeek

/**
 * Erstellt und spielt lokale Backups ein. Eingespielte Daten erzeugen keine Schnittstellen-Ereignisse,
 * es wird also nichts an TMetric, Webhooks oder den Kalender gesendet.
 */
class BackupService(
    private val db: AppDatabase,
    private val repo: TimeRepository,
    private val settings: SettingsStore,
    private val pending: PendingLinksStore,
    private val appVersion: String,
    private val getLanguage: () -> String,
    private val setLanguage: (String) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val integration get() = db.integrationDao()
    private val imports get() = db.importDao()
    private val sync get() = db.syncDao()

    // ---------------------------------------------------------------- Export

    suspend fun export(): BackupFile {
        val (data, rules, suggestions, tmetric) = db.withTransaction {
            val data = withoutRunning(repo.exportSnapshot()).copy(deviceId = "")
            val entryIds = data.entries.map { it.entry.id }.toSet()
            val tmetric = integration.connectorsOfType(ConnectorType.TMETRIC.name).mapNotNull { c ->
                val cfg = config(c) ?: return@mapNotNull null
                if (cfg.accountId <= 0) return@mapNotNull null
                BackupTMetric(
                    accountId = cfg.accountId,
                    accountName = cfg.accountName,
                    links = integration.getLinks(c.id).filter { it.entryId in entryIds }
                        .map { BackupLink(it.entryId, it.dataJson, it.updatedAt) },
                    projectMap = cfg.projectMap,
                    excludedProjects = cfg.excludedProjects,
                    projectRules = c.projectRules,
                    includedUnmatched = cfg.includedUnmatched,
                )
            }
            Quad(data, imports.rules(), imports.decided(), tmetric)
        }
        // Noch nicht zugeordnete Verknüpfungen aus einem früheren Import mitnehmen.
        val withPending = (tmetric + pending.all()).groupBy { it.accountId }.map { (_, list) -> list.reduce(::combine) }
        val s = settings.current
        return BackupFile(
            appVersion = appVersion,
            createdAt = clock(),
            data = data,
            rules = rules,
            suggestions = suggestions,
            settings = BackupSettings(
                weeklyTargetMinutes = s.weeklyTargetMinutes,
                workdays = s.workdays.map { it.name }.sorted(),
                showTimerNotification = s.showTimerNotification,
                autoLegalBreaks = s.autoLegalBreaks,
                reportName = s.reportName,
                themeMode = s.themeMode.name,
                dynamicColors = s.dynamicColors,
                minEntryMinutes = s.minEntryMinutes,
                notifyProblems = s.notifyProblems,
                language = getLanguage(),
                colorVision = s.colorVision.name,
                highContrast = s.highContrast,
                vibrate = s.vibrate,
                checkUpdates = s.checkUpdates,
                updatePrereleases = s.updatePrereleases,
                decimalHours = s.decimalHours,
                remindLong = s.remindLong,
                remindLongHours = s.remindLongHours,
                remindClockOut = s.remindClockOut,
                remindClockOutMinute = s.remindClockOutMinute,
                remindClockIn = s.remindClockIn,
                remindClockInMinute = s.remindClockInMinute,
            ),
            tmetric = withPending,
        )
    }

    /** Läuft ein Timer, ist er nicht im Backup (das Backup könnte erst Wochen später eingespielt werden). */
    suspend fun hasRunningTimer(): Boolean = sync.entries().any { it.endEpochMs == null }

    // ---------------------------------------------------------------- Import

    suspend fun import(file: BackupFile, mode: ImportMode, applySettings: Boolean): ImportResult {
        val now = clock()
        val incoming = withoutRunning(file.data)
        var changes = 0
        var rules = 0
        var attached = 0
        var waiting = 0
        db.withTransaction {
            val local = repo.exportSnapshot()
            val target = when (mode) {
                ImportMode.MERGE -> SyncMerge.merge(local, incoming, now, settings.current.deviceId)
                // Ersetzen: Tage, die das Backup nicht kennt, sind danach nicht mehr markiert.
                ImportMode.REPLACE -> keepRunning(local, incoming).let { t ->
                    val known = t.daysOff.map { it.date }.toSet()
                    t.copy(daysOff = t.daysOff + local.daysOff.filter { it.date !in known }.map { it.copy(off = false, updatedAt = now) })
                }
            }
            val plan = SyncMerge.plan(local, target)
            repo.applySyncPlan(plan)
            changes = plan.changeCount

            val projectIds = sync.projects().map { it.id }.toSet()
            if (mode == ImportMode.REPLACE) imports.rules().forEach { imports.deleteRule(it.id) }
            file.rules.filter { it.projectId in projectIds }.forEach { imports.upsertRule(it); rules++ }

            val decided = imports.decidedIds().toSet()
            imports.upsert(file.suggestions.filter { it.status != SuggestionStatus.OPEN && it.id !in decided })

            for (bt in file.tmetric) {
                val matching = integration.connectorsOfType(ConnectorType.TMETRIC.name)
                    .filter { config(it)?.accountId == bt.accountId }
                if (matching.isEmpty()) {
                    waiting += bt.links.size
                } else {
                    matching.forEach { attached += attach(it, bt) }
                }
            }
        }
        file.tmetric.filter { bt ->
            integration.connectorsOfType(ConnectorType.TMETRIC.name).none { config(it)?.accountId == bt.accountId }
        }.forEach { pending.add(it) }

        var languageChanged = false
        val s = file.settings
        if (applySettings && s != null) {
            settings.update {
                it.copy(
                    weeklyTargetMinutes = s.weeklyTargetMinutes,
                    workdays = s.workdays.mapNotNull { d -> runCatching { DayOfWeek.valueOf(d) }.getOrNull() }.toSet()
                        .ifEmpty { it.workdays },
                    showTimerNotification = s.showTimerNotification,
                    autoLegalBreaks = s.autoLegalBreaks,
                    reportName = s.reportName,
                    themeMode = runCatching { ThemeMode.valueOf(s.themeMode) }.getOrDefault(it.themeMode),
                    dynamicColors = s.dynamicColors,
                    minEntryMinutes = s.minEntryMinutes,
                    notifyProblems = s.notifyProblems,
                    colorVision = s.colorVision?.let { v -> runCatching { ColorVision.valueOf(v) }.getOrNull() } ?: it.colorVision,
                    highContrast = s.highContrast ?: it.highContrast,
                    vibrate = s.vibrate ?: it.vibrate,
                    checkUpdates = s.checkUpdates ?: it.checkUpdates,
                    updatePrereleases = s.updatePrereleases ?: it.updatePrereleases,
                    decimalHours = s.decimalHours ?: it.decimalHours,
                    remindLong = s.remindLong ?: it.remindLong,
                    remindLongHours = s.remindLongHours ?: it.remindLongHours,
                    remindClockOut = s.remindClockOut ?: it.remindClockOut,
                    remindClockOutMinute = s.remindClockOutMinute ?: it.remindClockOutMinute,
                    remindClockIn = s.remindClockIn ?: it.remindClockIn,
                    remindClockInMinute = s.remindClockInMinute ?: it.remindClockInMinute,
                )
            }
            if (s.language != getLanguage()) {
                setLanguage(s.language)
                languageChanged = true
            }
        }
        return ImportResult(changes, rules, attached, waiting, applySettings && s != null, languageChanged)
    }

    /**
     * Ordnet nach dem Einrichten einer TMetric-Verbindung wartende Verknüpfungen aus einem Backup zu, wenn
     * es dasselbe TMetric-Konto ist. Wird nach jedem Speichern einer Verbindung aufgerufen.
     */
    suspend fun attachPending(connector: ConnectorEntity): Int {
        if (connector.type != ConnectorType.TMETRIC.name) return 0
        val accountId = config(connector)?.accountId ?: return 0
        if (accountId <= 0) return 0
        val bt = pending.take(accountId) ?: return 0
        return db.withTransaction { attach(connector, bt) }
    }

    /** Verknüpfungen und fehlende Projektzuordnungen übernehmen, ohne Vorhandenes zu überschreiben. */
    private suspend fun attach(connector: ConnectorEntity, bt: BackupTMetric): Int {
        val entryIds = sync.entries().map { it.id }.toSet()
        val projectIds = sync.projects().map { it.id }.toSet()
        val known = integration.getLinks(connector.id).map { it.entryId }.toSet()
        val links = bt.links.filter { it.entryId in entryIds && it.entryId !in known }
            .map { RemoteLinkEntity(connector.id, it.entryId, it.dataJson, it.updatedAt) }
        if (links.isNotEmpty()) integration.upsertLinks(links)

        // Projektwahl übernehmen, solange an der Verbindung noch keine eigene getroffen wurde.
        val withRules = if (connector.projectRules == null && bt.projectRules != null) {
            connector.copy(projectRules = bt.projectRules).also { integration.upsertConnector(it) }
        } else {
            connector
        }
        val cfg = config(withRules) ?: return links.size
        val addMap = bt.projectMap.filterKeys { it in projectIds && it !in cfg.projectMap && it !in cfg.excludedProjects }
        val addExcluded = if (cfg.projectMap.isEmpty() && cfg.excludedProjects.isEmpty()) {
            bt.excludedProjects.filter { it in projectIds }.toSet()
        } else {
            emptySet()
        }
        val addIncluded = bt.includedUnmatched.filter { it in projectIds && it !in cfg.includedUnmatched }.toSet()
        if (addMap.isNotEmpty() || addExcluded.isNotEmpty() || addIncluded.isNotEmpty()) {
            val next = cfg.copy(
                projectMap = cfg.projectMap + addMap, excludedProjects = cfg.excludedProjects + addExcluded,
                includedUnmatched = cfg.includedUnmatched + addIncluded,
            )
            integration.upsertConnector(withRules.copy(configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), next)))
        }
        return links.size
    }

    private fun config(c: ConnectorEntity): TMetricConfig? =
        runCatching { PayloadJson.decodeFromString(TMetricConfig.serializer(), c.configJson) }.getOrNull()

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    companion object {
        /** Laufende Einträge (Timer) und ihre Tag-Zuordnungen entfernen. */
        fun withoutRunning(s: Snapshot): Snapshot = s.copy(entries = s.entries.filter { it.entry.endEpochMs != null })

        /**
         * Ziel für „Ersetzen“: der Stand aus dem Backup, ergänzt um einen lokal laufenden Timer samt Projekt,
         * Kunde und Tags, damit er nicht verloren geht.
         */
        fun keepRunning(local: Snapshot, incoming: Snapshot): Snapshot {
            val running = local.entries.filter { it.entry.endEpochMs == null }
            if (running.isEmpty()) return incoming
            val projectIds = running.mapNotNull { it.entry.projectId }.toSet()
            val projects = local.projects.filter { it.id in projectIds && incoming.projects.none { p -> p.id == it.id } }
            val clientIds = projects.mapNotNull { it.clientId }.toSet()
            val clients = local.clients.filter { it.id in clientIds && incoming.clients.none { c -> c.id == it.id } }
            val tagIds = running.flatMap { it.tagIds }.toSet()
            val tags = local.tags.filter { it.id in tagIds && incoming.tags.none { t -> t.id == it.id } }
            return incoming.copy(
                clients = incoming.clients + clients,
                projects = incoming.projects + projects,
                tags = incoming.tags + tags,
                entries = incoming.entries.filter { e -> running.none { it.entry.id == e.entry.id } } + running,
                tombstones = incoming.tombstones.filter { t ->
                    t.id !in (running.map { it.entry.id } + projects.map { it.id } + clients.map { it.id } + tags.map { it.id })
                },
            )
        }

        fun combine(a: BackupTMetric, b: BackupTMetric): BackupTMetric = a.copy(
            accountName = a.accountName.ifEmpty { b.accountName },
            links = (a.links + b.links).groupBy { it.entryId }.map { (_, l) -> l.maxBy { it.updatedAt } },
            projectMap = b.projectMap + a.projectMap,
            excludedProjects = a.excludedProjects + b.excludedProjects,
            projectRules = a.projectRules ?: b.projectRules,
            includedUnmatched = a.includedUnmatched + b.includedUnmatched,
        )
    }
}

/** Verknüpfungen aus einem Backup, deren TMetric-Verbindung noch nicht eingerichtet ist. */
class PendingLinksStore(private val file: File) {
    private val mutex = Mutex()

    suspend fun all(): List<BackupTMetric> = mutex.withLock { read() }

    suspend fun add(item: BackupTMetric) = mutex.withLock {
        val list = read()
        val existing = list.firstOrNull { it.accountId == item.accountId }
        write(list.filter { it.accountId != item.accountId } + (existing?.let { BackupService.combine(item, it) } ?: item))
    }

    suspend fun take(accountId: Long): BackupTMetric? = mutex.withLock {
        val list = read()
        val hit = list.firstOrNull { it.accountId == accountId } ?: return@withLock null
        write(list.filter { it.accountId != accountId })
        hit
    }

    private fun read(): List<BackupTMetric> = runCatching {
        if (!file.exists()) emptyList()
        else BackupFile.json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(BackupTMetric.serializer()), file.readText())
    }.getOrDefault(emptyList())

    private fun write(list: List<BackupTMetric>) {
        if (list.isEmpty()) { file.delete(); return }
        file.parentFile?.mkdirs()
        val tmp = File(file.path + ".tmp")
        tmp.writeText(BackupFile.json.encodeToString(kotlinx.serialization.builtins.ListSerializer(BackupTMetric.serializer()), list))
        tmp.renameTo(file)
    }
}
