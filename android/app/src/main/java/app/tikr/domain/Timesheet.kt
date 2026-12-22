package app.tikr.domain

import app.tikr.R
import app.tikr.i18n.tr
import app.tikr.integration.EntryDto
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.OffsetDateTime

/** Stundenzettel für einen Zeitraum: eine Zeile je Eintrag, gruppiert nach Tagen, mit Soll/Ist. */
data class Timesheet(
    val from: LocalDate,
    val to: LocalDate,
    val days: List<Day>,
    val totalSeconds: Long,
    val totalBreakSeconds: Long,
    val targetSeconds: Long,
    val amount: Double,
) {
    val balanceSeconds get() = totalSeconds - targetSeconds

    data class Day(
        val date: LocalDate,
        val rows: List<Row>,
        val seconds: Long,
        val targetSeconds: Long,
        /** Erfasste Pausen plus Lücken zwischen aufeinanderfolgenden Einträgen. */
        val breakSeconds: Long = 0,
    )

    data class Row(
        val start: String,
        val end: String,
        val breakSeconds: Long,
        val seconds: Long,
        val project: String,
        val note: String,
    )

    companion object {
        /** Summe der Lücken zwischen Ende eines Eintrags und Beginn des nächsten am selben Tag. */
        private fun gapSeconds(sorted: List<EntryDto>): Long {
            var total = 0L
            var lastEnd: Long? = null
            for (e in sorted) {
                val start = OffsetDateTime.parse(e.start).toEpochSecond()
                lastEnd?.let { if (start > it) total += start - it }
                val end = e.end?.let { OffsetDateTime.parse(it).toEpochSecond() } ?: continue
                lastEnd = maxOf(lastEnd ?: end, end)
            }
            return total
        }

        /**
         * @param includeEmptyWorkdays Arbeitstage ohne Eintrag als leere Zeile aufführen (Soll sichtbar).
         */
        fun build(
            entries: List<EntryDto>,
            from: LocalDate,
            to: LocalDate,
            weeklyTargetMinutes: Int,
            workdays: Set<DayOfWeek>,
            includeEmptyWorkdays: Boolean = true,
            /** Private Einträge (#63): als Zeile aufgeführt, zählen aber nicht in Summen, Soll und Betrag. */
            privateIds: Set<String> = emptySet(),
            daysOff: Set<LocalDate> = emptySet(),
        ): Timesheet {
            val byDay = entries
                .filter { !it.running && it.durationSeconds != null }
                .groupBy { LocalDate.parse(it.localDate) }
            val days = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }.mapNotNull { date ->
                val list = byDay[date].orEmpty().sortedBy { it.start }
                val work = list.filter { it.id !in privateIds }
                val target = Reports.dailyTargetSeconds(weeklyTargetMinutes, workdays, date, daysOff)
                if (list.isEmpty() && (!includeEmptyWorkdays || target == 0L)) return@mapNotNull null
                Day(
                    date = date,
                    rows = list.map { e ->
                        Row(
                            start = e.start.substring(11, 16),
                            end = e.end?.substring(11, 16) ?: "",
                            breakSeconds = e.breakSeconds,
                            seconds = e.durationSeconds ?: 0,
                            project = listOfNotNull(
                                e.project?.name, e.project?.client?.name,
                                if (e.id in privateIds) tr(R.string.label_private_short) else null,
                            ).joinToString(" · "),
                            note = e.note,
                        )
                    },
                    seconds = work.sumOf { it.durationSeconds ?: 0 },
                    targetSeconds = target,
                    breakSeconds = work.sumOf { it.breakSeconds } + gapSeconds(work),
                )
            }.toList()
            val all = byDay.filterKeys { it in from..to }.values.flatten().filter { it.id !in privateIds }
            return Timesheet(
                from = from,
                to = to,
                days = days,
                totalSeconds = days.sumOf { it.seconds },
                totalBreakSeconds = days.sumOf { it.breakSeconds },
                targetSeconds = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }
                    .sumOf { Reports.dailyTargetSeconds(weeklyTargetMinutes, workdays, it, daysOff) },
                amount = all.sumOf { e ->
                    val rate = e.project?.hourlyRate
                    if (e.billable && rate != null) (e.durationSeconds ?: 0) / 3600.0 * rate else 0.0
                },
            )
        }
    }
}
