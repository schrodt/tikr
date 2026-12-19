package app.zeiterfassung.integration

import kotlinx.serialization.Serializable

enum class ConnectorType(val label: String, val description: String, val userCreatable: Boolean = true) {
    WEBHOOK(
        "Webhook / REST",
        "Sendet jedes Ereignis per HTTP an eine URL, z. B. an den eigenen Server, n8n, Make oder eine Tool-API.",
    ),
    BROADCAST(
        "Android-Broadcast",
        "Sendet ein Intent an andere Apps auf dem Gerät, z. B. Tasker oder Automate.",
    ),
    TMETRIC(
        "TMetric",
        "Überträgt abgeschlossene Einträge in dein TMetric-Konto; Änderungen und Löschungen werden nachgezogen.",
    ),
    NEXTCLOUD_CALENDAR(
        "Nextcloud-Kalender",
        "Schreibt jeden abgeschlossenen Eintrag als Termin in einen Nextcloud-Kalender (CalDAV).",
        userCreatable = false,
    ),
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
        const val DEFAULT_ACTION = "app.zeiterfassung.EVENT"
    }
}

sealed interface DeliveryResult {
    data object Success : DeliveryResult
    /** Vorübergehender Fehler, später erneut versuchen. */
    data class Retry(val message: String) : DeliveryResult
    /** Dauerhafter Fehler (z. B. 400/401/404), nicht automatisch wiederholen. */
    data class Fatal(val message: String) : DeliveryResult
}

interface Connector {
    suspend fun deliver(event: EventDto): DeliveryResult
}
