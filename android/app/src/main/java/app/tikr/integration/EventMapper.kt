package app.tikr.integration

import app.tikr.data.db.EntryWithDetails
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

object EventMapper {
    private val iso = DateTimeFormatter.ISO_OFFSET_DATE_TIME

    fun zone(id: String): ZoneId = runCatching { ZoneId.of(id) }.getOrDefault(ZoneId.systemDefault())

    fun isoAt(epochMs: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(epochMs).atZone(zone).truncatedTo(ChronoUnit.SECONDS).toOffsetDateTime().format(iso)

    fun netSeconds(startMs: Long, endMs: Long, breakSeconds: Long): Long =
        maxOf(0L, (endMs - startMs) / 1000 - breakSeconds)

    fun toEntryDto(d: EntryWithDetails): EntryDto {
        val e = d.entry
        val zone = zone(e.zoneId)
        val project = d.project?.let { p ->
            ProjectDto(
                id = p.project.id,
                name = p.project.name,
                color = "#%06X".format(p.project.color and 0xFFFFFF),
                client = p.client?.let { ClientDto(it.id, it.name) },
                hourlyRate = p.project.hourlyRate,
                externalRef = p.project.externalRef,
            )
        }
        return EntryDto(
            id = e.id,
            start = isoAt(e.startEpochMs, zone),
            end = e.endEpochMs?.let { isoAt(it, zone) },
            timezone = zone.id,
            localDate = Instant.ofEpochMilli(e.startEpochMs).atZone(zone).toLocalDate().toString(),
            breakSeconds = e.breakSeconds,
            durationSeconds = e.endEpochMs?.let { netSeconds(e.startEpochMs, it, e.breakSeconds) },
            running = e.endEpochMs == null,
            paused = e.endEpochMs == null && e.pauseStartedAtMs != null,
            billable = e.billable,
            note = e.note,
            tags = d.tags.map { it.name }.sorted(),
            project = project,
            createdAt = isoAt(e.createdAt, zone),
            updatedAt = isoAt(e.updatedAt, zone),
            orderLine = e.orderLine,
            timeType = e.timeType,
            sendToTMetric = e.sendToTMetric,
            breaks = e.breaks.map { BreakDto(isoAt(it.startMs, zone), isoAt(it.endMs, zone)) },
        )
    }

    /** Für Löschmeldungen an abgewählte Ziele (#55): ohne Projekt, Notiz und Tags. */
    fun EntryDto.withoutContent() = copy(project = null, note = "", tags = emptyList(), orderLine = null, timeType = null)

    fun toEvent(
        type: EventType,
        eventId: String,
        entry: EntryDto?,
        nowMs: Long,
        deviceId: String,
        appVersion: String,
    ) = EventDto(
        eventId = eventId,
        event = type.wire,
        occurredAt = isoAt(nowMs, ZoneId.systemDefault()),
        deviceId = deviceId,
        appVersion = appVersion,
        entry = entry,
    )
}
