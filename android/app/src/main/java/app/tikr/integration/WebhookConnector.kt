package app.tikr.integration

import app.tikr.R
import app.tikr.i18n.tr
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Headers.Companion.toHeaders
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

class WebhookConnector(
    private val config: WebhookConfig,
    private val baseClient: OkHttpClient,
    private val clock: () -> Long = System::currentTimeMillis,
) : Connector {

    /** Baut die HTTP-Anfrage; separat, damit sie sich testen lässt. */
    fun buildRequest(event: EventDto): Request {
        val isJson = config.contentType.contains("json", ignoreCase = true)
        val url = Template.render(config.url.trim(), event, Template.Escape.URL)
        val method = config.method.uppercase()
        val hasBody = method !in setOf("GET", "DELETE", "HEAD")

        val body: String = when {
            !hasBody -> ""
            config.bodyTemplate.isBlank() -> PayloadJson.encodeToString(EventDto.serializer(), event)
            else -> Template.render(
                config.bodyTemplate,
                event,
                if (isJson) Template.Escape.JSON else Template.Escape.URL,
            )
        }

        val headers = buildMap {
            put("User-Agent", "tikr/${event.appVersion}")
            put("X-ZE-Event", event.event)
            put("X-ZE-Event-Id", event.eventId)
            put("Idempotency-Key", event.eventId)
            if (config.bearerToken.isNotBlank()) put("Authorization", "Bearer ${config.bearerToken.trim()}")
            if (config.hmacSecret.isNotBlank()) {
                val ts = (clock() / 1000).toString()
                put("X-ZE-Timestamp", ts)
                put("X-ZE-Signature", "sha256=" + hmacSha256(config.hmacSecret, "$ts.$body"))
            }
            config.headers.forEach { (k, v) ->
                if (k.isNotBlank()) put(k.trim(), Template.render(v, event, Template.Escape.NONE))
            }
        }

        val builder = Request.Builder().url(url).headers(headers.toHeaders())
        if (hasBody) {
            builder.method(method, body.toRequestBody(config.contentType.toMediaTypeOrNull()))
        } else {
            builder.method(method, null)
        }
        return builder.build()
    }

    override suspend fun deliver(event: EventDto): DeliveryResult = withContext(Dispatchers.IO) {
        val request = try {
            buildRequest(event)
        } catch (e: IllegalArgumentException) {
            return@withContext DeliveryResult.Fatal(tr(R.string.conn_error_invalid_config, e.message.orEmpty()))
        }
        val client = if (config.timeoutSeconds > 0) {
            baseClient.newBuilder().callTimeout(config.timeoutSeconds.toLong(), TimeUnit.SECONDS).build()
        } else {
            baseClient
        }
        try {
            client.newCall(request).execute().use { response ->
                val code = response.code
                when {
                    lostByRedirect(request, response) ->
                        DeliveryResult.Fatal(tr(R.string.conn_error_redirect, response.request.url.newBuilder().query(null).build().toString()))
                    response.isSuccessful -> DeliveryResult.Success
                    code == 408 || code == 425 || code == 429 || code >= 500 ->
                        DeliveryResult.retry(code, "HTTP $code ${snippet(response.body.string())}")
                    else -> DeliveryResult.Fatal("HTTP $code ${snippet(response.body.string())}")
                }
            }
        } catch (e: IOException) {
            DeliveryResult.Retry(e.message ?: e.javaClass.simpleName)
        }
    }

    /**
     * Bei 301/302 wird aus dem Senden ein leerer Abruf, die Zeiten kommen also nicht an. 303 heißt dagegen
     * „verarbeitet, Antwort steht dort“; Google Apps Script antwortet in diesem Fall mit 302.
     */
    private fun lostByRedirect(sent: Request, response: Response): Boolean {
        if (response.request.method == sent.method || sent.url.host == "script.google.com") return false
        return generateSequence(response.priorResponse) { it.priorResponse }.any { it.code == 301 || it.code == 302 }
    }

    private fun snippet(text: String?) = text?.take(200)?.replace('\n', ' ') ?: ""

    companion object {
        fun hmacSha256(secret: String, data: String): String {
            val mac = Mac.getInstance("HmacSHA256")
            mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
            return mac.doFinal(data.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
        }
    }
}
