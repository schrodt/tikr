package app.tikr.nextcloud

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** Ein Termin (bzw. ein Vorkommen eines Serientermins) aus einer iCalendar-Datei. */
data class CalendarEvent(
    val uid: String,
    /** Beginn des Vorkommens bei Serienterminen (RECURRENCE-ID), sonst leer. */
    val recurrenceId: String = "",
    val title: String = "",
    val location: String = "",
    val description: String = "",
    val categories: List<String> = emptyList(),
    val startEpochMs: Long,
    val endEpochMs: Long,
    val allDay: Boolean = false,
    /** STATUS, z. B. CONFIRMED, TENTATIVE, CANCELLED. */
    val status: String = "",
    /** true, wenn der Termin in der Verfügbarkeit als „frei“ gilt (TRANSP:TRANSPARENT). */
    val free: Boolean = false,
    /** E-Mail-Adressen (klein geschrieben) der Teilnehmer, die abgesagt haben. */
    val declinedBy: Set<String> = emptySet(),
    /** true, wenn das eigene Konto die Einladung abgelehnt hat (Gerätekalender). */
    val declinedBySelf: Boolean = false,
)

/** Minimaler iCalendar-Leser (RFC 5545) für VEVENT-Komponenten. */
object IcsParser {
    private val dateTime = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss")
    private val date = DateTimeFormatter.ofPattern("yyyyMMdd")

    private data class Prop(val name: String, val params: Map<String, String>, val value: String)

    fun parse(ics: String, defaultZone: ZoneId = ZoneId.systemDefault()): List<CalendarEvent> {
        val lines = unfold(ics)
        val out = mutableListOf<CalendarEvent>()
        var current: MutableList<Prop>? = null
        var depth = 0
        for (line in lines) {
            val upper = line.uppercase()
            when {
                upper == "BEGIN:VEVENT" -> { current = mutableListOf(); depth = 0 }
                current != null && upper.startsWith("BEGIN:") -> depth++ // z. B. VALARM
                current != null && upper.startsWith("END:") && depth > 0 -> depth--
                upper == "END:VEVENT" -> { current?.let { toEvent(it, defaultZone)?.let(out::add) }; current = null }
                current != null && depth == 0 -> parseLine(line)?.let(current::add)
            }
        }
        return out
    }

    private fun toEvent(props: List<Prop>, zone: ZoneId): CalendarEvent? {
        fun first(name: String) = props.firstOrNull { it.name == name }
        val uid = first("UID")?.value ?: return null
        val startProp = first("DTSTART") ?: return null
        val allDay = isDate(startProp)
        val start = toInstant(startProp, zone) ?: return null
        val end = first("DTEND")?.let { toInstant(it, zone) }
            ?: first("DURATION")?.let { d -> parseDuration(d.value)?.let { start + it.toMillis() } }
            ?: if (allDay) start + Duration.ofDays(1).toMillis() else start
        return CalendarEvent(
            uid = uid,
            recurrenceId = first("RECURRENCE-ID")?.value.orEmpty(),
            title = first("SUMMARY")?.value?.let(::unescape).orEmpty().trim(),
            location = first("LOCATION")?.value?.let(::unescape).orEmpty().trim(),
            description = first("DESCRIPTION")?.value?.let(::unescape).orEmpty().trim(),
            categories = props.filter { it.name == "CATEGORIES" }
                .flatMap { splitList(it.value) }.map { unescape(it).trim() }.filter { it.isNotEmpty() },
            startEpochMs = start,
            endEpochMs = end,
            allDay = allDay,
            status = first("STATUS")?.value.orEmpty().uppercase(),
            free = first("TRANSP")?.value.equals("TRANSPARENT", ignoreCase = true),
            declinedBy = props.filter { it.name == "ATTENDEE" && it.params["PARTSTAT"].equals("DECLINED", true) }
                .map { it.value.removePrefix("mailto:").removePrefix("MAILTO:").lowercase() }.toSet(),
        )
    }

    private fun isDate(p: Prop) = p.params["VALUE"].equals("DATE", true) || (p.value.length == 8 && 'T' !in p.value)

    private fun toInstant(p: Prop, zone: ZoneId): Long? = runCatching {
        val v = p.value.trim()
        if (isDate(p)) {
            LocalDate.parse(v.take(8), date).atStartOfDay(zone).toInstant().toEpochMilli()
        } else if (v.endsWith("Z")) {
            LocalDateTime.parse(v.dropLast(1).take(15), dateTime).toInstant(ZoneOffset.UTC).toEpochMilli()
        } else {
            val z = p.params["TZID"]?.let { id -> runCatching { ZoneId.of(id.trim('"')) }.getOrNull() } ?: zone
            LocalDateTime.parse(v.take(15), dateTime).atZone(z).toInstant().toEpochMilli()
        }
    }.getOrNull()

    /** ISO-8601-Dauer wie P1D, PT1H30M oder P2W (Wochen kennt [Duration.parse] nicht). */
    fun parseDuration(v: String): Duration? = runCatching {
        val s = v.trim()
        val negative = s.startsWith("-")
        val body = s.trimStart('+', '-')
        val d = Regex("^P(\\d+)W$").find(body)?.let { Duration.ofDays(it.groupValues[1].toLong() * 7) }
            ?: Duration.parse(body)
        if (negative) d.negated() else d
    }.getOrNull()

    private fun unfold(ics: String): List<String> {
        val out = mutableListOf<StringBuilder>()
        for (raw in ics.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
            if ((raw.startsWith(" ") || raw.startsWith("\t")) && out.isNotEmpty()) out.last().append(raw.substring(1))
            else if (raw.isNotEmpty()) out += StringBuilder(raw)
        }
        return out.map { it.toString() }
    }

    private fun parseLine(line: String): Prop? {
        // Doppelpunkt außerhalb von Anführungszeichen trennt Name/Parameter vom Wert.
        var quoted = false
        var colon = -1
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') quoted = !quoted
            if (c == ':' && !quoted) { colon = i; break }
        }
        if (colon < 0) return null
        val head = line.substring(0, colon)
        val parts = head.split(';')
        val params = parts.drop(1).mapNotNull { p ->
            val eq = p.indexOf('=')
            if (eq < 0) null else p.substring(0, eq).uppercase() to p.substring(eq + 1).trim('"')
        }.toMap()
        return Prop(parts[0].uppercase(), params, line.substring(colon + 1))
    }

    private fun splitList(v: String): List<String> {
        val out = mutableListOf<String>()
        val sb = StringBuilder()
        var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '\\' && i + 1 < v.length) { sb.append(c).append(v[i + 1]); i += 2; continue }
            if (c == ',') { out += sb.toString(); sb.clear() } else sb.append(c)
            i++
        }
        out += sb.toString()
        return out
    }

    fun unescape(v: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < v.length) {
            val c = v[i]
            if (c == '\\' && i + 1 < v.length) {
                when (val n = v[i + 1]) {
                    'n', 'N' -> sb.append('\n')
                    else -> sb.append(n)
                }
                i += 2
            } else {
                sb.append(c); i++
            }
        }
        return sb.toString()
    }
}
