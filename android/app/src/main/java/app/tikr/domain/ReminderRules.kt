package app.tikr.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** Wann die Erinnerungen ans Ein- und Ausstempeln fällig sind (#24). Ohne Android, damit testbar. */
object ReminderRules {
    /** „Weiter“ verschiebt die Erinnerung um eine Stunde. */
    const val SNOOZE_MS = 60 * 60_000L

    /** Später als so lange nach der Uhrzeit wird nicht mehr ans Einstempeln erinnert. */
    const val CLOCK_IN_WINDOW_MS = 2 * 60 * 60_000L

    /** Lücke, bis zu der zwei Einträge (z. B. Projektwechsel) als durchgehend eingestempelt gelten. */
    private const val SAME_SESSION_MS = 60_000L

    enum class Type { LONG, CLOCK_OUT, CLOCK_IN }

    /** [at] kann in der Vergangenheit liegen (sofort fällig). [key] verhindert doppeltes Erinnern. */
    data class Reminder(val type: Type, val at: Long, val key: String)

    data class Config(
        /** Stunden, nach denen „Noch eingestempelt?“ kommt; null = aus. */
        val longHours: Int? = null,
        val clockOutAt: LocalTime? = null,
        val clockInAt: LocalTime? = null,
        val workdays: Set<DayOfWeek> = emptySet(),
        /** Tage ohne Soll (#64): keine Erinnerung ans Kommen. */
        val daysOff: Set<java.time.LocalDate> = emptySet(),
    )

    /** Beginn der laufenden Anwesenheit: direkt aneinander anschließende Einträge zählen zusammen. */
    fun sessionStart(runningStart: Long, finished: List<Pair<Long, Long>>): Long {
        var start = runningStart
        while (true) {
            val before = finished.filter { (s, e) -> s < start && e >= start - SAME_SESSION_MS }.minOfOrNull { it.first }
            start = before ?: return start
        }
    }

    /**
     * Die nächsten noch offenen Erinnerungen, je Art höchstens eine.
     *
     * @param session Beginn der Anwesenheit, null = ausgestempelt
     * @param trackedToday heute gibt es schon einen Eintrag
     * @param snoozed bis wann je Art verschoben wurde
     */
    fun pending(
        now: Long,
        zone: ZoneId,
        config: Config,
        session: Long?,
        trackedToday: Boolean,
        fired: Set<String>,
        snoozed: Map<Type, Long> = emptyMap(),
    ): List<Reminder> = buildList {
        if (session != null) {
            fun add(type: Type, base: Long) {
                val snooze = snoozed[type]?.takeIf { it > session }
                val key = "$type:$session:${snooze ?: 0}"
                if (key !in fired) add(Reminder(type, maxOf(base, snooze ?: 0), key))
            }
            config.longHours?.let { add(Type.LONG, session + it * 60 * 60_000L) }
            config.clockOutAt?.let { time ->
                var day = Instant.ofEpochMilli(session).atZone(zone).toLocalDate()
                // Erst nach der Uhrzeit eingestempelt (z. B. Spätschicht): am nächsten Tag erinnern.
                if (day.atTime(time).atZone(zone).toInstant().toEpochMilli() <= session) day = day.plusDays(1)
                add(Type.CLOCK_OUT, day.atTime(time).atZone(zone).toInstant().toEpochMilli())
            }
        } else {
            val time = config.clockInAt ?: return@buildList
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            for (offset in 0L..7L) {
                val day = today.plusDays(offset)
                if (day.dayOfWeek !in config.workdays || day in config.daysOff) continue
                val at = day.atTime(time).atZone(zone).toInstant().toEpochMilli()
                val key = "${Type.CLOCK_IN}:$day"
                if (key in fired || (offset == 0L && (trackedToday || now > at + CLOCK_IN_WINDOW_MS))) continue
                add(Reminder(Type.CLOCK_IN, at, key))
                break
            }
        }
    }
}
