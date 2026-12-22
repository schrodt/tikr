package app.tikr.data

import android.content.Context
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.IntegrationDao
import app.tikr.integration.PayloadJson
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject

/**
 * Zugangsdaten der Verbindungen. Sie liegen getrennt von der Datenbank, damit sie nicht ins Android-Backup
 * gelangen (siehe `backup_rules.xml`), die Zeiten aber schon.
 */
class ConnectorSecrets(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Verbindung mit eingesetzten Zugangsdaten. */
    fun merge(c: ConnectorEntity): ConnectorEntity {
        val secrets = prefs.getString(c.id, null)?.let(::parse) ?: return c
        val config = parse(c.configJson) ?: return c
        // Stehen noch welche in der Datenbank (vor dem Auslagern), gelten diese.
        return c.copy(configJson = JsonObject(secrets + config).toString())
    }

    /** Merkt sich die Zugangsdaten und liefert die Verbindung ohne sie, so wie sie in die Datenbank kommt. */
    fun split(c: ConnectorEntity): ConnectorEntity {
        val config = parse(c.configJson) ?: return c
        val secrets = config.filterKeys { it in KEYS }
        // Vor der Datenbank und sofort schreiben: Sonst wären sie bei einem Absturz dazwischen verloren.
        prefs.edit().apply { if (secrets.isEmpty()) remove(c.id) else putString(c.id, JsonObject(secrets).toString()) }.commit()
        return if (secrets.isEmpty()) c else c.copy(configJson = JsonObject(config - KEYS).toString())
    }

    fun remove(id: String) = prefs.edit().remove(id).apply()

    fun containsSecrets(c: ConnectorEntity) = parse(c.configJson)?.keys.orEmpty().any { it in KEYS }

    private fun parse(json: String) = runCatching { PayloadJson.parseToJsonElement(json) as? JsonObject }.getOrNull()

    companion object {
        const val PREFS = "connector_secrets"

        /** Felder aus TMetricConfig, OverviewConfig und WebhookConfig. */
        val KEYS = setOf("token", "bearerToken", "hmacSecret", "headers")
    }
}

/** Setzt beim Lesen die Zugangsdaten ein und nimmt sie beim Schreiben heraus; sonst wie [dao]. */
class SecretIntegrationDao(private val dao: IntegrationDao, private val secrets: ConnectorSecrets) : IntegrationDao by dao {
    override fun observeConnectors(): Flow<List<ConnectorEntity>> = dao.observeConnectors().map { it.map(secrets::merge) }
    override suspend fun getEnabledConnectors() = dao.getEnabledConnectors().map(secrets::merge)
    override suspend fun getConnector(id: String) = dao.getConnector(id)?.let(secrets::merge)
    override suspend fun connectorsOfType(type: String) = dao.connectorsOfType(type).map(secrets::merge)
    override suspend fun upsertConnector(connector: ConnectorEntity) = dao.upsertConnector(secrets.split(connector))
    override suspend fun deleteConnector(connector: ConnectorEntity) {
        dao.deleteConnector(connector)
        secrets.remove(connector.id)
    }
}
