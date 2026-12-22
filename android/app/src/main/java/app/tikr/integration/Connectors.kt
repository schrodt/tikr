package app.tikr.integration

import android.content.Context
import android.content.Intent
import app.tikr.data.db.ConnectorEntity
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

object ConnectorFactory {
    val sharedHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun create(context: Context, entity: ConnectorEntity): Connector? =
        when (runCatching { ConnectorType.valueOf(entity.type) }.getOrNull()) {
            ConnectorType.WEBHOOK -> WebhookConnector(
                PayloadJson.decodeFromString(WebhookConfig.serializer(), entity.configJson),
                sharedHttpClient,
            )
            ConnectorType.BROADCAST -> BroadcastConnector(
                context.applicationContext,
                PayloadJson.decodeFromString(BroadcastConfig.serializer(), entity.configJson),
            )
            ConnectorType.TMETRIC -> app.tikr.tmetric.TMetricConnector(
                connectorId = entity.id,
                config = PayloadJson.decodeFromString(app.tikr.tmetric.TMetricConfig.serializer(), entity.configJson),
                http = sharedHttpClient,
                links = (context.applicationContext as app.tikr.TikrApp).container.database.integrationDao(),
                health = (context.applicationContext as? app.tikr.TikrApp)?.container?.healthFlags,
                projectCache = object : app.tikr.tmetric.TMetricConnector.ProjectCacheAccess {
                    val appContext = context.applicationContext
                    override fun stale(accountId: Long) = app.tikr.tmetric.TMetricProjectCache.stale(appContext, accountId)
                    override fun put(accountId: Long, projects: List<app.tikr.tmetric.TMetricProject>) =
                        app.tikr.tmetric.TMetricProjectCache.put(appContext, accountId, projects)
                },
            )
            ConnectorType.NEXTCLOUD_CALENDAR -> app.tikr.nextcloud.CalendarConnector(
                PayloadJson.decodeFromString(app.tikr.nextcloud.CalendarConfig.serializer(), entity.configJson),
                account = { (context.applicationContext as? app.tikr.TikrApp)?.container?.nextcloudStore?.current?.account },
                http = sharedHttpClient,
            )
            ConnectorType.PROJECT_OVERVIEW -> app.tikr.overview.OverviewStore.config(entity).let {
                app.tikr.overview.OverviewConnector(it, app.tikr.overview.OverviewClient(sharedHttpClient, it))
            }
            null -> null
        }

    fun accepts(entity: ConnectorEntity, eventType: String): Boolean {
        if (eventType == EventType.TEST.wire) return true
        // TMetric braucht alle Ereignisse (laufender Timer, Pausen); eine alte Auswahl wird ignoriert.
        if (entity.type == ConnectorType.TMETRIC.name) return true
        // Die Projektübersicht kennt nur abgeschlossene Einträge.
        if (entity.type == ConnectorType.PROJECT_OVERVIEW.name) {
            return eventType !in setOf(EventType.TIMER_STARTED.wire, EventType.PAUSE_STARTED.wire, EventType.PAUSE_ENDED.wire)
        }
        val filter = entity.eventFilter.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        return filter.isEmpty() || eventType in filter
    }
}

class BroadcastConnector(
    private val context: Context,
    private val config: BroadcastConfig,
) : Connector {
    override suspend fun deliver(event: EventDto): DeliveryResult {
        val entry = event.entry
        val intent = Intent(config.action.ifBlank { BroadcastConfig.DEFAULT_ACTION }).apply {
            if (config.targetPackage.isNotBlank()) setPackage(config.targetPackage.trim())
            addFlags(Intent.FLAG_INCLUDE_STOPPED_PACKAGES)
            putExtra("event", event.event)
            putExtra("event_id", event.eventId)
            putExtra("payload", PayloadJson.encodeToString(EventDto.serializer(), event))
            if (entry != null) {
                putExtra("entry_id", entry.id)
                putExtra("start", entry.start)
                putExtra("end", entry.end)
                putExtra("running", entry.running)
                putExtra("duration_seconds", entry.durationSeconds ?: -1L)
                putExtra("duration_minutes", entry.durationSeconds?.let { (it + 30) / 60 } ?: -1L)
                putExtra("project", entry.project?.name ?: "")
                putExtra("project_id", entry.project?.id ?: "")
                putExtra("client", entry.project?.client?.name ?: "")
                putExtra("note", entry.note)
                putExtra("tags", entry.tags.joinToString(","))
            }
        }
        return try {
            context.sendBroadcast(intent)
            DeliveryResult.Success
        } catch (e: SecurityException) {
            DeliveryResult.Fatal(e.message ?: "SecurityException")
        }
    }
}
