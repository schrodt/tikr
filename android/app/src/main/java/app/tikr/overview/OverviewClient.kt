package app.tikr.overview

import app.tikr.R
import app.tikr.i18n.tr
import app.tikr.integration.Connector
import app.tikr.integration.DeliveryResult
import app.tikr.integration.EventDto
import app.tikr.integration.EventType
import app.tikr.integration.PayloadJson
import app.tikr.integration.UrlSafety
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class OverviewException(message: String, val temporary: Boolean, val code: Int = 0) : Exception(message)

/** Abruf der Projektliste und Übertragung der Zeiten, nur mit Zugangsschlüssel und über HTTPS. */
class OverviewClient(http: OkHttpClient, private val config: OverviewConfig) {
    /** Weiterleitungen nie folgen: Zeiten gingen verloren oder unverschlüsselt an eine andere Adresse. */
    private val http = http.newBuilder().followRedirects(false).followSslRedirects(false).build()

    private fun request(path: String): Request.Builder {
        val base = config.url.trim().trimEnd('/')
        if (!allowed(base)) throw OverviewException(tr(R.string.overview_error_https), temporary = false)
        return try {
            Request.Builder().url("$base/$path").header("Authorization", "Bearer ${config.token.trim()}")
        } catch (e: IllegalArgumentException) {
            throw OverviewException(tr(R.string.conn_error_invalid_config, e.message.orEmpty()), temporary = false)
        }
    }

    private fun execute(request: Request): String = try {
        http.newCall(request).execute().use { response ->
            val body = response.body.string()
            if (!response.isSuccessful) {
                val code = response.code
                if (code in 300..399) {
                    val target = response.header("Location")?.let { request.url.resolve(it) }?.newBuilder()?.query(null)?.build()
                    throw OverviewException(tr(R.string.conn_error_redirect, target?.toString() ?: "HTTP $code"), temporary = false, code)
                }
                throw OverviewException(
                    "HTTP $code ${body.take(200).replace('\n', ' ')}",
                    temporary = code == 408 || code == 425 || code == 429 || code >= 500,
                    code = code,
                )
            }
            body
        }
    } catch (e: IOException) {
        throw OverviewException(e.message ?: e.javaClass.simpleName, temporary = true)
    }

    suspend fun list(): OverviewList = withContext(Dispatchers.IO) {
        val body = execute(request("projects").build())
        try {
            PayloadJson.decodeFromString(OverviewList.serializer(), body)
        } catch (e: IllegalArgumentException) {
            throw OverviewException(tr(R.string.overview_error_format), temporary = false)
        }
    }

    suspend fun send(event: JsonObject, eventId: String) = withContext(Dispatchers.IO) {
        val body = PayloadJson.encodeToString(JsonObject.serializer(), event)
        execute(
            request("events").header("Idempotency-Key", eventId)
                .post(body.toRequestBody("application/json".toMediaType())).build(),
        )
        Unit
    }

    companion object {
        /** HTTPS; Klartext nur zum eigenen Gerät (Tests). */
        fun allowed(url: String): Boolean {
            val u = url.trim()
            if (u.startsWith("https://", ignoreCase = true)) return true
            return u.startsWith("http://", ignoreCase = true) && UrlSafety.host(u) in setOf("localhost", "127.0.0.1")
        }
    }
}

/** Schickt Einträge im Format der Projektübersicht; laufende Timer und Pausen gehen nicht dorthin. */
class OverviewConnector(private val config: OverviewConfig, private val client: OverviewClient) : Connector {

    override suspend fun deliver(event: EventDto): DeliveryResult {
        val entry = event.entry
        val deleted = event.event == EventType.ENTRY_DELETED.wire
        if (event.event == EventType.TEST.wire) return attempt { client.list(); Unit }
        if (entry == null || (!deleted && entry.end == null)) return DeliveryResult.Success
        // Ohne Person wird nichts gesendet; der Eintrag wartet, bis sie eingetragen ist (#58).
        if (config.person.isBlank()) return DeliveryResult.Retry(tr(R.string.overview_error_person))
        return attempt { client.send(body(event, deleted), event.eventId) }
    }

    fun body(event: EventDto, deleted: Boolean = event.event == EventType.ENTRY_DELETED.wire): JsonObject {
        val entry = requireNotNull(event.entry)
        val name = when {
            deleted -> EventType.ENTRY_DELETED.wire
            event.event == EventType.ENTRY_CREATED.wire || event.event == EventType.TIMER_STOPPED.wire ->
                EventType.ENTRY_CREATED.wire
            else -> EventType.ENTRY_UPDATED.wire
        }
        return buildJsonObject {
            put("event", name)
            put("id", entry.id)
            put("person", config.person.trim())
            if (!deleted) {
                put("project", JsonPrimitive(overviewNumber(entry.project?.externalRef)))
                put("line", JsonPrimitive(entry.orderLine))
                put("type", JsonPrimitive(entry.timeType))
                put("start", entry.start)
                put("end", entry.end)
                put("breakSeconds", entry.breakSeconds)
                put("note", entry.note)
            }
            put("updatedAt", if (deleted) Instant.parse(event.occurredAt.toUtc()).toString() else entry.updatedAt)
        }
    }

    private fun String.toUtc() = java.time.OffsetDateTime.parse(this).toInstant().toString()

    private inline fun attempt(block: () -> Unit): DeliveryResult = try {
        block()
        DeliveryResult.Success
    } catch (e: OverviewException) {
        if (e.temporary) DeliveryResult.retry(e.code, e.message.orEmpty()) else DeliveryResult.Fatal(e.message.orEmpty())
    }
}
