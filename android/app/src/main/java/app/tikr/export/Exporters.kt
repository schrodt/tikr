package app.tikr.export

import androidx.annotation.StringRes
import app.tikr.R
import app.tikr.i18n.Lang
import app.tikr.i18n.tr
import app.tikr.integration.EntryDto
import app.tikr.integration.PayloadJson
import kotlinx.serialization.builtins.ListSerializer
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

enum class ExportFormat(@StringRes private val labelRes: Int, val extension: String, val mimeType: String) {
    CSV(R.string.export_file_format_csv, "csv", "text/csv"),
    JSON(R.string.export_file_format_json, "json", "application/json"),
    ICAL(R.string.export_file_format_ical, "ics", "text/calendar"),
    PDF(R.string.export_file_format_pdf, "pdf", "application/pdf"),
    ;

    /** Anzeigename in der App-Sprache. */
    val label: String get() = tr(labelRes)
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
                R.string.csv_date, R.string.csv_start, R.string.csv_end, R.string.csv_break_min, R.string.csv_duration_h,
                R.string.common_project, R.string.common_client, R.string.common_tags, R.string.common_note,
                R.string.common_billable, R.string.csv_hourly_rate, R.string.csv_amount, R.string.csv_id,
            ).joinToString(";") { tr(it) },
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
                csvText(e.project?.name ?: ""),
                csvText(e.project?.client?.name ?: ""),
                csvText(e.tags.joinToString(", ")),
                csvText(e.note),
                if (e.billable) tr(R.string.csv_yes) else tr(R.string.csv_no),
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
        sb.line("PRODID:-//tikr//DE")
        sb.line("CALSCALE:GREGORIAN")
        for (e in entries) {
            val end = e.end ?: continue
            val title = listOfNotNull(e.project?.name, e.note.takeIf { it.isNotBlank() })
                .joinToString(": ").ifEmpty { tr(R.string.export_file_ical_default_title) }
            val description = buildString {
                e.project?.client?.let { append(tr(R.string.export_file_ical_client, it.name)).append('\n') }
                if (e.tags.isNotEmpty()) append(tr(R.string.export_file_ical_tags, e.tags.joinToString(", "))).append('\n')
                if (e.breakSeconds > 0) append(tr(R.string.export_file_ical_break, e.breakSeconds / 60)).append('\n')
                e.durationSeconds?.let { append(tr(R.string.export_file_ical_duration, decimal(it / 3600.0))).append('\n') }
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

    private fun decimal(v: Double) = String.format(Lang.locale(), "%.2f", v)

    /** Freitext, den eine Tabellenkalkulation sonst als Formel ausführen würde, mit `'` als Text kennzeichnen. */
    private fun csvText(v: String) = if (v.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$v" else v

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
