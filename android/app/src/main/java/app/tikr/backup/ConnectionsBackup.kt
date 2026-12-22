package app.tikr.backup

import androidx.room.withTransaction
import app.tikr.calendars.CalDavAccount
import app.tikr.calendars.CalendarSourcesStore
import app.tikr.data.SettingsStore
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.BroadcastConfig
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.integration.UrlSafety
import app.tikr.integration.WebhookConfig
import app.tikr.nextcloud.CalendarConnector
import app.tikr.nextcloud.NextcloudClient
import app.tikr.nextcloud.NextcloudSettings
import app.tikr.nextcloud.NextcloudStore
import app.tikr.overview.OverviewStore
import app.tikr.tmetric.TMetricConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

/**
 * Verbindungen samt Zugangsdaten (#78). Steht nur verschlüsselt in der Datei ([SecureBlock]), nie im Klartext.
 * Gerätekalender fehlen, weil ihre Nummern nur auf dem jeweiligen Handy gelten.
 */
@Serializable
data class BackupConnections(
    val connectors: List<BackupConnector> = emptyList(),
    val nextcloud: NextcloudSettings? = null,
    val caldav: List<CalDavAccount> = emptyList(),
    val commandToken: String = "",
)

@Serializable
data class BackupConnector(
    val id: String,
    val name: String,
    val type: String,
    val enabled: Boolean = true,
    val config: String,
    val eventFilter: String = "",
    val createdAt: Long = 0,
    val projectRules: String? = null,
)

/** Eine Verbindung in der Auswahl vor dem Wiederherstellen. */
data class RestoreItem(
    val key: String,
    val kind: Kind,
    val name: String,
    /** Wohin gesendet wird: nur Rechnername bzw. Aktion, weil Webhook-Adressen selbst geheim sein können. */
    val target: String,
    /** Gibt es auf diesem Gerät schon; bleibt unverändert. */
    val exists: Boolean,
) {
    enum class Kind { CONNECTOR, NEXTCLOUD, CALDAV, COMMAND_TOKEN }
}

class ConnectionsBackup(
    private val db: AppDatabase,
    private val settings: SettingsStore,
    private val nextcloud: NextcloudStore,
    private val calendars: CalendarSourcesStore,
    /** Verknüpfungen aus dem Datenteil des Backups zuordnen ([BackupService.attachPending]). */
    private val attachPending: suspend (ConnectorEntity) -> Unit,
) {
    private val integration get() = db.integrationDao()

    suspend fun collect(): BackupConnections {
        val nc = nextcloud.current.takeIf { it.connected }?.let(::withoutStatus)
        return BackupConnections(
            connectors = integration.observeConnectors().first()
                .filter { it.type != ConnectorType.NEXTCLOUD_CALENDAR.name || nc != null }
                .map { BackupConnector(it.id, it.name, it.type, it.enabled, it.configJson, it.eventFilter, it.createdAt, it.projectRules) },
            nextcloud = nc,
            caldav = calendars.current.caldav,
            commandToken = settings.current.commandToken,
        )
    }

    /** Ob es überhaupt etwas zu sichern gibt; sonst zeigt die Oberfläche den Haken nicht. */
    suspend fun any(): Boolean = collect() != BackupConnections()

    suspend fun encrypt(password: String): SecureBlock {
        val text = PayloadJson.encodeToString(BackupConnections.serializer(), collect())
        return withContext(Dispatchers.Default) { BackupCrypto.encrypt(text, password) }
    }

    /** Entschlüsselte Verbindungen oder null bei falschem Passwort bzw. veränderter Datei. */
    suspend fun unlock(block: SecureBlock, password: String): BackupConnections? = withContext(Dispatchers.Default) {
        val text = (BackupCrypto.decrypt(block, password) as? Unlocked.Ok)?.text ?: return@withContext null
        runCatching { PayloadJson.decodeFromString(BackupConnections.serializer(), text) }.getOrNull()
    }

    /** Was sich wiederherstellen lässt, mit Zieladresse und ob es hier schon vorhanden ist. */
    suspend fun items(c: BackupConnections): List<RestoreItem> {
        val local = integration.observeConnectors().first()
        val connectors = restorable(c).map { b ->
            RestoreItem(connectorKey(b.id), RestoreItem.Kind.CONNECTOR, b.name, target(b.type, b.config), exists(b, local))
        }
        val nc = c.nextcloud?.account?.let {
            RestoreItem(NEXTCLOUD, RestoreItem.Kind.NEXTCLOUD, "Nextcloud", "${it.loginName} · ${origin(it.server)}", nextcloud.current.connected)
        }
        val dav = c.caldav.map {
            RestoreItem(caldavKey(it.id), RestoreItem.Kind.CALDAV, it.name, "${it.user} · ${origin(it.server)}", exists(it))
        }
        val token = if (c.commandToken.isEmpty()) null
        else RestoreItem(COMMAND_TOKEN, RestoreItem.Kind.COMMAND_TOKEN, "", "", settings.current.commandToken.isNotEmpty())
        return listOfNotNull(nc) + connectors + dav + listOfNotNull(token)
    }

    /**
     * Stellt die Verbindungen mit den Schlüsseln [keys] wieder her. Vorhandene bleiben unverändert.
     * Erst nach [BackupService.import] aufrufen, damit die TMetric-Verknüpfungen schon bereitliegen.
     * @return Anzahl der wiederhergestellten Verbindungen.
     */
    suspend fun restore(c: BackupConnections, keys: Set<String>): Int {
        var count = 0
        // Vor den Verbindungen: Der Abruf aus der Nextcloud startet dann schon mit dem richtigen Konto.
        if (NEXTCLOUD in keys && c.nextcloud?.connected == true && !nextcloud.current.connected) {
            nextcloud.update { withoutStatus(c.nextcloud) }
            c.connectors.firstOrNull { it.type == ConnectorType.NEXTCLOUD_CALENDAR.name && it.id == CalendarConnector.ID }
                ?.takeIf { c.nextcloud.calendarHref != null }
                ?.let { integration.upsertConnector(entity(it)) }
            count++
        }
        for (b in restorable(c).filter { connectorKey(it.id) in keys }) {
            // Verbindung und Verknüpfungen in einem Schritt, sonst könnte ein Abruf dazwischen Einträge doppelt anlegen.
            db.withTransaction {
                if (!exists(b, integration.observeConnectors().first())) {
                    val e = entity(b)
                    integration.upsertConnector(e)
                    attachPending(e)
                    count++
                }
            }
        }
        for (a in c.caldav.filter { caldavKey(it.id) in keys && !exists(it) }) {
            calendars.update { it.copy(caldav = it.caldav + a) }
            count++
        }
        if (COMMAND_TOKEN in keys && c.commandToken.isNotEmpty() && settings.current.commandToken.isEmpty()) {
            settings.update { it.copy(commandToken = c.commandToken) }
            count++
        }
        return count
    }

    /** Ohne den Nextcloud-Kalender (gehört zum Konto), ohne unbekannte Arten und je Einzel-Art nur die aktive. */
    private fun restorable(c: BackupConnections): List<BackupConnector> {
        val known = c.connectors.filter { b ->
            b.type != ConnectorType.NEXTCLOUD_CALENDAR.name && ConnectorType.entries.any { it.name == b.type }
        }
        val (single, many) = known.partition { it.type in SINGLE }
        return single.sortedWith(compareBy({ !it.enabled }, { it.createdAt }, { it.id })).distinctBy { it.type } + many
    }

    private fun exists(b: BackupConnector, local: List<ConnectorEntity>) = local.any {
        it.id == b.id || (it.type == b.type && (b.type in SINGLE || identity(it.type, it.configJson) == identity(b.type, b.config)))
    }

    private fun exists(a: CalDavAccount) = calendars.current.caldav.any {
        it.id == a.id || (it.user == a.user && it.server.trimEnd('/').equals(a.server.trimEnd('/'), ignoreCase = true))
    }

    private fun entity(b: BackupConnector) =
        ConnectorEntity(b.id, b.name, b.type, b.enabled, b.config, b.eventFilter, b.createdAt, b.projectRules)

    private fun identity(type: String, config: String): String = when (type) {
        ConnectorType.WEBHOOK.name -> webhook(config).url.trim().trimEnd('/')
        ConnectorType.BROADCAST.name -> broadcast(config).let { it.action + "|" + it.targetPackage }
        else -> config
    }

    private fun target(type: String, config: String): String = when (type) {
        ConnectorType.WEBHOOK.name -> origin(webhook(config).url)
        ConnectorType.BROADCAST.name -> broadcast(config).let { listOf(it.action, it.targetPackage).filter(String::isNotEmpty).joinToString(" · ") }
        ConnectorType.TMETRIC.name ->
            runCatching { PayloadJson.decodeFromString(TMetricConfig.serializer(), config).accountName }.getOrDefault("")
        ConnectorType.PROJECT_OVERVIEW.name ->
            origin(OverviewStore.config(ConnectorEntity(id = "", name = "", type = type, configJson = config, createdAt = 0)).url)
        else -> ""
    }

    private fun webhook(config: String) =
        runCatching { PayloadJson.decodeFromString(WebhookConfig.serializer(), config) }.getOrDefault(WebhookConfig())

    private fun broadcast(config: String) =
        runCatching { PayloadJson.decodeFromString(BroadcastConfig.serializer(), config) }.getOrDefault(BroadcastConfig())

    private fun origin(url: String): String {
        val host = UrlSafety.host(url) ?: runCatching { UrlSafety.host(NextcloudClient.normalizeServer(url)) }.getOrNull()
        return if (host == null) "?" else if (UrlSafety.isCleartext(url)) "http://$host" else host
    }

    private fun withoutStatus(s: NextcloudSettings) = s.copy(
        lastRunAt = 0, lastMessage = "", lastFailed = false, importLastRunAt = 0, importMessage = "", importFailed = false,
    )

    companion object {
        const val NEXTCLOUD = "nextcloud"
        const val COMMAND_TOKEN = "command-token"
        fun connectorKey(id: String) = "connector:$id"
        fun caldavKey(id: String) = "caldav:$id"

        /** Arten, die es nur einmal gibt. */
        private val SINGLE = setOf(ConnectorType.TMETRIC.name, ConnectorType.PROJECT_OVERVIEW.name)
    }
}
