package app.tikr.tmetric

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tikr.TikrApp
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.ConnectorFactory
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * Lädt die buchbaren TMetric-Projekte einmal täglich neu, damit in TMetric archivierte Projekte (#34) auch an
 * Tagen ohne Buchung erkannt werden – bevor eine Übertragung daran scheitert.
 */
object TMetricProjectRefresh {
    /** Nicht neu laden, wenn die Liste jünger ist (z. B. gerade beim Übertragen oder in den Einstellungen geladen). */
    const val MAX_AGE_MS = 20 * 60 * 60 * 1000L

    /** Die TMetric-Verbindung, für die sich das Neuladen lohnt: eingerichtet und mit zugeordneten Projekten. */
    fun configFor(connectors: List<ConnectorEntity>): TMetricConfig? = connectors
        .filter { it.enabled && it.type == ConnectorType.TMETRIC.name }
        .firstNotNullOfOrNull { runCatching { PayloadJson.decodeFromString(TMetricConfig.serializer(), it.configJson) }.getOrNull() }
        ?.takeIf { it.token.isNotBlank() && it.accountId != 0L && it.projectMap.isNotEmpty() }

    /** @return true, wenn die Liste neu geladen wurde. */
    suspend fun refresh(context: Context, config: TMetricConfig, baseUrl: String = TMetricClient.BASE_URL): Boolean {
        if (!TMetricProjectCache.stale(context, config.accountId, MAX_AGE_MS)) return false
        val list = TMetricClient(ConnectorFactory.sharedHttpClient, config.token, baseUrl).projects(config.accountId)
        TMetricProjectCache.put(context, config.accountId, list)
        return true
    }
}

class TMetricProjectRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as TikrApp).container
        val config = TMetricProjectRefresh.configFor(container.repository.observeConnectors().first()) ?: return Result.success()
        return try {
            TMetricProjectRefresh.refresh(applicationContext, config)
            Result.success()
        } catch (e: TMetricException) {
            if (e.code == 401) container.healthFlags.mark(app.tikr.health.HealthFlags.TMETRIC_AUTH)
            if (e.temporary) Result.retry() else Result.success()
        }
    }
}

object TMetricProjectRefreshScheduler {
    private const val PERIODIC = "tmetric-projects"

    fun update(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC)
            return
        }
        wm.enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<TMetricProjectRefreshWorker>(24, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }
}
