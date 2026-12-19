package app.zeiterfassung.tmetric

import app.zeiterfassung.integration.EntryDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SlotTest {
    private fun entry(start: String, end: String?, breakMin: Long = 0) = EntryDto(
        id = "e", start = start, end = end, timezone = "Europe/Berlin", localDate = start.take(10),
        breakSeconds = breakMin * 60, durationSeconds = null, running = end == null, billable = false,
        note = "", tags = emptyList(), project = null, createdAt = start, updatedAt = start,
    )

    @Test fun simpleEntryInLocalTime() {
        assertEquals(
            listOf(Slot("2026-12-01T08:00:00", "2026-12-01T12:00:00")),
            Slot.fromEntry(entry("2026-12-01T08:00:00+01:00", "2026-12-01T12:00:00+01:00")),
        )
    }

    @Test fun convertsOffsetToEntryTimezone() {
        // 07:00 UTC = 08:00 in Berlin (Winterzeit)
        assertEquals("2026-12-01T08:00:00", Slot.fromEntry(entry("2026-12-01T07:00:00Z", "2026-12-01T08:00:00Z")).single().start)
    }

    @Test fun usesTmetricProfileZone() {
        // Eintrag auf einem Gerät in UTC erfasst, TMetric-Profil in Berlin
        val e = entry("2026-12-01T07:00:00Z", "2026-12-01T08:00:00Z").copy(timezone = "UTC")
        assertEquals("2026-12-01T08:00:00", Slot.fromEntry(e, "Europe/Berlin").single().start)
        assertEquals("2026-12-01T07:00:00", Slot.fromEntry(e).single().start)
    }

    @Test fun breakIsTakenFromTheEnd() {
        assertEquals(
            listOf(Slot("2026-12-01T08:00:00", "2026-12-01T16:30:00")),
            Slot.fromEntry(entry("2026-12-01T08:00:00+01:00", "2026-12-01T17:00:00+01:00", breakMin = 30)),
        )
    }

    @Test fun splitsAtMidnightAndTakesBreakFromLastPiece() {
        assertEquals(
            listOf(
                Slot("2026-12-02T22:00:00", "2026-12-02T23:59:00"),
                Slot("2026-12-03T00:00:00", "2026-12-03T00:30:00"),
            ),
            Slot.fromEntry(entry("2026-12-02T22:00:00+01:00", "2026-12-03T01:00:00+01:00", breakMin = 30)),
        )
        // Pause länger als das letzte Stück: Rest geht vom Tag davor ab
        assertEquals(
            listOf(Slot("2026-12-02T22:00:00", "2026-12-02T23:29:00")),
            Slot.fromEntry(entry("2026-12-02T22:00:00+01:00", "2026-12-03T00:30:00+01:00", breakMin = 60)),
        )
    }

    @Test fun runningOrEmptyEntriesProduceNothing() {
        assertEquals(emptyList<Slot>(), Slot.fromEntry(entry("2026-12-01T08:00:00+01:00", null)))
        assertEquals(emptyList<Slot>(), Slot.fromEntry(entry("2026-12-01T08:00:00+01:00", "2026-12-01T08:00:00+01:00")))
    }

    @Test fun projectMatchingPrefersClient() {
        val list = listOf(TMetricProject(1, "Website", "Kunde A"), TMetricProject(2, "website", "Kunde B"))
        assertEquals(2L, TMetricConnector.matchProject("Website", "Kunde B", list)?.id)
        assertEquals(1L, TMetricConnector.matchProject("WEBSITE ", null, list)?.id)
        assertNull(TMetricConnector.matchProject("Intern", null, list))
    }

    @Test
    fun sendRules() {
        val c = TMetricConfig(excludedProjects = setOf("privat"), sendWithoutProject = false)
        assertEquals(true, c.shouldSend("arbeit", null))
        assertEquals(false, c.shouldSend("privat", null))
        assertEquals(false, c.shouldSend(null, null))
        assertEquals(true, c.shouldSend("privat", true))
        assertEquals(false, c.shouldSend("arbeit", false))
        assertEquals(true, c.shouldSend(null, true))
        val next = c.copy(excludedProjects = setOf("arbeit"), sendWithoutProject = true)
        assertEquals(setOf("arbeit", "privat", null), next.changedProjects(c))
        assertEquals(emptySet<String?>(), c.changedProjects(c))
    }
}
