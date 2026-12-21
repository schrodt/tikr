package app.tikr.tmetric

import app.tikr.integration.BreakDto
import app.tikr.integration.EntryDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class SlotTest {
    private fun entry(start: String, end: String?, breakMin: Long = 0, breaks: List<BreakDto> = emptyList()) = EntryDto(
        id = "e", start = start, end = end, timezone = "Europe/Berlin", localDate = start.take(10),
        breakSeconds = breakMin * 60, durationSeconds = null, running = end == null, billable = false,
        note = "", tags = emptyList(), project = null, createdAt = start, updatedAt = start, breaks = breaks,
    )

    // #45: gestempelte Pausen liegen in TMetric an ihrer echten Stelle.
    @Test fun stampedBreakIsAGap() {
        assertEquals(
            listOf(Slot("2026-12-01T08:00:00", "2026-12-01T12:00:00"), Slot("2026-12-01T12:30:00", "2026-12-01T17:00:00")),
            Slot.fromEntry(entry("2026-12-01T08:00:00+01:00", "2026-12-01T17:00:00+01:00", breakMin = 30,
                breaks = listOf(BreakDto("2026-12-01T12:00:00+01:00", "2026-12-01T12:30:00+01:00")))),
        )
    }

    @Test fun restWithoutTimeStillComesOffTheEnd() {
        // 10 min gestempelt, auf gesetzliche 30 min ergänzt: 20 min ohne Uhrzeit gehen vom Ende ab.
        assertEquals(
            listOf(Slot("2026-12-01T08:00:00", "2026-12-01T12:00:00"), Slot("2026-12-01T12:10:00", "2026-12-01T16:40:00")),
            Slot.fromEntry(entry("2026-12-01T08:00:00+01:00", "2026-12-01T17:00:00+01:00", breakMin = 30,
                breaks = listOf(BreakDto("2026-12-01T12:00:00+01:00", "2026-12-01T12:10:00+01:00")))),
        )
    }

    @Test fun severalBreaksAndMidnight() {
        assertEquals(
            listOf(
                Slot("2026-12-02T20:00:00", "2026-12-02T21:00:00"),
                Slot("2026-12-02T21:15:00", "2026-12-02T23:30:00"),
                Slot("2026-12-03T00:15:00", "2026-12-03T01:00:00"),
            ),
            Slot.fromEntry(entry("2026-12-02T20:00:00+01:00", "2026-12-03T01:00:00+01:00", breakMin = 60, breaks = listOf(
                BreakDto("2026-12-02T21:00:00+01:00", "2026-12-02T21:15:00+01:00"),
                BreakDto("2026-12-02T23:30:00+01:00", "2026-12-03T00:15:00+01:00"),
            ))),
        )
    }

    @Test fun breaksInOtherZoneAndOutsideAreHandled() {
        // Pause in UTC angegeben, teilweise vor dem Beginn: nur der Teil im Eintrag zählt.
        assertEquals(
            listOf(Slot("2026-12-01T08:30:00", "2026-12-01T12:00:00")),
            Slot.fromEntry(entry("2026-12-01T08:00:00+01:00", "2026-12-01T12:00:00+01:00", breakMin = 30,
                breaks = listOf(BreakDto("2026-12-01T06:45:00Z", "2026-12-01T07:30:00Z")))),
        )
    }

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

    @Test
    fun unmatchedProjects() {
        val remote = listOf(TMetricProject(1, "Website", "Müller GmbH"), TMetricProject(2, "Intern", null))
        fun local(id: String, name: String, ref: String? = null) =
            app.tikr.data.db.ProjectWithClient(app.tikr.data.db.ProjectEntity(id, name, externalRef = ref), null)
        val projects = listOf(local("a", "website"), local("b", "Feiern"), local("c", "Neu"), local("d", "Ref", "tmetric:7"), local("e", "Privat"))
        val c = TMetricConfig(projectMap = mapOf("c" to 2L), excludedProjects = setOf("e")).withUnmatched(projects, remote)
        // Gleicher Name, feste Zuordnung und Kennung zählen; ausgenommene Projekte sind kein offener Punkt.
        assertEquals(setOf("b"), c.unmatched)
        assertEquals(true, c.shouldSend("b", null))
        val off = c.copy(sendUnmatched = false)
        assertEquals(false, off.shouldSend("b", null))
        assertEquals(true, off.shouldSend("b", true))
        assertEquals(true, off.shouldSend("a", null))
        // Umschalten betrifft die Projekte ohne Gegenstück, eine neue Zuordnung das zugeordnete Projekt.
        assertEquals(setOf<String?>("b"), off.changedProjects(c))
        assertEquals(setOf<String?>("b"), c.copy(projectMap = c.projectMap + ("b" to 1L)).changedProjects(c))
        // Ohne geladene TMetric-Projekte ist nichts bekannt.
        assertEquals(emptySet<String>(), TMetricConfig().withUnmatched(projects, null).unmatched)
    }
}
