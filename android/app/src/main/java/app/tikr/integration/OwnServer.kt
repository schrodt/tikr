package app.tikr.integration

import app.tikr.data.db.ConnectorEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

/**
 * Der eigene tikr-Server ist technisch ein Webhook, dessen Adresse auf [EVENTS_PATH] endet.
 * So werden vorhandene Webhooks ohne Umstellung als Server erkannt, und es können beliebig viele sein.
 */
object OwnServer {
    const val EVENTS_PATH = "/api/v1/events"

    fun isOwnServer(c: ConnectorEntity): Boolean =
        c.type == ConnectorType.WEBHOOK.name && config(c)?.url?.let(::isEventsUrl) == true

    fun isEventsUrl(url: String) = url.trim().trimEnd('/').endsWith(EVENTS_PATH)

    fun config(c: ConnectorEntity): WebhookConfig? =
        runCatching { PayloadJson.decodeFromString(WebhookConfig.serializer(), c.configJson) }.getOrNull()

    /** Grundadresse ohne Pfad und ohne abschließenden Schrägstrich; ohne Schema wird https angenommen. */
    fun normalizeBase(input: String): String {
        var s = input.trim().trimEnd('/')
        if (s.isEmpty()) return s
        s = s.removeSuffix(EVENTS_PATH).trimEnd('/')
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "https://$s"
        return s
    }

    fun baseOf(eventsUrl: String) = normalizeBase(eventsUrl)

    fun eventsUrl(base: String) = normalizeBase(base) + EVENTS_PATH

    /** Für die Anzeige: Adresse ohne Schema. */
    fun display(base: String) = base.removePrefix("https://").removePrefix("http://")

    fun isValidBase(input: String): Boolean {
        val b = normalizeBase(input)
        return b.length > "https://".length && !b.substringAfter("://").contains(' ')
    }

    sealed interface Check {
        data class Ok(val version: String) : Check
        data class TokenRejected(val version: String) : Check
        data object NotTikr : Check
        data class Unreachable(val message: String) : Check
    }

    /**
     * Prüft zuerst `/health` (ohne Anmeldung), dann das Token mit einer reinen Leseanfrage.
     * Dabei wird auf dem Server nichts gespeichert.
     */
    suspend fun check(http: OkHttpClient, base: String, token: String): Check = withContext(Dispatchers.IO) {
        val root = normalizeBase(base)
        val version = try {
            http.newCall(Request.Builder().url("$root/health").get().build()).execute().use { r ->
                if (!r.isSuccessful) return@withContext Check.NotTikr
                val json = runCatching { JSONObject(r.body?.string().orEmpty()) }.getOrNull()
                    ?: return@withContext Check.NotTikr
                if (json.optString("status") != "ok") return@withContext Check.NotTikr
                json.optString("version").ifEmpty { "?" }
            }
        } catch (e: IOException) {
            return@withContext Check.Unreachable(e.message ?: e.javaClass.simpleName)
        } catch (e: IllegalArgumentException) {
            return@withContext Check.Unreachable(e.message ?: "URL")
        }
        val request = Request.Builder().url("$root$EVENTS_PATH?limit=1").get()
            .apply { if (token.isNotBlank()) header("Authorization", "Bearer ${token.trim()}") }
            .build()
        try {
            http.newCall(request).execute().use { r ->
                when {
                    r.isSuccessful -> Check.Ok(version)
                    r.code == 401 || r.code == 403 -> Check.TokenRejected(version)
                    else -> Check.Unreachable("HTTP ${r.code}")
                }
            }
        } catch (e: IOException) {
            Check.Unreachable(e.message ?: e.javaClass.simpleName)
        }
    }
}
