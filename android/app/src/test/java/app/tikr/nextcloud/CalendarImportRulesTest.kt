package app.tikr.nextcloud

import app.tikr.data.db.AssignmentRuleEntity
import app.tikr.data.db.CalendarSuggestionEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class CalendarImportRulesTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun ms(y: Int, mo: Int, d: Int, h: Int, mi: Int, z: ZoneId = berlin) =
        ZonedDateTime.of(y, mo, d, h, mi, 0, 0, z).toInstant().toEpochMilli()

    @Test
    fun parsesTimesZonesFoldingAndEscapes() {
        val ics = """
            BEGIN:VCALENDAR
            BEGIN:VTIMEZONE
            TZID:Europe/Berlin
            END:VTIMEZONE
            BEGIN:VEVENT
            UID:a1
            DTSTART;TZID=Europe/Berlin:20251103T090000
            DTEND;TZID=Europe/Berlin:20251103T103000
            SUMMARY:Jour fixe\, Müller
            DESCRIPTION:Zeile 1\nZeile
              2
            LOCATION:Büro
            CATEGORIES:Kunde,Intern
            TRANSP:OPAQUE
            BEGIN:VALARM
            TRIGGER:-PT15M
            DESCRIPTION:Erinnerung
            END:VALARM
            END:VEVENT
            BEGIN:VEVENT
            UID:a2
            RECURRENCE-ID:20251104T080000Z
            DTSTART:20251104T080000Z
            DURATION:PT45M
            SUMMARY:Daily
            STATUS:CANCELLED
            TRANSP:TRANSPARENT
            ATTENDEE;CN="Doe, Jane";PARTSTAT=DECLINED:mailto:Me@Example.org
            END:VEVENT
            BEGIN:VEVENT
            UID:a3
            DTSTART;VALUE=DATE:20251105
            DTEND;VALUE=DATE:20251106
            SUMMARY:Urlaub
            END:VEVENT
            END:VCALENDAR
        """.trimIndent().replace("\n", "\r\n")
        val events = IcsParser.parse(ics, berlin)
        assertEquals(3, events.size)
        val a = events[0]
        assertEquals("Jour fixe, Müller", a.title)
        assertEquals("Zeile 1\nZeile 2", a.description) // Folgezeile ohne führendes Leerzeichen
        assertEquals(listOf("Kunde", "Intern"), a.categories)
        assertEquals(ms(2025, 11, 3, 9, 0), a.startEpochMs)
        assertEquals(ms(2025, 11, 3, 10, 30), a.endEpochMs)
        assertEquals(false, a.free)

        val b = events[1]
        assertEquals("20251104T080000Z", b.recurrenceId)
        assertEquals(45 * 60_000L, b.endEpochMs - b.startEpochMs)
        assertEquals("CANCELLED", b.status)
        assertTrue(b.free)
        assertEquals(setOf("me@example.org"), b.declinedBy)

        assertTrue(events[2].allDay)
    }

    private fun event(title: String, vararg cats: String, endOffsetMs: Long = 0) = CalendarEvent(
        uid = "u", title = title, categories = cats.toList(),
        startEpochMs = 1_000_000, endEpochMs = 4_600_000 + endOffsetMs,
    )

    @Test
    fun skipReasons() {
        val now = 10_000_000L
        val exclude = SuggestionRules.keywords("privat, Arzt")
        assertNull(SuggestionRules.skipReason(event("Kundentermin"), exclude, "me@x.de", now))
        assertEquals("Ausschluss-Stichwort", SuggestionRules.skipReason(event("Privat: Sport"), exclude, "", now))
        assertEquals("Ausschluss-Stichwort", SuggestionRules.skipReason(event("Termin", "ARZT"), exclude, "", now))
        assertEquals("ganztägig", SuggestionRules.skipReason(event("x").copy(allDay = true), exclude, "", now))
        assertEquals("abgesagt", SuggestionRules.skipReason(event("x").copy(status = "CANCELLED"), exclude, "", now))
        assertEquals("abgelehnt", SuggestionRules.skipReason(event("x").copy(declinedBy = setOf("me@x.de")), exclude, "Me@X.de", now))
        assertNull(SuggestionRules.skipReason(event("x").copy(declinedBy = setOf("other@x.de")), exclude, "me@x.de", now))
        assertEquals("als frei markiert", SuggestionRules.skipReason(event("x").copy(free = true), exclude, "", now))
        assertEquals("noch nicht vorbei", SuggestionRules.skipReason(event("x", endOffsetMs = now), exclude, "", now))
        assertEquals("von dieser App", SuggestionRules.skipReason(event("x").copy(uid = "abc@zeiterfassung"), exclude, "", now))
    }

    private fun suggestion(title: String, location: String = "", description: String = "", categories: String = "") =
        CalendarSuggestionEntity(
            id = "x", calendarHref = "/c/", calendarName = "C", uid = "u", title = title, location = location,
            description = description, categories = categories, startEpochMs = 0, endEpochMs = 1, updatedAt = 0,
        )

    @Test
    fun matchingPrefersLearnedThenLongestKeyword() {
        val rules = listOf(
            AssignmentRuleEntity("1", "Müller", "p-mueller", false, 0),
            AssignmentRuleEntity("2", "Müller Website", "p-web", false, 0),
            AssignmentRuleEntity("3", "jour fixe  intern", "p-intern", true, 0),
            AssignmentRuleEntity("4", "Akme", "p-akme", false, 0),
        )
        assertEquals("p-mueller" to "Regel „Müller“", SuggestionRules.match(suggestion("Call mit MÜLLER"), rules))
        assertEquals("p-web", SuggestionRules.match(suggestion("Abstimmung Müller Website Relaunch"), rules)?.first)
        assertEquals("p-akme", SuggestionRules.match(suggestion("Call", location = "Akme HQ"), rules)?.first)
        assertEquals("p-akme", SuggestionRules.match(suggestion("Call", categories = "akme"), rules)?.first)
        assertNull(SuggestionRules.match(suggestion("Sonstiges"), rules))
        // Gelernt: genauer Titel, Groß-/Kleinschreibung und Leerzeichen egal, geht vor Stichwörtern.
        val learned = listOf(AssignmentRuleEntity("5", SuggestionRules.normalizeTitle(" Jour   Fixe Müller "), "p-intern", true, 0)) + rules
        assertEquals("p-intern" to "gelernt", SuggestionRules.match(suggestion("jour fixe müller"), learned))
    }

    @Test
    fun weeksDuration() {
        assertEquals(14L, IcsParser.parseDuration("P2W")?.toDays())
        assertEquals(90L, IcsParser.parseDuration("PT1H30M")?.toMinutes())
    }
}
