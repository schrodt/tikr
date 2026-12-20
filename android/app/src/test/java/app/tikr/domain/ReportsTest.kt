package app.tikr.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class ReportsTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val weekdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

    private fun item(day: LocalDate, fromH: Int, toH: Int?, project: String?, breakMin: Long = 0, rate: Double? = null) =
        ReportItem(
            startMs = day.atTime(fromH, 0).atZone(zone).toInstant().toEpochMilli(),
            endMs = toH?.let { day.atTime(it, 0).atZone(zone).toInstant().toEpochMilli() },
            breakSeconds = breakMin * 60,
            zone = zone,
            projectKey = project,
            projectName = project,
            clientName = null,
            color = null,
            billable = rate != null,
            hourlyRate = rate,
            tags = listOf("a"),
        )

    @Test
    fun weekPeriodStartsMonday() {
        val p = Period.of(PeriodKind.WEEK, LocalDate.of(2026, 12, 3))
        assertEquals(LocalDate.of(2026, 11, 30), p.from)
        assertEquals(LocalDate.of(2026, 12, 6), p.to)
        assertEquals(LocalDate.of(2026, 12, 7), p.shift(1).from)
    }

    @Test
    fun totalsTargetsAndBalance() {
        val mon = LocalDate.of(2026, 11, 30)
        val items = listOf(
            item(mon, 8, 17, "A", breakMin = 30, rate = 100.0), // 8,5 h
            item(mon.plusDays(1), 9, 12, "B"), // 3 h
            item(mon.minusDays(1), 9, 12, "B"), // außerhalb
        )
        val r = Reports.build(items, Period.of(PeriodKind.WEEK, mon), 40 * 60, weekdays, today = mon.plusDays(1),
            nowMs = 0)
        assertEquals((8.5 * 3600).toLong() + 3 * 3600, r.totalSeconds)
        assertEquals(40L * 3600, r.targetSeconds)
        assertEquals(16L * 3600, r.targetToDateSeconds)
        assertEquals(r.totalSeconds - 16L * 3600, r.balanceSeconds)
        assertEquals(850.0, r.amount, 0.001)
        assertEquals(listOf("A", "B"), r.byProject.map { it.label })
        assertEquals(7, r.byDay.size)
        assertEquals(0L, r.byDay.last().targetSeconds)
    }

    @Test
    fun runningEntryCountsUntilNow() {
        val day = LocalDate.of(2026, 12, 1)
        val now = day.atTime(10, 30).atZone(zone).toInstant().toEpochMilli()
        val r = Reports.build(listOf(item(day, 9, null, null)), Period.of(PeriodKind.DAY, day), 0, weekdays, day, now)
        assertEquals(5400L, r.totalSeconds)
        assertEquals("Ohne Projekt", r.byProject.single().label)
    }
}
