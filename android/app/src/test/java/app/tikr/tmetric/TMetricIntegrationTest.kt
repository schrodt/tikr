package app.tikr.tmetric

import androidx.test.core.app.ApplicationProvider
import app.tikr.data.EntryDraft
import app.tikr.data.db.BreakPeriod
import app.tikr.data.db.ConnectorEntity
import app.tikr.integration.ConnectorFactory
import app.tikr.integration.ConnectorType
import app.tikr.integration.DeliveryEngine
import app.tikr.integration.PayloadJson
import app.tikr.integration.Targets
import app.tikr.integration.EntryDto
import app.tikr.integration.EventDto
import app.tikr.integration.EventType
import app.tikr.integration.DeliveryResult
import app.tikr.ui.TestApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Läuft gegen ein echtes TMetric-Konto, NUR ein Testkonto verwenden: der Test schreibt und löscht
 * Einträge im November 2025. Token über TMETRIC_TOKEN (oder einen Proxy, der es einsetzt);
 * ohne erreichbares Konto wird der Test übersprungen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class TMetricIntegrationTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val token = System.getenv("TMETRIC_TOKEN") ?: "proxy-injected"
    private val client = TMetricClient(ConnectorFactory.sharedHttpClient, token)
    private val zone = ZoneId.of("Europe/Berlin")
    private val days = listOf(LocalDate.of(2025, 11, 3), LocalDate.of(2025, 11, 4), LocalDate.of(2025, 11, 5), LocalDate.of(2025, 11, 6), LocalDate.of(2025, 11, 7))
    private var accountId = 0L

    @Before fun requireAccount() {
        val user = runCatching { runBlocking { client.user() } }.getOrNull()
        assumeTrue("Kein TMetric-Konto erreichbar", user != null)
        accountId = user!!.activeAccountId
        cleanup()
    }

    @After fun cleanup() {
        if (accountId == 0L) return
        runBlocking { days.forEach { d -> client.entries(accountId, d).forEach { client.delete(accountId, it.id) } } }
    }

    private fun ms(t: String) = LocalDateTime.parse(t).atZone(zone).toInstant().toEpochMilli()

    private suspend fun remote(day: LocalDate) =
        client.entries(accountId, day).sortedBy { it.start }.map { "${it.start.toLocalTime()}-${it.end?.toLocalTime()} ${it.note}" }

    private suspend fun drain() {
        val engine = DeliveryEngine(app.container.database.integrationDao(), { ConnectorFactory.create(app, it) })
        repeat(3) { if (engine.runOnce() == null) return }
        val pending = app.container.database.integrationDao().getPending()
        error("Zustellung offen: " + pending.map { it.delivery.lastError })
    }

    @Test
    fun createUpdateSplitAndDelete() = runBlocking {
        val repo = app.container.repository
        val tmProject = client.projects(accountId).first()
        val project = repo.findOrCreateProject(tmProject.name) // gleicher Name → automatische Zuordnung
        repo.saveConnector(
            ConnectorEntity(
                id = "tm", name = "TMetric", type = ConnectorType.TMETRIC.name,
                configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), TMetricConfig(token, accountId, "Test")),
                eventFilter = "timer.stopped,entry.created,entry.updated,entry.deleted", createdAt = 0,
            ),
        )

        // Anlegen mit Pause und Tag
        val id = repo.saveEntry(
            EntryDraft(projectId = project.id, startEpochMs = ms("2025-11-03T08:00:00"), endEpochMs = ms("2025-11-03T12:30:00"),
                breakSeconds = 30 * 60, note = "tikr-Test", tagNames = listOf("tikr-test")),
        )
        drain()
        assertEquals(listOf("08:00-12:00 tikr-Test"), remote(days[0]))
        val created = client.entries(accountId, days[0]).single()
        assertTrue(created.note == "tikr-Test")

        // Ein Eintrag, der in TMetric schon daneben liegt, bleibt unberührt
        client.create(accountId, Slot("2025-11-03T13:00:00", "2025-11-03T14:00:00"), "fremd", null, emptyList(), false)

        // Zeit ändern: alter Zeitraum verschwindet, neuer entsteht
        repo.saveEntry(
            EntryDraft(id = id, projectId = project.id, startEpochMs = ms("2025-11-03T09:00:00"), endEpochMs = ms("2025-11-03T11:00:00"),
                note = "tikr-Test geändert"),
        )
        drain()
        assertEquals(listOf("09:00-11:00 tikr-Test geändert", "13:00-14:00 fremd"), remote(days[0]))

        // Über Mitternacht: zwei Stücke
        val night = repo.saveEntry(
            EntryDraft(startEpochMs = ms("2025-11-04T23:00:00"), endEpochMs = ms("2025-11-05T01:00:00"), note = "Nachtschicht"),
        )
        drain()
        assertEquals(listOf("23:00-23:59 Nachtschicht"), remote(days[1]))
        assertEquals(listOf("00:00-01:00 Nachtschicht"), remote(days[2]))

        // Löschen räumt genau die eigenen Zeiträume ab
        repo.deleteEntry(id)
        repo.deleteEntry(night)
        drain()
        assertEquals(listOf("13:00-14:00 fremd"), remote(days[0]))
        assertTrue(remote(days[1]).isEmpty())
        assertTrue(remote(days[2]).isEmpty())
    }

    /** #45: Gestempelte Pausen liegen in TMetric an ihrer echten Stelle, der Rest geht vom Ende ab. */
    @Test
    fun stampedBreaksAreGaps() = runBlocking {
        val repo = app.container.repository
        saveConfig(TMetricConfig(token, accountId, "Test"))
        val id = repo.saveEntry(
            EntryDraft(startEpochMs = ms("2025-11-06T08:00:00"), endEpochMs = ms("2025-11-06T17:00:00"), breakSeconds = 45 * 60,
                note = "tikr-Pause", breaks = listOf(BreakPeriod(ms("2025-11-06T12:00:00"), ms("2025-11-06T12:30:00")))),
        )
        drain()
        assertEquals(listOf("08:00-12:00 tikr-Pause", "12:30-16:45 tikr-Pause"), remote(days[3]))

        // Pause von Hand verkürzt: Uhrzeit entfällt, Pause wieder vom Ende
        repo.saveEntry(
            EntryDraft(id = id, startEpochMs = ms("2025-11-06T08:00:00"), endEpochMs = ms("2025-11-06T17:00:00"), breakSeconds = 15 * 60,
                note = "tikr-Pause"),
        )
        drain()
        assertEquals(listOf("08:00-16:45 tikr-Pause"), remote(days[3]))

        repo.deleteEntry(id)
        drain()
        assertTrue(remote(days[3]).isEmpty())
    }

    /** Wie in den Einstellungen: speichern und jede Rückfrage bejahen (dort entfernen bzw. auch vorhandene). */
    private suspend fun changeConfig(config: TMetricConfig) {
        val repo = app.container.repository
        val old = repo.getConnector("tm")!!
        val next = Targets.reconcile(old, old.copy(configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), config)))
        repo.applyTargetChange(listOf(next), repo.planTargetChange(old, next))
    }

    private suspend fun saveConfig(config: TMetricConfig) = app.container.repository.saveConnector(
        ConnectorEntity(
            id = "tm", name = "TMetric", type = ConnectorType.TMETRIC.name,
            configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), config),
            eventFilter = "timer.stopped,entry.created,entry.updated,entry.deleted", createdAt = 0,
        ),
    )

    @Test
    fun excludeByProjectAndEntryAndApplyChangesLater() = runBlocking {
        val repo = app.container.repository
        val work = repo.findOrCreateProject(client.projects(accountId).first().name)
        val private = repo.findOrCreateProject("tikr privat")
        val base = TMetricConfig(token, accountId, "Test")
        var config = base.copy(excludedProjects = setOf(private.id), sendWithoutProject = false)
        saveConfig(config)
        val d6 = days[3]
        val d7 = days[4]

        fun draft(id: String?, projectId: String?, from: String, to: String, note: String, send: Boolean? = null, set: Boolean = false) =
            EntryDraft(id = id, projectId = projectId, startEpochMs = ms(from), endEpochMs = ms(to), note = note,
                sendToTMetric = send, setSendToTMetric = set)

        val a = repo.saveEntry(draft(null, work.id, "2025-11-06T08:00:00", "2025-11-06T09:00:00", "A Arbeit"))
        val b = repo.saveEntry(draft(null, private.id, "2025-11-06T10:00:00", "2025-11-06T11:00:00", "B privat"))
        repo.saveEntry(draft(null, null, "2025-11-06T12:00:00", "2025-11-06T13:00:00", "C ohne Projekt"))
        repo.saveEntry(draft(null, work.id, "2025-11-06T14:00:00", "2025-11-06T15:00:00", "D ausgenommen", send = false, set = true))
        drain()
        assertEquals(listOf("08:00-09:00 A Arbeit"), remote(d6))

        // Eintrag nachträglich ausschließen → in TMetric entfernt; ausgeschlossenes Projekt per Eintrag einschließen → übertragen
        repo.saveEntry(draft(a, work.id, "2025-11-06T08:00:00", "2025-11-06T09:00:00", "A Arbeit", send = false, set = true))
        repo.saveEntry(draft(b, private.id, "2025-11-06T10:00:00", "2025-11-06T11:00:00", "B privat", send = true, set = true))
        drain()
        assertEquals(listOf("10:00-11:00 tikr privat: B privat"), remote(d6))

        // Bearbeiten ohne Angabe behält die Einstellung des Eintrags
        repo.saveEntry(draft(a, work.id, "2025-11-06T08:00:00", "2025-11-06T09:00:00", "A Arbeit bearbeitet"))
        drain()
        assertEquals(false, repo.getEntry(a)!!.entry.sendToTMetric)
        assertEquals(listOf("10:00-11:00 tikr privat: B privat"), remote(d6))

        // Vorgaben ändern: privat und ohne Projekt einschließen → nachgeliefert
        val e = repo.saveEntry(draft(null, work.id, "2025-11-07T09:00:00", "2025-11-07T10:00:00", "E Arbeit"))
        val old = config
        config = base.copy(excludedProjects = emptySet(), sendWithoutProject = true)
        assertEquals(setOf(private.id, null), config.changedProjects(old))
        changeConfig(config)
        drain()
        assertEquals(listOf("10:00-11:00 tikr privat: B privat", "12:00-13:00 C ohne Projekt"), remote(d6))
        assertEquals(listOf("09:00-10:00 E Arbeit"), remote(d7))

        // Arbeitsprojekt ausschließen → bereits Übertragenes verschwindet, eigene Ausnahmen bleiben
        val before = config
        config = base.copy(excludedProjects = setOf(work.id))
        assertEquals(setOf(work.id), config.changedProjects(before))
        changeConfig(config)
        drain()
        assertTrue(remote(d7).isEmpty())
        assertEquals(listOf("10:00-11:00 tikr privat: B privat", "12:00-13:00 C ohne Projekt"), remote(d6))
        assertNotNull(repo.getEntry(e))

        // Projekte ohne Gegenstück nicht übertragen: „tikr privat“ hat keins, B hat aber eine eigene Einstellung
        // (senden) und bleibt; ein neuer Eintrag F ohne eigene Einstellung wird nicht übertragen.
        val f = repo.saveEntry(draft(null, private.id, "2025-11-07T11:00:00", "2025-11-07T12:00:00", "F privat"))
        drain()
        assertEquals(listOf("11:00-12:00 tikr privat: F privat"), remote(d7))
        val before2 = config
        config = config.copy(sendUnmatched = false)
        saveConfig(config)
        val unmatched = config.withUnmatched(repo.observeProjects().first(), client.projects(accountId))
        assertEquals(setOf(private.id), unmatched.unmatched)
        repo.resendProjects("tm", unmatched.changedProjects(before2.withUnmatched(repo.observeProjects().first(), client.projects(accountId))), fromMs = 0)
        drain()
        assertTrue(remote(d7).isEmpty())
        assertEquals(listOf("10:00-11:00 tikr privat: B privat", "12:00-13:00 C ohne Projekt"), remote(d6))

        // Zuordnung im Projekt-Dialog: „tikr privat“ einem TMetric-Projekt zuordnen → bereits übertragene Einträge
        // (B) wandern ins Projekt, der Name verschwindet aus der Notiz. Ältere, nie übertragene (F, über 30 Tage
        // alt) werden wie bei anderen Regeländerungen nicht nachgeliefert.
        val target = client.projects(accountId).first()
        repo.setTMetricChoice(private.id, target.id)
        drain()
        assertEquals(listOf("10:00-11:00 B privat", "12:00-13:00 C ohne Projekt"), remote(d6))
        assertEquals(target.id, client.entries(accountId, d6).first { it.note == "B privat" }.project?.id)
        assertTrue(remote(d7).isEmpty())
        assertNotNull(repo.getEntry(f))
    }

    /**
     * Laufender Timer: läuft in TMetric mit, Pause beendet ihn dort, Stopp ersetzt alles durch den
     * fertigen Eintrag. Läuft HEUTE in einem Zeitfenster der letzten Minuten (laufende Timer in der
     * Vergangenheit würden in TMetric alles bis jetzt überschreiben) und nur, wenn dort nichts liegt.
     */
    @Test
    fun runningTimerPauseAndStop() = runBlocking {
        // Legt laufende Timer im Testkonto an; nicht laufen lassen, während jemand das Konto benutzt.
        assumeTrue("Laufende Timer abgeschaltet", System.getenv("TIKR_SKIP_LIVE_TIMERS") != "1")
        val tz = ZoneId.of(client.user().timeZone.ifBlank { "Europe/Berlin" })
        val now = java.time.ZonedDateTime.now(tz).truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
        val base = now.minusMinutes(6)
        assumeTrue("Zu kurz nach Mitternacht", base.toLocalDate() == now.toLocalDate())
        val today = now.toLocalDate()
        val busy = client.entries(accountId, today).filter { it.end == null || it.end!!.isAfter(base.toLocalDateTime().minusMinutes(1)) }
        assumeTrue("Zeitfenster in TMetric nicht frei: $busy", busy.isEmpty())

        fun at(min: Long) = base.plusMinutes(min)
        fun iso(t: java.time.ZonedDateTime) = t.toOffsetDateTime().toString()
        fun hm(min: Long) = at(min).toLocalTime().toString()
        var clockMs = at(0).toInstant().toEpochMilli()
        val links = app.container.database.integrationDao()
        val connector = TMetricConnector("tm-run", TMetricConfig(token, accountId, "Test", timeZone = tz.id),
            ConnectorFactory.sharedHttpClient, links, clock = { clockMs })
        fun entry(end: Long?, breakMin: Long, paused: Boolean, note: String) = EntryDto(
            id = "run-1", start = iso(at(0)), end = end?.let { iso(at(it)) }, timezone = tz.id, localDate = today.toString(),
            breakSeconds = breakMin * 60, durationSeconds = null, running = end == null, paused = paused, billable = false,
            note = note, tags = emptyList(), project = null, createdAt = iso(at(0)), updatedAt = iso(at(0)),
        )
        suspend fun send(type: EventType, atMin: Long, e: EntryDto) {
            clockMs = at(atMin).toInstant().toEpochMilli()
            val r = connector.deliver(EventDto(eventId = java.util.UUID.randomUUID().toString(), event = type.wire,
                occurredAt = iso(at(atMin)), deviceId = "t", appVersion = "t", entry = e))
            assertEquals(DeliveryResult.Success, r)
        }
        suspend fun mine() = client.entries(accountId, today).filter { !it.start.isBefore(base.toLocalDateTime()) }
            .sortedBy { it.start }.map { "${it.start.toLocalTime()}-${it.end?.toLocalTime() ?: "läuft"} ${it.note}" }

        try {
            send(EventType.TIMER_STARTED, 0, entry(null, 0, false, "tikr-Lauf"))
            assertEquals(listOf("${hm(0)}-läuft tikr-Lauf"), mine())

            send(EventType.ENTRY_UPDATED, 1, entry(null, 0, false, "tikr-Lauf geändert"))
            assertEquals(listOf("${hm(0)}-läuft tikr-Lauf geändert"), mine())

            send(EventType.PAUSE_STARTED, 2, entry(null, 0, true, "tikr-Lauf geändert"))
            assertEquals(listOf("${hm(0)}-${hm(2)} tikr-Lauf geändert"), mine())

            send(EventType.PAUSE_ENDED, 3, entry(null, 1, false, "tikr-Lauf geändert"))
            assertEquals(listOf("${hm(0)}-${hm(2)} tikr-Lauf geändert", "${hm(3)}-läuft tikr-Lauf geändert"), mine())

            send(EventType.TIMER_STOPPED, 5, entry(5, 1, false, "tikr-Lauf geändert"))
            assertEquals(listOf("${hm(0)}-${hm(4)} tikr-Lauf geändert"), mine())

            // Verspätet zugestelltes Startereignis: kein Timer in TMetric
            val late = entry(null, 0, false, "tikr-spät").copy(id = "run-2", start = iso(at(5)))
            clockMs = at(25).toInstant().toEpochMilli()
            val r = connector.deliver(EventDto(eventId = "late", event = "timer.started",
                occurredAt = iso(at(5)), deviceId = "t", appVersion = "t", entry = late))
            assertEquals(DeliveryResult.Success, r)
            assertEquals(listOf("${hm(0)}-${hm(4)} tikr-Lauf geändert"), mine())

            send(EventType.ENTRY_DELETED, 6, entry(5, 1, false, ""))
            assertTrue(mine().isEmpty())
        } finally {
            client.entries(accountId, today)
                .filter { it.note.startsWith("tikr-Lauf") || it.note.startsWith("tikr-spät") }
                .forEach { client.delete(accountId, it.id) }
        }
    }

    /** „Timer aus TMetric übernehmen“: Start, Änderung und Stopp in TMetric kommen in tikr an, ohne Schleife. */
    @Test
    fun pullTimerFromTMetric() = runBlocking {
        // Legt laufende Timer im Testkonto an; nicht laufen lassen, während jemand das Konto benutzt.
        assumeTrue("Laufende Timer abgeschaltet", System.getenv("TIKR_SKIP_LIVE_TIMERS") != "1")
        val tz = ZoneId.of(client.user().timeZone.ifBlank { "Europe/Berlin" })
        val now = java.time.ZonedDateTime.now(tz).truncatedTo(java.time.temporal.ChronoUnit.MINUTES)
        val base = now.minusMinutes(4).toLocalDateTime()
        assumeTrue("Zu kurz nach Mitternacht", base.toLocalDate() == now.toLocalDate())
        val today = now.toLocalDate()
        val busy = client.entries(accountId, today).filter { it.end == null || it.end!!.isAfter(base.minusMinutes(1)) }
        assumeTrue("Zeitfenster in TMetric nicht frei: $busy", busy.isEmpty())

        val repo = app.container.repository
        val pull = app.container.tmetricPull
        val tmProject = client.projects(accountId).first()
        saveConfig(TMetricConfig(token, accountId, "Test", timeZone = tz.id, pullTimer = true))
        suspend fun mine() = client.entries(accountId, today).filter { it.note.startsWith("tikr-pull") }
            .sortedBy { it.start }.map { "${it.start.toLocalTime()}-${it.end?.toLocalTime() ?: "läuft"} ${it.note}" }
        fun hm(t: LocalDateTime) = t.toLocalTime().toString()
        try {
            // 1. In TMetric gestartet → tikr startet mit gleicher Startzeit und gleichem Projekt
            client.startTimer(accountId, Slot.of(base, base).start, "tikr-pull Start", tmProject.id, emptyList(), true)
            assertEquals(TMetricTimerPull.Action.STARTED, pull.runOnce())
            val running = repo.getRunning()!!
            assertEquals(base.atZone(tz).toInstant().toEpochMilli(), running.startEpochMs)
            assertEquals("tikr-pull Start", running.note)
            assertEquals(tmProject.name, repo.getEntry(running.id)!!.project!!.project.name)

            // Übertragung erkennt den Timer wieder (kein zweiter), erneutes Abfragen ändert nichts
            drain()
            assertEquals(listOf("${hm(base)}-läuft tikr-pull Start"), mine())
            assertEquals(TMetricTimerPull.Action.NONE, pull.runOnce())

            // 2. Notiz in TMetric geändert → in tikr nachgezogen
            val r = client.entries(accountId, today).single { it.end == null }
            client.update(accountId, r.id, Slot.of(base, base).start, null, "tikr-pull geändert", tmProject.id, emptyList(), true)
            assertEquals(TMetricTimerPull.Action.UPDATED, pull.runOnce())
            assertEquals("tikr-pull geändert", repo.getRunning()!!.note)
            drain()

            // 3. In TMetric gestoppt → tikr stoppt zur selben Zeit
            val stopAt = base.plusMinutes(2)
            val r2 = client.entries(accountId, today).single { it.end == null }
            client.update(accountId, r2.id, Slot.of(base, base).start, Slot.of(stopAt, stopAt).start, "tikr-pull geändert", tmProject.id, emptyList(), true)
            assertEquals(TMetricTimerPull.Action.STOPPED, pull.runOnce())
            assertEquals(null, repo.getRunning())
            val stopped = repo.getEntry(running.id)!!.entry
            assertEquals(stopAt.atZone(tz).toInstant().toEpochMilli(), stopped.endEpochMs)
            drain()
            assertEquals(listOf("${hm(base)}-${hm(stopAt)} tikr-pull geändert"), mine())
            assertEquals(TMetricTimerPull.Action.NONE, pull.runOnce())

            // 4. In tikr gestartet → läuft in TMetric, wird aber nicht als neuer Timer zurückgeholt
            val own = repo.startTimer(projectId = null, note = "tikr-pull eigener")
            assertEquals(TMetricTimerPull.Action.WAITING, pull.runOnce())
            drain()
            assertTrue(mine().last().endsWith("läuft tikr-pull eigener"))
            assertEquals(TMetricTimerPull.Action.NONE, pull.runOnce())
            assertEquals(own, repo.getRunning()!!.id)
            repo.stopTimer()
            drain()
            assertTrue(client.entries(accountId, today).none { it.end == null })
        } finally {
            client.entries(accountId, today).filter { it.note.startsWith("tikr-pull") }.forEach { client.delete(accountId, it.id) }
        }
    }
}
