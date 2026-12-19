package app.zeiterfassung.export

import app.zeiterfassung.domain.Timesheet
import app.zeiterfassung.integration.ClientDto
import app.zeiterfassung.integration.EntryDto
import app.zeiterfassung.integration.ProjectDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class)
class PdfReportTest {
    private val workdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
    private val project = ProjectDto("p1", "Website-Relaunch", null, ClientDto("c1", "Muster GmbH"), 95.0)

    private fun e(date: LocalDate, from: String, to: String, breakMin: Long, note: String, p: ProjectDto? = project): EntryDto {
        val s = java.time.LocalTime.parse(from); val t = java.time.LocalTime.parse(to)
        val dur = java.time.Duration.between(s, t).seconds - breakMin * 60
        return EntryDto("$date$from", "${date}T$from:00+01:00", "${date}T$to:00+01:00", "Europe/Berlin", date.toString(),
            breakMin * 60, dur, false, false, true, note, emptyList(), p, "", "")
    }

    private fun month(): List<EntryDto> {
        val out = mutableListOf<EntryDto>()
        var d = LocalDate.of(2026, 11, 1)
        while (d.monthValue == 11) {
            if (d.dayOfWeek in workdays && d.dayOfMonth != 13) {
                out += e(d, "08:0${d.dayOfMonth % 3}", "12:15", 0, "Konzept und Abstimmung")
                out += e(d, "12:45", if (d.dayOfMonth % 4 == 0) "18:30" else "16:45", 0, "Umsetzung", if (d.dayOfMonth % 2 == 0) null else project)
            }
            d = d.plusDays(1)
        }
        return out
    }

    @Test
    fun timesheetTotals() {
        val day = LocalDate.of(2026, 11, 2)
        val sheet = Timesheet.build(listOf(e(day, "08:00", "16:30", 30, "x")), day, day.plusDays(6), 40 * 60, workdays)
        assertEquals(8 * 3600L, sheet.totalSeconds)
        assertEquals(40 * 3600L, sheet.targetSeconds)
        assertEquals(5, sheet.days.size) // Mo mit Eintrag + 4 leere Arbeitstage, Wochenende ausgelassen
        assertEquals(760.0, sheet.amount, 0.01)
        assertEquals(30 * 60L, sheet.totalBreakSeconds)
        val split = Timesheet.build(
            listOf(e(day, "08:00", "12:00", 0, "a"), e(day, "12:45", "17:00", 15, "b")), day, day, 40 * 60, workdays,
        )
        assertEquals(60 * 60L, split.days.single().breakSeconds) // 45 min Lücke + 15 min erfasste Pause
    }

    @Test
    fun rendersMultiPagePdf() {
        val sheet = Timesheet.build(month(), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), 40 * 60, workdays)
        // PdfDocument gibt es unter Robolectric nicht; dieselben Seiten daher in Bitmaps zeichnen (2-fach).
        val dir = File("build/reports-test").apply { mkdirs() }
        var bmp: android.graphics.Bitmap? = null
        var pages = 0
        PdfReport.draw(sheet, "Erika Mustermann", ExportService.title(sheet.from, sheet.to),
            beginPage = {
                pages = it
                bmp = android.graphics.Bitmap.createBitmap(PdfReport.PAGE_WIDTH * 2, PdfReport.PAGE_HEIGHT * 2,
                    android.graphics.Bitmap.Config.ARGB_8888)
                android.graphics.Canvas(bmp!!).apply { scale(2f, 2f) }
            },
            endPage = {
                dir.resolve("seite$pages.png").outputStream().use {
                    bmp!!.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
                }
            },
        )
        assertEquals(2, pages)
        assertEquals("Stundenzettel November 2026", ExportService.title(sheet.from, sheet.to))
    }
}
