package app.tikr.domain

import app.tikr.data.db.BreakPeriod
import app.tikr.data.db.TimeEntryEntity

/** Pausenregeln nach § 4 Arbeitszeitgesetz. */
object LegalBreaks {
    private const val H6 = 6 * 3600L
    private const val H9 = 9 * 3600L
    private const val M30 = 30 * 60L
    private const val M45 = 45 * 60L

    /**
     * Mindestpause in Sekunden für eine Anwesenheit von [grossSeconds]:
     * mehr als 6 h Arbeit → 30 min, mehr als 9 h Arbeit → 45 min. Die Pause muss nur so lang sein,
     * dass die Arbeitszeit die Schwelle nicht überschreitet (6:20 h Anwesenheit → 20 min).
     */
    fun requiredSeconds(grossSeconds: Long): Long = when {
        grossSeconds <= H6 -> 0
        grossSeconds - M30 <= H9 -> minOf(M30, grossSeconds - H6)
        else -> minOf(M45, grossSeconds - H9)
    }

    /** Pause auf das gesetzliche Minimum anheben, falls weniger erfasst wurde. */
    fun apply(grossSeconds: Long, recordedBreakSeconds: Long): Long =
        maxOf(recordedBreakSeconds, requiredSeconds(grossSeconds))
}

/**
 * Gestempelte Pausen, die zu Beginn, Ende und Gesamtpause passen (#45): nur Pausen innerhalb des
 * Eintrags, ohne Überschneidung und zusammen nicht länger als [breakSeconds]. Passt das nicht (z. B. weil
 * die Pause von Hand verkürzt wurde), gibt es keine Uhrzeiten mehr – die Pause gilt dann nur als Dauer.
 */
fun validBreaks(breaks: List<BreakPeriod>, startMs: Long, endMs: Long?, breakSeconds: Long): List<BreakPeriod> {
    val inside = breaks
        .filter { it.endMs > it.startMs && it.startMs >= startMs && (endMs == null || it.endMs <= endMs) }
        .sortedBy { it.startMs }
    if (inside.zipWithNext().any { (a, b) -> b.startMs < a.endMs }) return emptyList()
    return if (inside.sumOf { it.seconds } <= breakSeconds) inside else emptyList()
}

/** Pause inklusive einer gerade laufenden Pause. */
fun TimeEntryEntity.effectiveBreakSeconds(now: Long): Long =
    breakSeconds + (pauseStartedAtMs?.let { maxOf(0L, ((endEpochMs ?: now) - it) / 1000) } ?: 0L)

/** Nettoarbeitszeit in Sekunden; laufende Einträge bis [now]. */
fun TimeEntryEntity.netSeconds(now: Long): Long =
    maxOf(0L, ((endEpochMs ?: now) - startEpochMs) / 1000 - effectiveBreakSeconds(now))
