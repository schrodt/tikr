package app.tikr.overview

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tikr.TikrApp
import app.tikr.data.TimeRepository
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.integration.ConnectorFactory
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient

/** Lädt die Liste und pflegt daraus die geteilten Projekte. */
class OverviewSync(
    private val repo: TimeRepository,
    private val store: OverviewStore,
    private val http: OkHttpClient = ConnectorFactory.sharedHttpClient,
) {
    /** @return geladene Liste; null, wenn keine Übersicht eingeschaltet ist. */
    suspend fun refresh(): OverviewList? {
        val connector = OverviewStore.active(repo.observeConnectors().first()) ?: return null
        val list = OverviewClient(http, OverviewStore.config(connector)).list()
        store.put(list)
        apply(list)
        return list
    }

    /** Projekte aus der Liste anlegen oder nachführen; nur Geändertes wird gespeichert. */
    suspend fun apply(list: OverviewList) {
        val clients = repo.observeClients().first().toMutableList()
        val projects = repo.observeProjects().first().map { it.project }
        val known = projects.mapNotNull { p -> overviewNumber(p.externalRef)?.let { it to p } }.toMap()

        suspend fun clientId(name: String?): String? {
            val wanted = name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            clients.firstOrNull { it.name.equals(wanted, ignoreCase = true) }?.let { return it.id }
            // Feste ID aus dem Namen, damit mehrere Geräte denselben Kunden anlegen.
            val client = ClientEntity(UUID.nameUUIDFromBytes("overview:${wanted.lowercase()}".toByteArray()).toString(), wanted)
            repo.saveClient(client)
            clients += client
            return client.id
        }

        list.projects.forEachIndexed { i, remote ->
            val local = known[remote.number]
            val next = (local ?: ProjectEntity(
                id = "overview-${remote.number}", name = remote.name, billable = true,
                color = COLORS[(projects.size + i) % COLORS.size],
            )).copy(
                name = remote.name,
                clientId = clientId(remote.client),
                archived = !remote.active,
                externalRef = OVERVIEW_REF + remote.number,
                isPrivate = false,
            )
            if (next != local) repo.saveProject(next)
        }
        // Nicht mehr in der Liste: nicht mehr wählbar, alte Einträge bleiben.
        val listed = list.projects.map { it.number }.toSet()
        known.filterKeys { it !in listed }.values.filter { !it.archived }.forEach { repo.saveProject(it.copy(archived = true)) }
        repo.applyRemoteDaysOff(list.daysOff)
    }

    private companion object {
        val COLORS = longArrayOf(0xFF1F5F8B, 0xFF2E8A00, 0xFF8E44AD, 0xFFB7791F, 0xFF00838F, 0xFFAD1457)
    }
}

class OverviewRefreshWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        (applicationContext as TikrApp).container.overviewSync.refresh()
        Result.success()
    } catch (e: OverviewException) {
        if (e.temporary) Result.retry() else Result.success()
    }
}

object OverviewRefreshScheduler {
    private const val PERIODIC = "overview-projects"

    fun update(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC)
            return
        }
        wm.enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<OverviewRefreshWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build(),
        )
    }
}
