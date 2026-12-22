package app.tikr.integration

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
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.DeliveryStatus
import app.tikr.data.db.IntegrationDao
import app.tikr.i18n.tr
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Stellt fällige Ereignisse an die Schnittstellen zu.
 *
 * - Pro Schnittstelle in Entstehungsreihenfolge: schlägt ein Ereignis vorübergehend fehl,
 *   werden spätere Ereignisse dieser Schnittstelle zurückgehalten.
 * - Vorübergehende Fehler: exponentielles Backoff (30 s bis 6 h). Ist der Empfänger nicht da oder fehlt eine Angabe,
 *   wartet das Ereignis beliebig lange; scheitert der Empfänger daran, ist es nach [MAX_ATTEMPTS] Versuchen FAILED.
 * - Dauerhafte Fehler (z. B. HTTP 400/401/404): sofort FAILED, lässt sich in den Einstellungen erneut anstoßen.
 */
class DeliveryEngine(
    private val dao: IntegrationDao,
    private val connectorFor: (ConnectorEntity) -> Connector?,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** @return Zeitpunkt des nächsten fälligen Versuchs oder null, wenn nichts mehr offen ist. */
    suspend fun runOnce(): Long? = runLock.withLock { runLocked() }

    private suspend fun runLocked(): Long? {
        val now = clock()
        val blocked = mutableSetOf<String>()
        val cache = mutableMapOf<String, Pair<ConnectorEntity, Connector>?>()
        var nextDue: Long? = null
        fun due(at: Long) {
            nextDue = nextDue?.let { minOf(it, at) } ?: at
        }

        for (p in dao.getPending()) {
            val d = p.delivery
            if (d.connectorId in blocked) continue
            if (d.nextAttemptAt > now) {
                blocked += d.connectorId
                due(d.nextAttemptAt)
                continue
            }
            val resolved = cache.getOrPut(d.connectorId) {
                dao.getConnector(d.connectorId)?.let { e -> connectorFor(e)?.let { e to it } }
            }
            if (resolved == null || !resolved.first.enabled) {
                // Deaktivierte Schnittstellen behalten ihre offenen Ereignisse bis zur Reaktivierung.
                blocked += d.connectorId
                continue
            }
            val event = runCatching { PayloadJson.decodeFromString(EventDto.serializer(), p.payloadJson) }.getOrNull()
            val result = if (event == null) {
                DeliveryResult.Fatal(tr(R.string.conn_error_unreadable))
            } else {
                runCatching { resolved.second.deliver(event) }
                    .getOrElse {
                        if (it is CancellationException) throw it
                        DeliveryResult.Retry(it.message ?: it.javaClass.simpleName, giveUp = true)
                    }
            }
            val attempts = d.attempts + 1
            val t = clock()
            when (result) {
                DeliveryResult.Success ->
                    dao.updateDelivery(d.eventId, d.connectorId, DeliveryStatus.DONE, attempts, t, null, t)
                is DeliveryResult.Fatal ->
                    dao.updateDelivery(d.eventId, d.connectorId, DeliveryStatus.FAILED, attempts, t, result.message, t)
                is DeliveryResult.Retry -> {
                    blocked += d.connectorId
                    if (result.giveUp && attempts >= MAX_ATTEMPTS) {
                        dao.updateDelivery(d.eventId, d.connectorId, DeliveryStatus.FAILED, attempts, t, result.message, t)
                    } else {
                        val next = t + backoffMs(attempts)
                        // Reines Warten verbraucht keine Versuche; gezählt wird nur bis zum größten Abstand.
                        val counted = if (result.giveUp) attempts else minOf(attempts, WAIT_ATTEMPTS)
                        dao.updateDelivery(d.eventId, d.connectorId, DeliveryStatus.PENDING, counted, next, result.message, t)
                        due(next)
                    }
                }
            }
        }
        dao.pruneDelivered(now - TimeUnit.DAYS.toMillis(30))
        return nextDue
    }

    companion object {
        const val MAX_ATTEMPTS = 25
        private const val WAIT_ATTEMPTS = 11

        /**
         * Nie zwei Zustellläufe gleichzeitig: sonst könnte ein älteres Ereignis (z. B. „geändert“)
         * nach einem neueren („gelöscht“) ankommen und den Eintrag beim Empfänger wiederherstellen.
         */
        private val runLock = Mutex()

        fun backoffMs(attempts: Int): Long {
            val base = 30_000L shl (attempts - 1).coerceIn(0, 10)
            return minOf(base, TimeUnit.HOURS.toMillis(6))
        }
    }
}

class DeliveryWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as TikrApp).container
        val next = container.deliveryEngine.runOnce()
        if (next != null) {
            DeliveryScheduler.scheduleRetry(applicationContext, next - System.currentTimeMillis())
        }
        return Result.success()
    }
}

object DeliveryScheduler {
    private const val NOW = "delivery-now"
    private const val RETRY = "delivery-retry"
    private const val PERIODIC = "delivery-periodic"

    /** Sofort zustellen (nach einer Änderung). */
    fun kick(context: Context) {
        val request = OneTimeWorkRequestBuilder<DeliveryWorker>().build()
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    fun scheduleRetry(context: Context, delayMs: Long) {
        val request = OneTimeWorkRequestBuilder<DeliveryWorker>()
            .setInitialDelay(delayMs.coerceAtLeast(0), TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(RETRY, ExistingWorkPolicy.REPLACE, request)
    }

    /** Sicherheitsnetz: stündlich bei Netz nachsehen, ob noch etwas offen ist. */
    fun ensurePeriodic(context: Context) {
        val request = PeriodicWorkRequestBuilder<DeliveryWorker>(1, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, request)
    }
}
