package app.tikr.export

import app.tikr.integration.Fixtures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class ExportersTest {
    @Test
    fun csvUsesSemicolonsDecimalCommaAndQuoting() {
        val lines = Exporters.csv(listOf(Fixtures.entry())).removePrefix("\uFEFF").split("\r\n")
        assertTrue(lines[0].startsWith("Datum;Beginn;Ende"))
        assertEquals(
            "2026-12-01;08:00;10:00;10;1,83;Website;Kunde A;Meeting, Remote;\"Konzept \"\"Startseite\"\"; Teil 1\";ja;90,00;165,00;e1",
            lines[1],
        )
    }

    @Test
    fun icalContainsUtcTimesAndSkipsRunningEntries() {
        val ics = Exporters.ical(
            listOf(Fixtures.entry(), Fixtures.entry(end = null, duration = null)),
            OffsetDateTime.parse("2026-12-02T00:00:00Z"),
        )
        assertEquals(1, Regex("BEGIN:VEVENT").findAll(ics).count())
        assertTrue(ics.contains("DTSTART:20261201T070000Z\r\n"))
        assertTrue(ics.contains("DTEND:20261201T090000Z\r\n"))
        assertTrue(ics.contains("SUMMARY:Website: Konzept \"Startseite\"\\; Teil 1"))
        ics.split("\r\n").forEach { assertTrue("Zeile zu lang: $it", it.toByteArray().size <= 75) }
    }

    @Test
    fun jsonIsArray() {
        assertTrue(Exporters.json(listOf(Fixtures.entry())).startsWith("[{\"id\":\"e1\""))
    }

    @Test
    fun csvTextIsNeverAFormula() {
        val e = app.tikr.integration.Fixtures.event().entry!!
        for (note in listOf("=1+1", "+49", "-2", "@SUM(A1)")) assertTrue(note, Exporters.csv(listOf(e.copy(note = note))).contains(";'$note;"))
        val csv = Exporters.csv(listOf(e.copy(note = "a=b", tags = listOf("=x"))))
        assertTrue(csv, csv.contains(";'=x;a=b;"))
    }
}
