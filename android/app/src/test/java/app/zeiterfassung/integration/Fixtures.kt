package app.zeiterfassung.integration

object Fixtures {
    fun entry(
        end: String? = "2026-12-01T10:00:00+01:00",
        duration: Long? = 6600,
        note: String = "Konzept \"Startseite\"; Teil 1",
    ) = EntryDto(
        id = "e1",
        start = "2026-12-01T08:00:00+01:00",
        end = end,
        timezone = "Europe/Berlin",
        localDate = "2026-12-01",
        breakSeconds = 600,
        durationSeconds = duration,
        running = end == null,
        billable = true,
        note = note,
        tags = listOf("Meeting", "Remote"),
        project = ProjectDto("p1", "Website", "#1F5F8B", ClientDto("c1", "Kunde A"), 90.0, "JIRA-42"),
        createdAt = "2026-12-01T08:00:00+01:00",
        updatedAt = "2026-12-01T10:00:00+01:00",
    )

    fun event(type: EventType = EventType.ENTRY_CREATED, entry: EntryDto? = entry()) = EventDto(
        eventId = "ev1",
        event = type.wire,
        occurredAt = "2026-12-01T10:00:00+01:00",
        deviceId = "dev1",
        appVersion = "1.0.0",
        entry = entry,
    )
}
