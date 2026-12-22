package app.tikr.domain

import app.tikr.domain.ReminderRules.Config
import app.tikr.domain.ReminderRules.Type
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class ReminderRulesTest {
    private val zone = ZoneId.of("Europe/Berlin")
    // 21.12.2026 ist ein Montag.
    private fun at(day: Int, hour: Int, minute: Int = 0) =
        LocalDateTime.of(2026, 12, day, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private val all = Config(10, LocalTime.of(18, 0), LocalTime.of(9, 0), DayOfWeek.entries.take(5).toSet())

    private fun pending(now: Long, session: Long?, tracked: Boolean = false, fired: Set<String> = emptySet(),
                        snoozed: Map<Type, Long> = emptyMap(), config: Config = all) =
        ReminderRules.pending(now, zone, config, session, tracked, fired, snoozed)

    @Test
    fun clockedInPlansBothReminders() {
        val r = pending(at(21, 9), session = at(21, 8)).associate { it.type to it.at }
        assertEquals(mapOf(Type.LONG to at(21, 18), Type.CLOCK_OUT to at(21, 18)), r)
    }

    @Test
    fun lateShiftIsRemindedOnTheNextDay() {
        val r = pending(at(21, 23), session = at(21, 22), config = Config(clockOutAt = LocalTime.of(18, 0)))
        assertEquals(at(22, 18), r.single().at)
    }

    @Test
    fun firedReminderIsNotRepeatedButSnoozeRemindsAgain() {
        val config = Config(clockOutAt = LocalTime.of(18, 0))
        val first = pending(at(21, 18), at(21, 8), config = config).single()
        assertTrue(pending(at(21, 19), at(21, 8), fired = setOf(first.key), config = config).isEmpty())
        val again = pending(at(21, 18), at(21, 8), fired = setOf(first.key), snoozed = mapOf(Type.CLOCK_OUT to at(21, 19)), config = config)
        assertEquals(at(21, 19), again.single().at)
    }

    @Test
    fun oldSnoozeDoesNotApplyToANewSession() {
        val r = pending(at(22, 9), at(22, 8), snoozed = mapOf(Type.LONG to at(21, 20)), config = Config(longHours = 10))
        assertEquals(at(22, 18), r.single().at)
    }

    @Test
    fun clockInOnlyOnWorkdaysWithoutEntries() {
        assertEquals(at(21, 9), pending(at(21, 8), null).single().at)
        // Schon etwas erfasst: erst morgen wieder.
        assertEquals(at(22, 9), pending(at(21, 8), null, tracked = true).single().at)
        // Freitagnachmittag: Montag.
        assertEquals(at(28, 9), pending(at(25, 15), null).single().at)
        // Weit nach der Uhrzeit nicht mehr nachholen.
        assertEquals(at(22, 9), pending(at(21, 12), null).single().at)
    }

    @Test
    fun projectSwitchesCountAsOneSession() {
        val finished = listOf(at(21, 8) to at(21, 10), at(21, 10) to at(21, 12), at(20, 8) to at(20, 9))
        assertEquals(at(21, 8), ReminderRules.sessionStart(at(21, 12), finished))
        assertEquals(at(21, 13), ReminderRules.sessionStart(at(21, 13), finished))
    }
}
