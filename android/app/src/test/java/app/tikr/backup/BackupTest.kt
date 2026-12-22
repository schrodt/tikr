package app.tikr.backup

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.EntryDraft
import app.tikr.data.SettingsStore
import app.tikr.data.ThemeMode
import app.tikr.data.TimeRepository
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.AssignmentRuleEntity
import app.tikr.data.db.CalendarSuggestionEntity
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.data.db.RemoteLinkEntity
import app.tikr.data.db.SuggestionStatus
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.tmetric.TMetricConfig
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = app.tikr.ui.TestApp::class)
class BackupTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private var now = 1_700_000_000_000L
    private val hour = 3_600_000L

    private inner class Device(name: String) {
        val db: AppDatabase = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        val settings = SettingsStore(ctx)
        val repo = TimeRepository(db, settings, "test", {}, { now })
        var language = ""
        val backup = BackupService(
            db, repo, settings, PendingLinksStore(File(ctx.filesDir, "pending-$name.json").also { it.delete() }),
            "9.9.9", { language }, { language = it }, { now },
        ).also { b -> repo.connectorSaved = { b.attachPending(it) } }

        fun outboxCount(): Int = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM outbox_events").use {
            it.moveToFirst(); it.getInt(0)
        }

        suspend fun tmetric(id: String, accountId: Long, cfg: TMetricConfig = TMetricConfig()): ConnectorEntity {
            val c = ConnectorEntity(
                id = id, name = "TMetric", type = ConnectorType.TMETRIC.name, createdAt = now,
                configJson = PayloadJson.encodeToString(TMetricConfig.serializer(), cfg.copy(accountId = accountId)),
            )
            repo.saveConnector(c)
            return c
        }
    }

    /** Gerät A mit Kunde, Projekt, zwei fertigen Einträgen, laufendem Timer, Regel, Vorschlag und TMetric. */
    private suspend fun source(): Pair<Device, List<String>> {
        val a = Device("a")
        a.repo.saveClient(ClientEntity("c1", "Kunde", updatedAt = now))
        a.repo.saveProject(ProjectEntity("p1", "Projekt", clientId = "c1", updatedAt = now))
        val e1 = a.repo.saveEntry(EntryDraft(projectId = "p1", startEpochMs = now - 5 * hour, endEpochMs = now - 4 * hour, tagNames = listOf("büro")))
        val e2 = a.repo.saveEntry(EntryDraft(projectId = null, startEpochMs = now - 3 * hour, endEpochMs = now - 2 * hour, note = "frei"))
        a.repo.startTimer(null, note = "läuft")
        a.db.importDao().upsertRule(AssignmentRuleEntity("r1", "meeting", "p1", createdAt = now))
        a.db.importDao().upsert(listOf(
            CalendarSuggestionEntity("s1", "/cal/", "Kalender", "uid1", "Termin", startEpochMs = now - hour, endEpochMs = now,
                status = SuggestionStatus.DISMISSED, updatedAt = now),
            CalendarSuggestionEntity("s2", "/cal/", "Kalender", "uid2", "Offen", startEpochMs = now - hour, endEpochMs = now, updatedAt = now),
        ))
        val c = a.tmetric("tmA", 42, TMetricConfig(token = "geheim-token", accountName = "Firma", projectMap = mapOf("p1" to 7L)))
        a.db.integrationDao().upsertLink(RemoteLinkEntity(c.id, e1, """{"slots":[]}""", now))
        a.settings.update { it.copy(weeklyTargetMinutes = 30 * 60, commandToken = "befehl-geheim", themeMode = ThemeMode.DARK, reportName = "A. Muster",
            colorVision = app.tikr.data.ColorVision.RED_GREEN, highContrast = true, decimalHours = true,
            remindClockOut = true, remindClockOutMinute = 1050) }
        a.language = "fr"
        return a to listOf(e1, e2)
    }

    @Test
    fun exportLeavesOutSecretsAndRunningTimer() = runBlocking {
        val (a, ids) = source()
        val text = a.backup.export().encode()
        assertFalse(text.contains("geheim-token"))
        assertFalse(text.contains("befehl-geheim"))
        assertFalse(text.contains(a.settings.current.deviceId))
        assertFalse(text.contains("läuft"))
        val file = (BackupCodec.read(text) as BackupRead.Ok).file
        assertEquals(ids.toSet(), file.data.entries.map { it.entry.id }.toSet())
        assertEquals(listOf("s1"), file.suggestions.map { it.id })
        assertEquals(1, file.rules.size)
        assertEquals(1, file.tmetric.single().links.size)
        assertEquals(mapOf("p1" to 7L), file.tmetric.single().projectMap)
        assertEquals("fr", file.settings!!.language)
        assertTrue(a.backup.hasRunningTimer())
    }

    @Test
    fun importIntoNewDeviceSendsNothingAndAttachesLinksLater() = runBlocking {
        val (a, ids) = source()
        val text = a.backup.export().encode()
        val b = Device("b")
        b.settings.update { it.copy(weeklyTargetMinutes = 40 * 60, themeMode = ThemeMode.SYSTEM) }
        val before = b.outboxCount()
        val result = b.backup.import((BackupCodec.read(text) as BackupRead.Ok).file, ImportMode.MERGE, applySettings = true)
        assertEquals("Einspielen erzeugt keine Übertragungen", before, b.outboxCount())
        assertEquals(ids.toSet(), b.repo.getAll().map { it.entry.id }.toSet())
        assertEquals(listOf("büro"), b.repo.getEntry(ids[0])!!.tags.map { it.name })
        assertNull(b.repo.getRunning())
        assertEquals(1, result.rules)
        assertEquals(1, result.linksPending)
        assertEquals(0, result.linksAttached)
        assertEquals(SuggestionStatus.DISMISSED, b.db.importDao().get("s1")!!.status)
        assertNull(b.db.importDao().get("s2"))
        assertEquals(30 * 60, b.settings.current.weeklyTargetMinutes)
        assertEquals(ThemeMode.DARK, b.settings.current.themeMode)
        assertEquals(app.tikr.data.ColorVision.RED_GREEN, b.settings.current.colorVision)
        assertTrue(b.settings.current.highContrast)
        assertTrue(b.settings.current.decimalHours)
        assertTrue(b.settings.current.remindClockOut)
        assertEquals(1050, b.settings.current.remindClockOutMinute)
        assertTrue(result.languageChanged)
        assertEquals("fr", b.language)

        // Anderes TMetric-Konto: nichts zuordnen.
        b.tmetric("other", 99)
        assertTrue(b.db.integrationDao().getLinks("other").isEmpty())
        // Dasselbe Konto später verbunden: Verknüpfung und Projektzuordnung kommen dazu.
        val c = b.tmetric("tmB", 42)
        assertNotNull(b.db.integrationDao().getLink(c.id, ids[0]))
        val cfg = PayloadJson.decodeFromString(TMetricConfig.serializer(), b.repo.getConnector(c.id)!!.configJson)
        assertEquals(mapOf("p1" to 7L), cfg.projectMap)
        assertEquals("", cfg.token)
    }

    @Test
    fun linksAttachImmediatelyWhenConnectionExists() = runBlocking {
        val (a, ids) = source()
        val file = a.backup.export()
        val b = Device("b2")
        val c = b.tmetric("tmB", 42, TMetricConfig(projectMap = mapOf("p1" to 8L)))
        val result = b.backup.import(file, ImportMode.MERGE, applySettings = false)
        assertEquals(1, result.linksAttached)
        assertEquals(0, result.linksPending)
        assertNotNull(b.db.integrationDao().getLink(c.id, ids[0]))
        // Vorhandene Zuordnung bleibt.
        val cfg = PayloadJson.decodeFromString(TMetricConfig.serializer(), b.repo.getConnector(c.id)!!.configJson)
        assertEquals(mapOf("p1" to 8L), cfg.projectMap)
        assertFalse(result.settingsApplied)
        assertEquals("", b.language)
    }

    @Test
    fun mergeKeepsLocalDataReplaceRemovesItButKeepsRunningTimer() = runBlocking {
        val (a, ids) = source()
        val file = a.backup.export()

        val m = Device("m")
        val own = m.repo.saveEntry(EntryDraft(startEpochMs = now - 10 * hour, endEpochMs = now - 9 * hour))
        m.backup.import(file, ImportMode.MERGE, applySettings = false)
        assertEquals((ids + own).toSet(), m.repo.getAll().map { it.entry.id }.toSet())

        val r = Device("r")
        val gone = r.repo.saveEntry(EntryDraft(startEpochMs = now - 10 * hour, endEpochMs = now - 9 * hour))
        r.repo.saveProject(ProjectEntity("p9", "Eigenes", updatedAt = now))
        val running = r.repo.startTimer("p9")
        r.db.importDao().upsertRule(AssignmentRuleEntity("r9", "alt", "p9", createdAt = now))
        r.backup.import(file, ImportMode.REPLACE, applySettings = false)
        val all = r.repo.getAll().map { it.entry.id }.toSet()
        assertFalse(gone in all)
        assertTrue(running in all)
        assertTrue(all.containsAll(ids))
        assertNotNull(r.repo.getRunning())
        assertEquals("p9", r.repo.getRunning()!!.projectId)
        assertEquals(listOf("r1"), r.db.importDao().rules().map { it.id })
    }

    @Test
    fun codecChecksCompatibility() {
        assertEquals(BackupRead.NotABackup, BackupCodec.read("kein json"))
        assertEquals(BackupRead.NotABackup, BackupCodec.read("""{"format":1}"""))
        val tooNew = BackupCodec.read("""{"kind":"tikr-backup","format":2,"appVersion":"3.0.0"}""")
        assertEquals(BackupRead.TooNew("3.0.0"), tooNew)
        val base = BackupFile(appVersion = "1", createdAt = 0, data = app.tikr.sync.Snapshot(exportedAt = 0, deviceId = "")).encode()
        val newer = base.replaceFirst("\"formatMinor\": ${BackupFile.FORMAT_MINOR}", "\"formatMinor\": ${BackupFile.FORMAT_MINOR + 2}, \"zukunft\": [1, 2]")
        val ok = BackupCodec.read(newer) as BackupRead.Ok
        assertTrue(ok.newerMinor)
        assertFalse((BackupCodec.read(base) as BackupRead.Ok).newerMinor)
    }
}
