package app.tikr.integration

import androidx.annotation.StringRes
import app.tikr.R
import app.tikr.i18n.tr
import kotlinx.serialization.Serializable

enum class ConnectorType(
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int,
    val userCreatable: Boolean = true,
) {
    WEBHOOK(R.string.conn_type_webhook, R.string.conn_type_webhook_desc),
    BROADCAST(R.string.conn_type_broadcast, R.string.conn_type_broadcast_desc),
    TMETRIC(R.string.conn_type_tmetric, R.string.conn_type_tmetric_desc),
    NEXTCLOUD_CALENDAR(R.string.conn_type_nextcloud, R.string.conn_type_nextcloud_desc, userCreatable = false),
    PROJECT_OVERVIEW(R.string.conn_type_overview, R.string.conn_type_overview_desc),
    ;

    /** Name in der App-Sprache. */
    val label: String get() = tr(labelRes)

    /** Beschreibung in der App-Sprache. */
    val description: String get() = tr(descriptionRes)
}

@Serializable
data class WebhookConfig(
    val url: String = "",
    val method: String = "POST",
    val contentType: String = "application/json",
    val headers: Map<String, String> = emptyMap(),
    val bearerToken: String = "",
    val hmacSecret: String = "",
    /** Leer = komplettes Ereignis als JSON. Sonst Vorlage mit Platzhaltern, siehe [Template]. */
    val bodyTemplate: String = "",
    val timeoutSeconds: Int = 20,
)

@Serializable
data class BroadcastConfig(
    val action: String = DEFAULT_ACTION,
    /** Optional: nur an dieses Paket senden (z. B. net.dinglisch.android.taskerm). */
    val targetPackage: String = "",
) {
    companion object {
        const val DEFAULT_ACTION = "app.tikr.EVENT"
    }
}

sealed interface DeliveryResult {
    data object Success : DeliveryResult
    /**
     * Vorübergehender Fehler, später erneut versuchen.
     * @param giveUp nach vielen Versuchen aufgeben: Der Empfänger ist erreichbar, scheitert aber an diesem Ereignis.
     */
    data class Retry(val message: String, val giveUp: Boolean = false) : DeliveryResult
    /** Dauerhafter Fehler (z. B. 400/401/404), nicht automatisch wiederholen. */
    data class Fatal(val message: String) : DeliveryResult

    companion object {
        /** Vorübergehender HTTP-Fehler [code] (0 = kein Netz). 502–504 heißt: Server gerade nicht da, also weiter warten. */
        fun retry(code: Int, message: String) = Retry(message, giveUp = code >= 500 && code !in 502..504)
    }
}

interface Connector {
    suspend fun deliver(event: EventDto): DeliveryResult
}
