package app.tikr.integration

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.EntryDraft
import app.tikr.data.SettingsStore
import app.tikr.data.TimeRepository
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.TimeEntryEntity
import app.tikr.domain.Period
import app.tikr.domain.PeriodKind
import app.tikr.domain.ReportItem
import app.tikr.domain.Reports
import app.tikr.tmetric.TMetricConfig
import app.tikr.ui.TestApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneOffset

/** Private Projekte und Zuordnung nach Herkunft (#63). */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class PrivateProjectsTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: AppDatabase
    private lateinit var repo: TimeRepository

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        repo = TimeRepository(db, SettingsStore(ctx), "test", {})
    }

    @After fun tearDown() = db.close()

    private val hook = ConnectorEntity(
        id = "hook", name = "hook", type = ConnectorType.WEBHOOK.name,
        configJson = """{"url":"https://example.invalid/hook"}""", createdAt = 0,
    )
    private val tm = ConnectorEntity(
        id = "tm", name = "TMetric", type = ConnectorType.TMETRIC.name,
        configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), TMetricConfig("t", 1, "Test", projectMap = mapOf("mapped" to 5L))),
        createdAt = 0,
    )
    private val projects = listOf(
        ProjectEntity(id = "own", name = "Own"),
        ProjectEntity(id = "mapped", name = "Mapped"),
        ProjectEntity(id = "ref", name = "Ref", externalRef = "tmetric:7"),
        ProjectEntity(id = "garden", name = "Garden", isPrivate = true),
    )
    private val directory = Targets.directory(projects, listOf(hook, tm))

    private fun entry(projectId: String?, tm: Boolean? = null) = TimeEntryEntity(
        id = "e", projectId = projectId, startEpochMs = 0, endEpochMs = 1, createdAt = 0, updatedAt = 0, zoneId = "UTC",
        sendToTMetric = tm, billable = false,
    )

    @Test
    fun originAndPrivacyDecideTheDefaults() {
        assertEquals(ProjectOrigin.TMETRIC, directory.getValue("mapped").origin)
        assertEquals(ProjectOrigin.TMETRIC, directory.getValue("ref").origin)
        assertEquals(ProjectOrigin.OWN, directory.getValue("own").origin)
        // Ohne neue Einstellungen ändert sich für vorhandene Verbindungen nichts.
        for (id in listOf("own", "mapped", "ref", null)) assertTrue(Targets.sends(hook, entry(id), directory))
        // Privat: Ablagen erst nach dem Einschalten, TMetric nie – auch nicht mit eigener Wahl am Eintrag.
        assertFalse(Targets.sends(hook, entry("garden"), directory))
        assertFalse(Targets.sends(tm, entry("garden", tm = true), directory))
        assertEquals(tm, Targets.withProject(tm, "garden", true, directory))
        val open = Targets.withRules(hook, ProjectRules(privateProjects = true))
        assertTrue(Targets.sends(open, entry("garden"), directory))
        // Je Projektart abwählbar.
        val onlyTMetric = Targets.withRules(hook, ProjectRules(own = false))
        assertFalse(Targets.includesProject(onlyTMetric, "own", directory))
        assertTrue(Targets.includesProject(onlyTMetric, "mapped", directory))
        // Der frühere Schalter „Neue Projekte“ wirkt als Vorgabe weiter.
        val closed = Targets.withRules(hook, ProjectRules(newProjects = false, choices = mapOf("own" to true)))
        assertTrue(Targets.includesProject(closed, "own", directory))
        assertFalse(Targets.includesProject(closed, "ref", directory))
    }

    @Test
    fun switchingToPrivateAsksBeforeRemoving() = runBlocking {
        repo.saveConnector(hook)
        repo.saveProject(ProjectEntity(id = "p", name = "P"))
        repo.saveEntry(EntryDraft(projectId = "p", startEpochMs = 1_000, endEpochMs = 120_000))
        val old = repo.getConnector("hook")!!
        val after = Targets.directory(listOf(ProjectEntity(id = "p", name = "P", isPrivate = true)), listOf(old))
        val steps = repo.planTargetChange(old, old, after)
        assertEquals(1, steps.size)
        assertTrue(steps.single().remove)
    }

    @Test
    fun daysWithoutTargetAreKeptAndMerged() = runBlocking {
        var now = 10L
        val timed = TimeRepository(db, SettingsStore(ctx), "test", {}, clock = { now })
        val day = LocalDate.of(2027, 1, 1) // Freitag
        val workdays = setOf(DayOfWeek.FRIDAY)
        timed.setDayOff(day, true)
        assertEquals(setOf(day), timed.daysOff())
        assertEquals(0L, Reports.dailyTargetSeconds(480, workdays, day, timed.daysOff()))
        // Ein älterer Stand von einem anderen Gerät hebt die spätere Wahl nicht auf, ein neuerer schon.
        val remote = timed.exportSnapshot()
        now = 20L
        timed.setDayOff(day, false)
        timed.mergeRemote(remote)
        assertTrue(timed.daysOff().isEmpty())
        timed.mergeRemote(remote.copy(daysOff = remote.daysOff.map { it.copy(updatedAt = 30) }))
        assertEquals(setOf(day), timed.daysOff())
    }

    @Test
    fun privateTimeGetsNoLegalBreakAndNoTarget() = runBlocking {
        var now = 0L
        val store = SettingsStore(ctx)
        store.update { it.copy(autoLegalBreaks = true) }
        val timed = TimeRepository(db, store, "test", {}, clock = { now })
        timed.saveProject(ProjectEntity(id = "garden", name = "Garden", isPrivate = true))
        timed.startTimer("garden")
        now = 8 * 3600_000L
        timed.stopTimer()
        assertEquals(0, timed.getAll().single().entry.breakSeconds)

        val monday = LocalDate.of(2026, 12, 21)
        val start = monday.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        fun item(hours: Int, private: Boolean) = ReportItem(
            start, start + hours * 3600_000L, 0, ZoneOffset.UTC, null, null, null, null, false, null, emptyList(), private,
        )
        fun build(include: Boolean) = Reports.build(
            listOf(item(2, false), item(3, true)), Period.of(PeriodKind.DAY, monday), 40 * 60,
            setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY),
            monday, start, includePrivate = include,
        )
        assertEquals(2 * 3600L, build(false).totalSeconds)
        assertEquals(5 * 3600L, build(true).totalSeconds)
        assertEquals(build(false).balanceSeconds, build(true).balanceSeconds)
        assertEquals(3 * 3600L, build(false).privateSeconds)
    }
}
