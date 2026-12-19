package app.zeiterfassung.export

import app.zeiterfassung.integration.EntryDto
import app.zeiterfassung.integration.PayloadJson
import kotlinx.serialization.builtins.ListSerializer
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class ExportFormat(val label: String, val extension: String, val mimeType: String) {
    CSV("CSV (Excel)", "csv", "text/csv"),
    JSON("JSON", "json", "application/json"),
    ICAL("Kalender (iCal)", "ics", "text/calendar"),
    PDF("PDF-Stundenzettel", "pdf", "application/pdf"),
}

object Exporters {

    fun export(format: ExportFormat, entries: List<EntryDto>): String = when (format) {
        ExportFormat.CSV -> csv(entries)
        ExportFormat.JSON -> json(entries)
        ExportFormat.ICAL -> ical(entries)
        ExportFormat.PDF -> error("PDF wird über ExportService erzeugt")
    }

    /** Semikolon-getrennt mit Dezimalkomma und BOM, damit Excel in deutscher Einstellung es direkt öffnet. */
    fun csv(entries: List<EntryDto>): String {
        val sb = StringBuilder("\uFEFF")
        sb.append(
            listOf(
                "Datum", "Beginn", "Ende", "Pause (min)", "Dauer (h)", "Projekt", "Kunde", "Tags",
                "Notiz", "Abrechenbar", "Stundensatz", "Betrag", "ID",
            ).joinToString(";"),
        ).append("\r\n")
        for (e in entries.sortedBy { it.start }) {
            val hours = e.durationSeconds?.let { it / 3600.0 }
            val rate = e.project?.hourlyRate
            val amount = if (e.billable && rate != null && hours != null) hours * rate else null
            val row = listOf(
                e.localDate,
                e.start.substring(11, 16),
                e.end?.substring(11, 16) ?: "",
                (e.breakSeconds / 60).toString(),
                hours?.let { decimal(it) } ?: "",
                e.project?.name ?: "",
                e.project?.client?.name ?: "",
                e.tags.joinToString(", "),
                e.note,
                if (e.billable) "ja" else "nein",
                rate?.let { decimal(it) } ?: "",
                amount?.let { decimal(it) } ?: "",
                e.id,
            )
            sb.append(row.joinToString(";") { csvField(it) }).append("\r\n")
        }
        return sb.toString()
    }

    fun json(entries: List<EntryDto>): String =
        PayloadJson.encodeToString(ListSerializer(EntryDto.serializer()), entries.sortedBy { it.start })

    fun ical(entries: List<EntryDto>, nowUtc: OffsetDateTime = OffsetDateTime.now(ZoneOffset.UTC)): String {
        val stamp = utc(nowUtc)
        val sb = StringBuilder()
        sb.line("BEGIN:VCALENDAR")
        sb.line("VERSION:2.0")
        sb.line("PRODID:-//Zeiterfassung//DE")
        sb.line("CALSCALE:GREGORIAN")
        for (e in entries) {
            val end = e.end ?: continue
            val title = listOfNotNull(e.project?.name, e.note.takeIf { it.isNotBlank() })
                .joinToString(": ").ifEmpty { "Arbeitszeit" }
            val description = buildString {
                e.project?.client?.let { append("Kunde: ${it.name}\n") }
                if (e.tags.isNotEmpty()) append("Tags: ${e.tags.joinToString(", ")}\n")
                if (e.breakSeconds > 0) append("Pause: ${e.breakSeconds / 60} min\n")
                e.durationSeconds?.let { append("Dauer: ${decimal(it / 3600.0)} h\n") }
                if (e.note.isNotBlank()) append(e.note)
            }.trimEnd()
            sb.line("BEGIN:VEVENT")
            sb.line("UID:${e.id}@zeiterfassung")
            sb.line("DTSTAMP:$stamp")
            sb.line("DTSTART:${utc(OffsetDateTime.parse(e.start))}")
            sb.line("DTEND:${utc(OffsetDateTime.parse(end))}")
            sb.line("SUMMARY:${icalText(title)}")
            if (description.isNotEmpty()) sb.line("DESCRIPTION:${icalText(description)}")
            if (e.tags.isNotEmpty()) sb.line("CATEGORIES:${e.tags.joinToString(",") { icalText(it) }}")
            sb.line("END:VEVENT")
        }
        sb.line("END:VCALENDAR")
        return sb.toString()
    }

    private val utcFormat = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
    private fun utc(t: OffsetDateTime) = t.withOffsetSameInstant(ZoneOffset.UTC).format(utcFormat)

    private fun decimal(v: Double) = String.format(Locale.GERMANY, "%.2f", v)

    private fun csvField(v: String): String =
        if (v.any { it == ';' || it == '"' || it == '\n' || it == '\r' }) "\"" + v.replace("\"", "\"\"") + "\"" else v

    private fun icalText(v: String) =
        v.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")

    /** Zeilen nach RFC 5545 auf 75 Oktette falten. */
    private fun StringBuilder.line(content: String) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        if (bytes.size <= 75) {
            append(content).append("\r\n")
            return
        }
        var current = StringBuilder()
        var size = 0
        var first = true
        for (ch in content) {
            val len = ch.toString().toByteArray(Charsets.UTF_8).size
            val limit = if (first) 75 else 74
            if (size + len > limit) {
                append(if (first) "" else " ").append(current).append("\r\n")
                current = StringBuilder()
                size = 0
                first = false
            }
            current.append(ch)
            size += len
        }
        append(if (first) "" else " ").append(current).append("\r\n")
    }
}
