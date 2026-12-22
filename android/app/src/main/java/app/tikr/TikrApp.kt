package app.tikr

import app.tikr.overview.OverviewRefreshScheduler
import app.tikr.overview.OverviewSync
import app.tikr.overview.OverviewStore
import app.tikr.premium.PremiumStore
import app.tikr.timer.Reminders
import app.tikr.update.Updates
import app.tikr.calendars.CalendarSourcesStore
import app.tikr.calendars.DeviceCalendars
import app.tikr.ui.projectColorsFor
import app.tikr.backup.BackupService
import app.tikr.backup.ConnectionsBackup
import app.tikr.backup.PendingLinksStore
import app.tikr.health.HealthFlags
import app.tikr.i18n.Lang
import java.io.File
import app.tikr.health.ProblemCheckScheduler
import app.tikr.tmetric.TMetricEntryImport
import app.tikr.tmetric.TMetricPullScheduler
import app.tikr.ui.WhatsNew
import app.tikr.tmetric.TMetricProjectRefresh
import app.tikr.tmetric.TMetricProjectRefreshScheduler
import app.tikr.tmetric.TMetricTimerPull
import android.app.Application
import app.tikr.data.SettingsStore
import app.tikr.data.TimeRepository
import app.tikr.data.db.AppDatabase
import app.tikr.export.ExportService
import app.tikr.integration.ConnectorFactory
import app.tikr.integration.DeliveryEngine
import app.tikr.integration.DeliveryScheduler
import app.tikr.nextcloud.CalendarImportScheduler
import app.tikr.nextcloud.CalendarImporter
import app.tikr.nextcloud.NextcloudScheduler
import app.tikr.nextcloud.NextcloudService
import app.tikr.nextcloud.NextcloudStore
import app.tikr.timer.QuickControls
import app.tikr.timer.TimerNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

open class TikrApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        app.tikr.i18n.Lang.init(this)
        CrashLog.install(this)
        container = createContainer()
        container.start()
    }

    /** In Tests überschreibbar (z. B. mit In-Memory-Datenbank). */
    protected open fun createContainer() = AppContainer(this)
}

/** Einfache manuelle Abhängigkeitsverwaltung. */
class AppContainer(
    private val app: Application,
    val database: AppDatabase = AppDatabase.create(app),
) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsStore(app)
    val healthFlags = HealthFlags(app)
    val premium = PremiumStore(app)
    val updates = Updates(app, settings, ConnectorFactory.sharedHttpClient)
    val timerNotifier = TimerNotifier(app)

    val overviewStore = OverviewStore(app)

    val repository = TimeRepository(
        db = database,
        settings = settings,
        appVersion = BuildConfig.VERSION_NAME,
        onEventsQueued = { DeliveryScheduler.kick(app) },
        overviewList = { overviewStore.list.value },
    )
    val overviewSync = OverviewSync(repository, overviewStore)

    val reminders = Reminders(app, settings, repository)

    val exporter = ExportService(repository, settings)

    val backup = BackupService(
        db = database,
        repo = repository,
        settings = settings,
        pending = PendingLinksStore(File(app.filesDir, "backup-pending-tmetric.json")),
        appVersion = BuildConfig.VERSION_NAME,
        getLanguage = { Lang.chosen(app) },
        setLanguage = { Lang.set(app, it) },
    ).also { b -> repository.connectorSaved = { b.attachPending(it) } }

    val nextcloudStore = NextcloudStore(app)
    val calendarSources = CalendarSourcesStore(app)
    val connectionsBackup = ConnectionsBackup(database, settings, nextcloudStore, calendarSources) { backup.attachPending(it) }
    val calendarImport = CalendarImporter(
        nextcloudStore, database, repository, ConnectorFactory.sharedHttpClient, health = healthFlags,
        calendarSources = calendarSources, resolver = app.contentResolver,
        devicePermission = { DeviceCalendars.hasPermission(app) },
    )
    val nextcloud = NextcloudService(
        nextcloudStore, repository, exporter, ConnectorFactory.sharedHttpClient, importer = calendarImport, health = healthFlags,
    )

    val tmetricPull = TMetricTimerPull(database.integrationDao(), repository, ConnectorFactory.sharedHttpClient, health = healthFlags,
        colors = { projectColorsFor(settings.settings.value.colorVision) })
    val tmetricEntryImport = TMetricEntryImport(database.integrationDao(), repository, ConnectorFactory.sharedHttpClient,
        colors = { projectColorsFor(settings.settings.value.colorVision) })

    val deliveryEngine = DeliveryEngine(
        dao = database.integrationDao(),
        connectorFor = { ConnectorFactory.create(app, it) },
    )

    /** „Neu in Version …“ zeigen (einmal nach einem Update oder auf Wunsch unter „Über tikr“). */
    val whatsNew = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Beim Start: Hinweise zur Version zeigen, wenn tikr vorher schon benutzt wurde (nicht nach Neuinstallation). */
    fun checkWhatsNew(version: String = BuildConfig.VERSION_NAME) {
        if (WhatsNew.pending(version, WhatsNew.lastSeen(app), WhatsNew.usedBefore(app))) whatsNew.value = true
        WhatsNew.markSeen(app, version)
    }

    fun start() {
        // Vor allem anderen prüfen, solange noch nichts für diesen Start gespeichert wurde.
        checkWhatsNew()
        appScope.launch { database.moveSecrets() }
        timerNotifier.createChannel()
        DeliveryScheduler.ensurePeriodic(app)
        DeliveryScheduler.kick(app)
        NextcloudScheduler.ensurePeriodic(app)
        if (nextcloudStore.current.syncData) NextcloudScheduler.soon(app)
        appScope.launch {
            kotlinx.coroutines.flow.combine(nextcloudStore.settings, calendarSources.settings) { nc, more ->
                ((nc.connected && nc.importCalendars.isNotEmpty()) || more.anySelected) to nc.importIntervalMinutes
            }
                .distinctUntilChanged()
                .collect { (enabled, minutes) -> CalendarImportScheduler.update(app, enabled, minutes) }
        }
        appScope.launch {
            settings.settings.map { it.checkUpdates }.distinctUntilChanged()
                .collect { updates.schedule(it) }
        }
        appScope.launch {
            settings.settings.map {
                listOf(it.remindLong, it.remindLongHours, it.remindClockOut, it.remindClockOutMinute, it.remindClockIn, it.remindClockInMinute, it.workdays)
            }.distinctUntilChanged().collect { reminders.refresh() }
        }
        appScope.launch {
            settings.settings.map { it.notifyProblems }.distinctUntilChanged()
                .collect { ProblemCheckScheduler.update(app, it) }
        }
        appScope.launch {
            repository.observeConnectors()
                .map { TMetricTimerPull.enabled(it) }
                .distinctUntilChanged()
                .collect { TMetricPullScheduler.update(app, it) }
        }
        appScope.launch {
            repository.observeConnectors()
                .map { TMetricProjectRefresh.configFor(it) != null }
                .distinctUntilChanged()
                .collect { TMetricProjectRefreshScheduler.update(app, it) }
        }
        appScope.launch {
            repository.observeConnectors()
                .map { OverviewStore.active(it)?.configJson }
                .distinctUntilChanged()
                .collect { config ->
                    OverviewRefreshScheduler.update(app, config != null)
                    // Gleich nach dem Einrichten laden; ohne Netz holt es der regelmäßige Abruf nach.
                    if (config != null) runCatching { overviewSync.refresh() }
                }
        }
        // Widget auch bei geänderten Einträgen, Projekten oder Kunden neu zeichnen (z. B. gelöschte Einträge
        // von heute), nicht nur beim laufenden Timer. Mehrere Änderungen kurz hintereinander zählen einmal.
        val widgetDirty = kotlinx.coroutines.flow.MutableSharedFlow<Unit>(
            extraBufferCapacity = 1, onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
        )
        database.invalidationTracker.addObserver(
            object : androidx.room.InvalidationTracker.Observer(arrayOf("time_entries", "projects", "clients", "days_off")) {
                override fun onInvalidated(tables: Set<String>) { widgetDirty.tryEmit(Unit) }
            },
        )
        appScope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            widgetDirty.debounce(500).collect {
                QuickControls.refresh(app)
                // Auch nachgetragene oder geänderte Einträge ändern, woran zu erinnern ist.
                reminders.refresh()
            }
        }
        appScope.launch {
            repository.observeRunning().combine(settings.settings) { running, s -> Triple(running, s.showTimerNotification, s.decimalHours) }
                .collect { (running, enabled, _) ->
                    timerNotifier.update(running, enabled)
                    QuickControls.refresh(app)
                }
        }
    }

    private var lastOpenImport = 0L

    /**
     * Beim Öffnen der App (auch beim Zurückkehren aus dem Hintergrund) die Kalender abrufen.
     * Mehrfaches Öffnen innerhalb einer Minute löst nur einen Abruf aus.
     */
    fun onAppOpened() {
        if (!calendarImport.hasSources()) return
        val now = System.currentTimeMillis()
        if (now - lastOpenImport < 60_000) return
        lastOpenImport = now
        appScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            calendarImport.fetchAndRecord().onFailure { android.util.Log.w("tikr", "Kalenderabruf fehlgeschlagen", it) }
        }
    }

    /** Nach Erteilen der Benachrichtigungsberechtigung erneut anzeigen. */
    fun refreshNotification() {
        appScope.launch {
            timerNotifier.update(repository.observeRunning().first(), settings.current.showTimerNotification)
        }
    }
}
