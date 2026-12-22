package app.tikr.export

import app.tikr.R
import app.tikr.data.SettingsStore
import app.tikr.data.TimeRepository
import app.tikr.domain.Timesheet
import app.tikr.i18n.tr
import app.tikr.integration.EventMapper
import app.tikr.ui.Fmt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

/** Erzeugt Exportdateien; genutzt von Teilen/Speichern und vom Nextcloud-Upload. */
class ExportService(private val repo: TimeRepository, private val settings: SettingsStore) {

    /** @param from/to inklusive; null = alle Daten. */
    suspend fun render(
        format: ExportFormat,
        from: LocalDate?,
        to: LocalDate?,
        /** Private Zeit (#63) mit ausgeben; sonst nur Arbeitszeit. */
        includePrivate: Boolean = false,
    ): ByteArray = withContext(Dispatchers.IO) {
        val zone = ZoneId.systemDefault()
        val details = if (from != null && to != null) {
            repo.getRange(from.atStartOfDay(zone).toInstant().toEpochMilli(),
                to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        } else {
            repo.getAll()
        }
        val entries = details.filter { includePrivate || it.project?.project?.isPrivate != true }.map(EventMapper::toEntryDto)
            .filter { e -> (from == null || LocalDate.parse(e.localDate) >= from) && (to == null || LocalDate.parse(e.localDate) <= to) }
        when (format) {
            ExportFormat.PDF -> {
                val dates = entries.map { LocalDate.parse(it.localDate) }
                val start = from ?: dates.minOrNull() ?: LocalDate.now(zone)
                val end = to ?: dates.maxOrNull() ?: start
                val s = settings.current
                val privateIds = details.filter { it.project?.project?.isPrivate == true }.map { it.entry.id }.toSet()
                val sheet = Timesheet.build(entries, start, end, s.weeklyTargetMinutes, s.workdays, privateIds = privateIds, daysOff = repo.daysOff())
                PdfReport.render(sheet, s.reportName, title(start, end))
            }
            else -> Exporters.export(format, entries).toByteArray(Charsets.UTF_8)
        }
    }

    companion object {
        fun title(from: LocalDate, to: LocalDate): String = when {
            from.dayOfMonth == 1 && to == from.plusMonths(1).minusDays(1) ->
                tr(R.string.pdf_title_month, Fmt.month(from))
            else -> tr(R.string.pdf_title)
        }
    }
}
