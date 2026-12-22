package app.tikr.domain

import androidx.annotation.StringRes
import app.tikr.R
import app.tikr.i18n.tr
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

enum class PeriodKind(@StringRes private val labelRes: Int) {
    DAY(R.string.report_period_day), WEEK(R.string.report_period_week),
    MONTH(R.string.report_period_month), YEAR(R.string.report_period_year);

    /** Anzeigename in der App-Sprache. */
    val label: String get() = tr(labelRes)
}

data class Period(val kind: PeriodKind, val from: LocalDate, val to: LocalDate) {
    fun shift(steps: Long): Period = of(
        kind,
        when (kind) {
            PeriodKind.DAY -> from.plusDays(steps)
            PeriodKind.WEEK -> from.plusWeeks(steps)
            PeriodKind.MONTH -> from.plusMonths(steps)
            PeriodKind.YEAR -> from.plusYears(steps)
        },
    )

    fun startMs(zone: ZoneId) = from.atStartOfDay(zone).toInstant().toEpochMilli()
    fun endMs(zone: ZoneId) = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    companion object {
        fun of(kind: PeriodKind, anchor: LocalDate): Period = when (kind) {
            PeriodKind.DAY -> Period(kind, anchor, anchor)
            PeriodKind.WEEK -> {
                val start = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                Period(kind, start, start.plusDays(6))
            }
            PeriodKind.MONTH -> {
                val start = anchor.withDayOfMonth(1)
                Period(kind, start, start.plusMonths(1).minusDays(1))
            }
            PeriodKind.YEAR -> {
                val start = anchor.withDayOfYear(1)
                Period(kind, start, start.plusYears(1).minusDays(1))
            }
        }
    }
}

data class ReportItem(
    val startMs: Long,
    /** null = läuft noch; wird bis "jetzt" gezählt. */
    val endMs: Long?,
    val breakSeconds: Long,
    val zone: ZoneId,
    val projectKey: String?,
    val projectName: String?,
    val clientName: String?,
    val color: Long?,
    val billable: Boolean,
    val hourlyRate: Double?,
    val tags: List<String> = emptyList(),
    /** Privat (#63): zählt nie für Soll und Saldo. */
    val isPrivate: Boolean = false,
)

data class GroupTotal(val key: String, val label: String, val seconds: Long, val amount: Double, val color: Long?)
data class DayTotal(val date: LocalDate, val seconds: Long, val targetSeconds: Long)

data class Report(
    val period: Period,
    val totalSeconds: Long,
    val billableSeconds: Long,
    val amount: Double,
    val byProject: List<GroupTotal>,
    val byClient: List<GroupTotal>,
    val byTag: List<GroupTotal>,
    val byDay: List<DayTotal>,
    /** Soll für den ganzen Zeitraum. */
    val targetSeconds: Long,
    /** Soll bis einschließlich heute. */
    val targetToDateSeconds: Long,
    /** Ist bis einschließlich heute minus Soll bis heute; positiv = Überstunden. */
    val balanceSeconds: Long,
    /** Private Zeit im Zeitraum, unabhängig davon, ob sie eingerechnet ist. */
    val privateSeconds: Long = 0,
)

private class Acc(val label: String, val color: Long?) {
    var seconds: Long = 0
    var amount: Double = 0.0
}

object Reports {

    fun dailyTargetSeconds(weeklyTargetMinutes: Int, workdays: Set<DayOfWeek>, date: LocalDate, daysOff: Set<LocalDate> = emptySet()): Long =
        if (workdays.isEmpty() || date.dayOfWeek !in workdays || date in daysOff) 0 else weeklyTargetMinutes * 60L / workdays.size

    fun build(
        items: List<ReportItem>,
        period: Period,
        weeklyTargetMinutes: Int,
        workdays: Set<DayOfWeek>,
        today: LocalDate,
        nowMs: Long,
        /** Private Zeit in Summen und Gruppen zeigen; Soll und Saldo bleiben reine Arbeitszeit. */
        includePrivate: Boolean = false,
        daysOff: Set<LocalDate> = emptySet(),
    ): Report {
        val perDay = mutableMapOf<LocalDate, Long>()
        val projects = linkedMapOf<String, Acc>()
        val clients = linkedMapOf<String, Acc>()
        val tags = linkedMapOf<String, Acc>()
        var total = 0L
        var billable = 0L
        var amount = 0.0
        var private = 0L

        for (item in items) {
            // Eintrag wird dem Tag seines Beginns zugeordnet.
            val date = Instant.ofEpochMilli(item.startMs).atZone(item.zone).toLocalDate()
            if (date < period.from || date > period.to) continue
            val end = item.endMs ?: nowMs
            val seconds = maxOf(0L, (end - item.startMs) / 1000 - item.breakSeconds)
            val money = if (item.billable && item.hourlyRate != null) seconds / 3600.0 * item.hourlyRate else 0.0
            if (item.isPrivate) {
                private += seconds
                if (!includePrivate) continue
            }
            total += seconds
            if (item.billable) billable += seconds
            amount += money
            if (!item.isPrivate) perDay[date] = (perDay[date] ?: 0L) + seconds

            fun add(map: MutableMap<String, Acc>, key: String, label: String, color: Long?) {
                val acc = map.getOrPut(key) { Acc(label, color) }
                acc.seconds += seconds
                acc.amount += money
            }
            add(projects, item.projectKey ?: "", item.projectName ?: tr(R.string.common_no_project), item.color)
            add(clients, item.clientName ?: "", item.clientName ?: tr(R.string.report_no_client), null)
            if (item.tags.isEmpty()) {
                add(tags, "", tr(R.string.report_no_tag), null)
            } else {
                item.tags.forEach { add(tags, it.lowercase(), it, null) }
            }
        }

        val days = generateSequence(period.from) { it.plusDays(1) }.takeWhile { it <= period.to }.toList()
        val byDay = days.map { DayTotal(it, perDay[it] ?: 0L, dailyTargetSeconds(weeklyTargetMinutes, workdays, it, daysOff)) }
        val target = byDay.sumOf { it.targetSeconds }
        val toDate = byDay.filter { it.date <= today }
        val targetToDate = toDate.sumOf { it.targetSeconds }
        val workedToDate = toDate.sumOf { it.seconds }

        fun Map<String, Acc>.sorted() = entries
            .map { (k, a) -> GroupTotal(k, a.label, a.seconds, a.amount, a.color) }
            .sortedByDescending { it.seconds }

        return Report(
            period = period,
            totalSeconds = total,
            billableSeconds = billable,
            amount = amount,
            byProject = projects.sorted(),
            byClient = clients.sorted(),
            byTag = tags.sorted(),
            byDay = byDay,
            targetSeconds = target,
            targetToDateSeconds = targetToDate,
            balanceSeconds = workedToDate - targetToDate,
            privateSeconds = private,
        )
    }
}
