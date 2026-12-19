package app.zeiterfassung

import android.app.Application
import app.zeiterfassung.data.SettingsStore
import app.zeiterfassung.data.TimeRepository
import app.zeiterfassung.data.db.AppDatabase
import app.zeiterfassung.export.ExportService
import app.zeiterfassung.integration.ConnectorFactory
import app.zeiterfassung.integration.DeliveryEngine
import app.zeiterfassung.integration.DeliveryScheduler
import app.zeiterfassung.nextcloud.CalendarImporter
import app.zeiterfassung.nextcloud.NextcloudScheduler
import app.zeiterfassung.nextcloud.NextcloudService
import app.zeiterfassung.nextcloud.NextcloudStore
import app.zeiterfassung.timer.QuickControls
import app.zeiterfassung.timer.TimerNotifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

open class ZeiterfassungApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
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
    val timerNotifier = TimerNotifier(app)

    val repository = TimeRepository(
        db = database,
        settings = settings,
        appVersion = BuildConfig.VERSION_NAME,
        onEventsQueued = { DeliveryScheduler.kick(app) },
    )

    val exporter = ExportService(repository, settings)

    val nextcloudStore = NextcloudStore(app)
    val calendarImport = CalendarImporter(nextcloudStore, database, repository, ConnectorFactory.sharedHttpClient)
    val nextcloud = NextcloudService(
        nextcloudStore, repository, exporter, ConnectorFactory.sharedHttpClient, importer = calendarImport,
    )

    val deliveryEngine = DeliveryEngine(
        dao = database.integrationDao(),
        connectorFor = { ConnectorFactory.create(app, it) },
    )

    fun start() {
        timerNotifier.createChannel()
        DeliveryScheduler.ensurePeriodic(app)
        DeliveryScheduler.kick(app)
        NextcloudScheduler.ensurePeriodic(app)
        if (nextcloudStore.current.let { it.syncData || it.importCalendars.isNotEmpty() }) NextcloudScheduler.soon(app)
        appScope.launch {
            repository.observeRunning().combine(settings.settings) { running, s -> running to s.showTimerNotification }
                .collect { (running, enabled) ->
                    timerNotifier.update(running, enabled)
                    QuickControls.refresh(app)
                }
        }
    }

    /** Nach Erteilen der Benachrichtigungsberechtigung erneut anzeigen. */
    fun refreshNotification() {
        appScope.launch {
            repository.getRange(0, Long.MAX_VALUE).lastOrNull { it.entry.endEpochMs == null }
                .let { timerNotifier.update(it, settings.current.showTimerNotification) }
        }
    }
}
