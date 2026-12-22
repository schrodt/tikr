package app.tikr.data

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.TimeEntryEntity
import app.tikr.data.db.BreakPeriod
import app.tikr.sync.SyncMerge
import app.tikr.data.db.ClientEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = app.tikr.ui.TestApp::class)
class RepositoryTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()

    @get:Rule
    val migrations = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private lateinit var store: SettingsStore

    private fun repo(clock: () -> Long): Pair<TimeRepository, AppDatabase> {
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        store = SettingsStore(ctx)
        return TimeRepository(db, store, "test", {}, clock) to db
    }

    @Test
    fun shortEntriesAreDiscarded() = runBlocking {
        var now = 0L
        val (r, _) = repo { now }
        val discarded = mutableListOf<String>()
        val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined).launch {
            r.discardedShort.collect { discarded += it }
        }
        // Nach 30 s gewechselt: der erste Abschnitt ist zu kurz und verschwindet.
        val a = r.startTimer(null, note = "versehentlich")
        now = 30_000L
        val b = r.startTimer(null, note = "richtig")
        assertNull(r.getEntry(a))
        assertEquals(listOf(a), discarded)
        // 2 min später gestoppt: bleibt.
        now += 120_000L
        r.stopTimer()
        assertEquals(120_000L, r.getEntry(b)!!.entry.endEpochMs!! - r.getEntry(b)!!.entry.startEpochMs)
        // Pause zählt nicht: 3 min mit 2,5 min Pause = 30 s netto → verworfen.
        r.settingsOff()
        val c = r.startTimer(null)
        now += 30_000L
        r.togglePause()
        now += 150_000L
        r.stopTimer()
        assertNull(r.getEntry(c))

        // Eigene Mindestdauer aus den Einstellungen: 5 min.
        store.update { it.copy(minEntryMinutes = 5) }
        val d = r.startTimer(null)
        now += 4 * 60_000L
        r.stopTimer()
        assertNull(r.getEntry(d))
        val e = r.startTimer(null)
        now += 5 * 60_000L
        r.stopTimer()
        assertEquals(5 * 60_000L, r.getEntry(e)!!.entry.endEpochMs!! - r.getEntry(e)!!.entry.startEpochMs)

        // 0 = nie verwerfen, auch 5 Sekunden bleiben.
        store.update { it.copy(minEntryMinutes = 0) }
        val f = r.startTimer(null)
        now += 5_000L
        r.stopTimer()
        assertEquals(5_000L, r.getEntry(f)!!.entry.endEpochMs!! - r.getEntry(f)!!.entry.startEpochMs)
        assertEquals(listOf(a, c, d), discarded)
        job.cancel()
    }

    @Test
    fun pauseAndLegalBreak() = runBlocking {
        var now = 0L
        val (r, _) = repo { now }
        val id = r.startTimer(null)
        now = 2 * 3600_000L
        assertEquals(true, r.togglePause())
        now += 10 * 60_000L
        assertEquals(false, r.togglePause())
        now = 8 * 3600_000L
        r.stopTimer()
        val e = r.getEntry(id)!!.entry
        assertNull(e.pauseStartedAtMs)
        assertEquals(30 * 60L, e.breakSeconds) // 10 min erfasst, auf gesetzliche 30 min ergänzt
        // Die gestempelte Pause behält ihre Uhrzeit, die gesetzliche Ergänzung hat keine.
        assertEquals(listOf(BreakPeriod(2 * 3600_000L, 2 * 3600_000L + 10 * 60_000L)), e.breaks)
    }

    @Test
    fun breakPeriodsAreRecordedAndKeptWhenEditing() = runBlocking {
        var now = 0L
        val (r, _) = repo { now }
        r.settingsOff()
        val id = r.startTimer(null)
        now = 3600_000L; r.togglePause()
        now += 20 * 60_000L; r.togglePause()
        now = 3 * 3600_000L; r.togglePause()
        now += 10 * 60_000L; r.stopTimer() // Ende während der Pause
        val e = r.getEntry(id)!!.entry
        assertEquals(30 * 60L, e.breakSeconds)
        assertEquals(
            listOf(BreakPeriod(3600_000L, 3600_000L + 20 * 60_000L), BreakPeriod(3 * 3600_000L, 3 * 3600_000L + 10 * 60_000L)),
            e.breaks,
        )
        // Notiz ändern oder Pause verlängern: Uhrzeiten bleiben, der Rest hat keine Uhrzeit.
        r.saveEntry(EntryDraft(id = id, startEpochMs = e.startEpochMs, endEpochMs = e.endEpochMs, breakSeconds = 45 * 60L, note = "x"))
        assertEquals(2, r.getEntry(id)!!.entry.breaks.size)
        // Pause verkürzen: Uhrzeiten passen nicht mehr und entfallen.
        r.saveEntry(EntryDraft(id = id, startEpochMs = e.startEpochMs, endEpochMs = e.endEpochMs, breakSeconds = 15 * 60L))
        assertTrue(r.getEntry(id)!!.entry.breaks.isEmpty())
    }

    @Test
    fun breakPeriodsOutsideTheEntryAreDropped() = runBlocking {
        var now = 0L
        val (r, _) = repo { now }
        r.settingsOff()
        val id = r.startTimer(null)
        now = 3600_000L; r.togglePause()
        now += 20 * 60_000L; r.togglePause()
        now = 2 * 3600_000L; r.stopTimer()
        // Beginn nach hinten verschoben: die Pause liegt jetzt vor dem Beginn.
        r.saveEntry(EntryDraft(id = id, startEpochMs = 90 * 60_000L, endEpochMs = 2 * 3600_000L, breakSeconds = 20 * 60L))
        val e = r.getEntry(id)!!.entry
        assertEquals(20 * 60L, e.breakSeconds)
        assertTrue(e.breaks.isEmpty())
    }

    @Test
    fun runningPauseIsClosedOnStop() = runBlocking {
        var now = 0L
        val (r, _) = repo { now }
        r.settingsOff()
        val id = r.startTimer(null)
        now = 3600_000L
        r.togglePause()
        now += 15 * 60_000L
        r.stopTimer()
        assertEquals(15 * 60L, r.getEntry(id)!!.entry.breakSeconds)
    }

    private fun TimeRepository.settingsOff() = SettingsStore(ctx).update { it.copy(autoLegalBreaks = false) }

    @Test
    fun deleteCreatesTombstoneAndSyncPlanApplies() = runBlocking {
        var now = 1_000L
        val (a, _) = repo { now }
        val (b, _) = repo { now }
        val keep = a.saveEntry(EntryDraft(startEpochMs = 0, endEpochMs = 3_600_000, note = "bleibt", tagNames = listOf("x")))
        val gone = a.saveEntry(EntryDraft(startEpochMs = 0, endEpochMs = 60_000, note = "weg"))
        // Gerät B übernimmt den Stand von A
        val snapA = a.exportSnapshot()
        b.applySyncPlan(SyncMerge.plan(b.exportSnapshot(), SyncMerge.merge(b.exportSnapshot(), snapA, now, "b")))
        assertEquals(2, b.getAll().size)
        assertEquals(listOf("x"), b.getEntry(keep)!!.tags.map { it.name })
        // A löscht, B synchronisiert erneut
        now = 2_000L
        a.deleteEntry(gone)
        val snapA2 = a.exportSnapshot()
        assertTrue(snapA2.tombstones.any { it.id == gone })
        b.applySyncPlan(SyncMerge.plan(b.exportSnapshot(), SyncMerge.merge(b.exportSnapshot(), snapA2, now, "b")))
        assertEquals(listOf(keep), b.getAll().map { it.entry.id })
    }

    @Test
    fun importTMetricProjectsCreatesClientsOnce() = runBlocking {
        val (repo, _) = repo { 1000L }
        repo.saveClient(ClientEntity("c1", "Müller GmbH"))
        val remote = listOf(
            app.tikr.tmetric.TMetricProject(1, "Website", "müller gmbh"),
            app.tikr.tmetric.TMetricProject(2, "App", "Schmidt AG", billable = false),
            app.tikr.tmetric.TMetricProject(3, "Support", "Schmidt AG"),
            app.tikr.tmetric.TMetricProject(4, "Intern", null),
        )
        val map = app.tikr.tmetric.TMetricImport.apply(repo, remote, repo.observeClients().first(), listOf(1L, 2L))
        assertEquals(listOf(1L, 2L, 3L, 4L), map.values.toList())
        val projects = repo.observeProjects().first().associateBy { it.project.name }
        assertEquals("c1", projects["Website"]!!.project.clientId)
        assertEquals("Schmidt AG", projects["App"]!!.client!!.name)
        assertEquals(projects["App"]!!.project.clientId, projects["Support"]!!.project.clientId)
        assertEquals(false, projects["App"]!!.project.billable)
        assertEquals(null, projects["Intern"]!!.project.clientId)
        assertEquals(2, repo.observeClients().first().size)
        assertEquals(map.keys, projects.values.map { it.project.id }.toSet())
    }

    @Test
    fun migrationFrom1To2() {
        migrations.createDatabase("mig.db", 1).apply {
            execSQL(
                "INSERT INTO time_entries (id, projectId, startEpochMs, endEpochMs, breakSeconds, note, billable, zoneId, createdAt, updatedAt) " +
                    "VALUES ('e1', NULL, 0, 1000, 0, 'alt', 0, 'Europe/Berlin', 0, 0)",
            )
            close()
        }
        val db = migrations.runMigrationsAndValidate("mig.db", 2, true)
        db.query("SELECT pauseStartedAtMs, note FROM time_entries").use { c ->
            assertTrue(c.moveToFirst())
            assertTrue(c.isNull(0))
            assertEquals("alt", c.getString(1))
        }
        assertNotNull(db)
    }

    @Test
    fun migrationFrom2To3AddsRemoteLinks() {
        migrations.createDatabase("mig3.db", 2).apply {
            execSQL(
                "INSERT INTO time_entries (id, projectId, startEpochMs, endEpochMs, breakSeconds, note, billable, zoneId, createdAt, updatedAt) " +
                    "VALUES ('e1', NULL, 0, 1000, 0, 'bleibt', 0, 'Europe/Berlin', 0, 0)",
            )
            close()
        }
        val db = migrations.runMigrationsAndValidate("mig3.db", 3, true)
        db.execSQL("INSERT INTO remote_links (connectorId, entryId, dataJson, updatedAt) VALUES ('c', 'e1', '[]', 1)")
        db.query("SELECT note FROM time_entries").use { c -> assertTrue(c.moveToFirst()); assertEquals("bleibt", c.getString(0)) }
    }

    @Test
    fun migrationFrom3To4AddsSuggestionsAndRules() {
        migrations.createDatabase("mig4.db", 3).apply {
            execSQL("INSERT INTO projects (id, name, color, billable, archived, updatedAt) VALUES ('p1', 'Projekt', 0, 1, 0, 0)")
            close()
        }
        val db = migrations.runMigrationsAndValidate("mig4.db", 4, true)
        db.execSQL(
            "INSERT INTO calendar_suggestions (id, calendarHref, calendarName, uid, title, location, description, categories, " +
                "startEpochMs, endEpochMs, status, entryId, updatedAt) VALUES ('s', '/c/', 'C', 'u', 'T', '', '', '', 0, 1, 'OPEN', NULL, 0)",
        )
        db.execSQL("INSERT INTO assignment_rules (id, keyword, projectId, learned, createdAt) VALUES ('r', 'x', 'p1', 0, 0)")
        db.query("SELECT name FROM projects").use { c -> assertTrue(c.moveToFirst()); assertEquals("Projekt", c.getString(0)) }
    }

    @Test
    fun migrationFrom4To5AddsTMetricFlag() {
        migrations.createDatabase("mig5.db", 4).apply {
            execSQL(
                "INSERT INTO time_entries (id, projectId, startEpochMs, endEpochMs, breakSeconds, note, billable, zoneId, createdAt, updatedAt) " +
                    "VALUES ('e1', NULL, 0, 1000, 0, 'bleibt', 0, 'Europe/Berlin', 0, 0)",
            )
            close()
        }
        val db = migrations.runMigrationsAndValidate("mig5.db", 5, true)
        db.query("SELECT note, sendToTMetric FROM time_entries").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("bleibt", c.getString(0))
            assertTrue(c.isNull(1))
        }
    }

    @Test
    fun migrationFrom5To6AddsBreakPeriods() {
        migrations.createDatabase("mig6.db", 5).apply {
            execSQL(
                "INSERT INTO time_entries (id, projectId, startEpochMs, endEpochMs, breakSeconds, note, billable, zoneId, createdAt, updatedAt) " +
                    "VALUES ('e1', NULL, 0, 1000, 600, 'bleibt', 0, 'Europe/Berlin', 0, 0)",
            )
            close()
        }
        val db = migrations.runMigrationsAndValidate("mig6.db", 6, true)
        db.query("SELECT note, breakSeconds, breaks FROM time_entries").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("bleibt", c.getString(0))
            assertEquals(600, c.getLong(1))
            assertEquals("[]", c.getString(2))
        }
    }

    @Test
    fun largeSyncPlansStayBelowTheSqliteLimit() = runBlocking {
        val (r, db) = repo { 0L }
        val ids = List(33_000) { "id$it" }
        val entry = TimeEntryEntity(id = "", projectId = null, startEpochMs = 0, endEpochMs = 60_000, zoneId = "UTC", createdAt = 0, updatedAt = 0)
        val plan = app.tikr.sync.SyncMerge.Plan(
            emptyList(), emptyList(), emptyList(), ids.map { app.tikr.sync.SyncEntry(entry.copy(id = it), emptyList()) },
            emptyList(), emptyList(), emptyList(), emptyList(), ids.map { app.tikr.data.db.TombstoneEntity(it, "tag", 0) },
        )
        r.applySyncPlan(plan)
        assertEquals(ids.size, r.getAll().size)
        r.applySyncPlan(
            plan.copy(upsertEntries = emptyList(), deleteEntries = ids, deleteProjects = ids, deleteClients = ids, deleteTags = ids, tombstones = emptyList()),
        )
        assertEquals(0, r.getAll().size)
        assertEquals(0, db.syncDao().tombstones().size)
    }
}
