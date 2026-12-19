package app.zeiterfassung.integration

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlin.math.roundToLong

/**
 * Einfache Vorlagen für eigene Anfragen an beliebige Dienste.
 *
 * Platzhalter: `{{pfad}}`, z. B. `{{event}}`, `{{entry.note}}`, `{{entry.project.name}}`,
 * `{{entry.tags}}` (kommagetrennt) sowie die abgeleiteten Felder `{{entry.duration_minutes}}`,
 * `{{entry.duration_hours}}` (Dezimalpunkt), `{{entry.start_date}}`, `{{entry.start_time}}`,
 * `{{entry.end_time}}`, `{{entry.start_epoch}}`. `{{payload}}` fügt das komplette Ereignis als JSON ein.
 *
 * Unbekannte Platzhalter werden leer ersetzt. Bei JSON-Vorlagen werden Werte so maskiert,
 * dass sie innerhalb von Anführungszeichen stehen dürfen: `"note": "{{entry.note}}"`.
 * Mit dem Präfix `json:` wird ein Wert als JSON-Literal eingesetzt (Zahl, true/false, null,
 * Zeichenkette mit Anführungszeichen), z. B. `"minutes": {{json:entry.duration_minutes}}`.
 */
object Template {
    private val placeholder = Regex("""\{\{\s*([a-zA-Z0-9_.:]+)\s*\}\}""")

    enum class Escape { NONE, JSON, URL }

    fun render(template: String, event: EventDto, escape: Escape): String {
        val values = flatten(event)
        val fullJson = PayloadJson.encodeToString(EventDto.serializer(), event)
        return placeholder.replace(template) { match ->
            val key = match.groupValues[1]
            when {
                key == "payload" -> fullJson
                key.startsWith("json:") -> jsonLiteral(values[key.removePrefix("json:")])
                else -> {
                    val raw = values[key]?.let { textOf(it) } ?: ""
                    when (escape) {
                        Escape.NONE -> raw
                        Escape.JSON -> escapeJson(raw)
                        Escape.URL -> java.net.URLEncoder.encode(raw, "UTF-8")
                    }
                }
            }
        }
    }

    /** Alle Felder des Ereignisses als Pfad → Wert, plus abgeleitete Komfortfelder. */
    fun flatten(event: EventDto): Map<String, JsonElement> {
        val root = PayloadJson.encodeToJsonElement(EventDto.serializer(), event)
        val out = linkedMapOf<String, JsonElement>()
        fun walk(prefix: String, el: JsonElement) {
            when (el) {
                is JsonObject -> el.forEach { (k, v) -> walk(if (prefix.isEmpty()) k else "$prefix.$k", v) }
                else -> out[prefix] = el
            }
        }
        walk("", root)
        event.entry?.let { e ->
            val net = e.durationSeconds
            out["entry.duration_minutes"] = net?.let { JsonPrimitive((it / 60.0).roundToLong()) } ?: JsonNull
            out["entry.duration_hours"] = net?.let { JsonPrimitive(Math.round(it / 36.0) / 100.0) } ?: JsonNull
            out["entry.start_date"] = JsonPrimitive(e.localDate)
            out["entry.start_time"] = JsonPrimitive(e.start.substring(11, 16))
            out["entry.end_time"] = e.end?.let { JsonPrimitive(it.substring(11, 16)) } ?: JsonNull
            out["entry.start_epoch"] = JsonPrimitive(java.time.OffsetDateTime.parse(e.start).toEpochSecond())
            out["entry.project_name"] = JsonPrimitive(e.project?.name ?: "")
            out["entry.client_name"] = JsonPrimitive(e.project?.client?.name ?: "")
        }
        return out
    }

    private fun textOf(el: JsonElement): String = when (el) {
        is JsonNull -> ""
        is JsonPrimitive -> el.contentOrNull ?: ""
        is JsonArray -> el.joinToString(", ") { textOf(it) }
        is JsonObject -> el.toString()
    }

    private fun jsonLiteral(el: JsonElement?): String = el?.toString() ?: "null"

    fun escapeJson(s: String): String {
        val sb = StringBuilder(s.length + 8)
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append("\\u%04x".format(c.code)) else sb.append(c)
            }
        }
        return sb.toString()
    }
}
