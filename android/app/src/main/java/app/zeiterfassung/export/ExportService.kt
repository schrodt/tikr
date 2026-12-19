package app.zeiterfassung.export

import app.zeiterfassung.data.SettingsStore
import app.zeiterfassung.data.TimeRepository
import app.zeiterfassung.domain.Timesheet
import app.zeiterfassung.integration.EventMapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Erzeugt Exportdateien; genutzt von Teilen/Speichern und vom Nextcloud-Upload. */
class ExportService(private val repo: TimeRepository, private val settings: SettingsStore) {

    /** @param from/to inklusive; null = alle Daten. */
    suspend fun render(format: ExportFormat, from: LocalDate?, to: LocalDate?): ByteArray = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val details = if (from != null && to != null) {
            repo.getRange(from.atStartOfDay(zone).toInstant().toEpochMilli(),
                to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        } else {
            repo.getAll()
        }
        val entries = details.map(EventMapper::toEntryDto)
            .filter { e -> (from == null || LocalDate.parse(e.localDate) >= from) && (to == null || LocalDate.parse(e.localDate) <= to) }
        when (format) {
            ExportFormat.PDF -> {
                val dates = entries.map { LocalDate.parse(it.localDate) }
                val start = from ?: dates.minOrNull() ?: LocalDate.now(zone)
                val end = to ?: dates.maxOrNull() ?: start
                val s = settings.current
                val sheet = Timesheet.build(entries, start, end, s.weeklyTargetMinutes, s.workdays)
                PdfReport.render(sheet, s.reportName, title(start, end))
            }
            else -> Exporters.export(format, entries).toByteArray(Charsets.UTF_8)
        }
    }

    companion object {
        fun title(from: LocalDate, to: LocalDate): String = when {
            from.dayOfMonth == 1 && to == from.plusMonths(1).minusDays(1) ->
                "Stundenzettel " + from.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.GERMANY))
            else -> "Stundenzettel"
        }
    }
}
