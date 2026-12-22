package app.tikr.backup

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.tikr.calendars.CalDavAccount
import app.tikr.calendars.CalendarSourcesSettings
import app.tikr.calendars.CalendarSourcesStore
import app.tikr.calendars.DeviceCalendarRef
import app.tikr.data.ConnectorSecrets
import app.tikr.data.EntryDraft
import app.tikr.data.SettingsStore
import app.tikr.data.TimeRepository
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.ConnectorEntity
import app.tikr.data.db.RemoteLinkEntity
import app.tikr.integration.BroadcastConfig
import app.tikr.integration.ConnectorType
import app.tikr.integration.PayloadJson
import app.tikr.integration.WebhookConfig
import app.tikr.nextcloud.CalendarConnector
import app.tikr.nextcloud.ImportCalendar
import app.tikr.nextcloud.NextcloudAccount
import app.tikr.nextcloud.NextcloudSettings
import app.tikr.nextcloud.NextcloudStore
import app.tikr.overview.OverviewConfig
import app.tikr.tmetric.TMetricConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Verbindungen und Zugangsdaten im lokalen Backup (#78). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = app.tikr.ui.TestApp::class)
class ConnectionsBackupTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val now = 1_700_000_000_000L
    private val password = "ein gutes Paßwort"

    /** Eigene Ablagen je Gerät, damit sich zwei Geräte in einem Test nicht beeinflussen. */
    private inner class Device(name: String) {
        private val own = object : android.content.ContextWrapper(ctx) {
            override fun getSharedPreferences(n: String, mode: Int) = super.getSharedPreferences("$name-$n", mode)
        }
        val db: AppDatabase = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
            .withSecrets(ConnectorSecrets(own))
        val settings = SettingsStore(own)
        val nextcloud = NextcloudStore(own)
        val calendars = CalendarSourcesStore(own)
        val repo = TimeRepository(db, settings, "test", {}, { now })
        val backup = BackupService(
            db, repo, settings, PendingLinksStore(File(ctx.filesDir, "pending-$name.json").also { it.delete() }),
            "9.9.9", { "" }, {}, { now },
        ).also { b -> repo.connectorSaved = { b.attachPending(it) } }
        val connections = ConnectionsBackup(db, settings, nextcloud, calendars) { backup.attachPending(it) }

        fun outbox(): Int = db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM deliveries").use { it.moveToFirst(); it.getInt(0) }
        suspend fun connectors() = db.integrationDao().observeConnectors().first().sortedBy { it.id }
        suspend fun file(pw: String = password) = backup.export().copy(secure = connections.encrypt(pw)).encode()
    }

    private fun <T> connector(id: String, type: ConnectorType, s: kotlinx.serialization.KSerializer<T>, cfg: T, rules: String? = null) =
        ConnectorEntity(id, "Name $id", type.name, configJson = PayloadJson.encodeToString(s, cfg), createdAt = now, projectRules = rules)

    private val webhook = WebhookConfig(
        url = "https://hooks.example.com/geheimer-pfad", bearerToken = "geheim-bearer", hmacSecret = "geheim-hmac",
        headers = mapOf("X-Eigen" to "geheim-header"),
    )
    private val account = NextcloudAccount("https://cloud.example.com", "alex", "geheim-nc")

    private suspend fun source(name: String = "a"): Pair<Device, String> {
        val a = Device(name)
        val entry = a.repo.saveEntry(EntryDraft(startEpochMs = now - 7_200_000, endEpochMs = now - 3_600_000))
        a.repo.saveConnector(connector("tm", ConnectorType.TMETRIC, TMetricConfig.serializer(), TMetricConfig(token = "geheim-tm", accountId = 42, accountName = "Firma")))
        a.db.integrationDao().upsertLink(RemoteLinkEntity("tm", entry, """{"slots":[]}""", now))
        a.repo.saveConnector(connector("ov", ConnectorType.PROJECT_OVERVIEW, OverviewConfig.serializer(), OverviewConfig("https://overview.example.com/api", "geheim-ov", "alex")))
        a.repo.saveConnector(connector("wh", ConnectorType.WEBHOOK, WebhookConfig.serializer(), webhook, rules = """{"newProjects":false}"""))
        a.repo.saveConnector(connector("bc", ConnectorType.BROADCAST, BroadcastConfig.serializer(), BroadcastConfig()))
        a.repo.saveConnector(ConnectorEntity(CalendarConnector.ID, "Kalender", ConnectorType.NEXTCLOUD_CALENDAR.name,
            configJson = """{"calendarHref":"/cal/work/"}""", eventFilter = CalendarConnector.EVENTS, createdAt = now))
        a.nextcloud.update {
            NextcloudSettings(account, calendarHref = "/cal/work/", calendarName = "Arbeit", syncData = true, lastRunAt = 5,
                lastMessage = "alt", importCalendars = listOf(ImportCalendar("/cal/team/", "Team")))
        }
        a.calendars.update {
            CalendarSourcesSettings(
                device = listOf(DeviceCalendarRef(7, "Handy")),
                caldav = listOf(CalDavAccount("dav1", "mailbox.org", "https://dav.example.org", "me@example.org", "geheim-dav", listOf(ImportCalendar("/x/", "X")))),
            )
        }
        a.settings.update { it.copy(commandToken = "geheim-befehl") }
        return a to entry
    }

    private fun read(text: String) = (BackupCodec.read(text) as BackupRead.Ok).file

    @Test
    fun roundTripRestoresEverythingWithoutSending() = runBlocking {
        val (a, entry) = source()
        val text = a.file()
        listOf("geheim", "example.com", "example.org", "X-Eigen").forEach { assertFalse("„$it“ im Klartext", text.contains(it)) }

        val b = Device("b")
        val file = read(text)
        val c = b.connections.unlock(file.secure!!, password)!!
        val items = b.connections.items(c)
        assertEquals(
            setOf("nextcloud", "connector:tm", "connector:ov", "connector:wh", "connector:bc", "caldav:dav1", "command-token"),
            items.map { it.key }.toSet(),
        )
        assertTrue(items.none { it.exists })
        // Nur der Rechnername: Der Pfad eines Webhooks ist oft selbst ein Geheimnis.
        assertEquals("hooks.example.com", items.single { it.key == "connector:wh" }.target)
        assertEquals("alex · cloud.example.com", items.single { it.key == "nextcloud" }.target)

        val result = b.backup.import(file, ImportMode.MERGE, applySettings = true)
        assertEquals(1, result.linksPending)
        assertEquals(7, b.connections.restore(c, items.map { it.key }.toSet()))

        assertEquals(a.connectors(), b.connectors())
        assertNotNull("TMetric-Verknüpfung zugeordnet", b.db.integrationDao().getLink("tm", entry))
        assertEquals("nichts erneut übertragen", 0, b.outbox())
        assertEquals(a.nextcloud.current.copy(lastRunAt = 0, lastMessage = ""), b.nextcloud.current)
        assertEquals(a.calendars.current.caldav, b.calendars.current.caldav)
        assertTrue("Gerätekalender gelten nur auf ihrem Handy", b.calendars.current.device.isEmpty())
        assertEquals("geheim-befehl", b.settings.current.commandToken)
        // Zugangsdaten landen nicht in der Datenbank, die ins Android-Backup kommt.
        b.db.openHelper.readableDatabase.query("SELECT configJson FROM connectors").use {
            while (it.moveToNext()) assertFalse(it.getString(0).contains("geheim-"))
        }
    }

    @Test
    fun existingConnectionsStayAndOnlySelectedAreRestored() = runBlocking {
        val (a, _) = source("a2")
        val c = a.connections.unlock(a.connections.encrypt(password), password)!!
        val b = Device("b2")
        b.repo.saveConnector(connector("eigen", ConnectorType.TMETRIC, TMetricConfig.serializer(), TMetricConfig(token = "lokal", accountId = 9)))
        b.repo.saveConnector(connector("wh2", ConnectorType.WEBHOOK, WebhookConfig.serializer(), WebhookConfig(url = webhook.url + "/", bearerToken = "lokal")))
        b.nextcloud.update { it.copy(account = account.copy(appPassword = "lokal")) }
        b.settings.update { it.copy(commandToken = "lokal") }
        val before = b.connectors()

        val exists = b.connections.items(c).filter { it.exists }.map { it.key }.toSet()
        assertEquals(setOf("nextcloud", "connector:tm", "connector:wh", "command-token"), exists)
        // Auch wenn vorhandene mit ausgewählt wären, bleiben sie unverändert.
        assertEquals(1, b.connections.restore(c, exists + "connector:ov"))
        assertEquals(before, b.connectors().filter { it.id != "ov" })
        assertEquals("lokal", b.nextcloud.current.account!!.appPassword)
        assertEquals("lokal", b.settings.current.commandToken)
        assertTrue("nicht ausgewählt", b.calendars.current.caldav.isEmpty())
        assertNull(b.db.integrationDao().getConnector("bc"))
        // Zweites Einspielen legt nichts doppelt an.
        assertEquals(0, b.connections.restore(c, setOf("connector:ov")))
    }

    @Test
    fun wrongPasswordAndManipulationAreRejected() = runBlocking {
        val block = BackupCrypto.encrypt("inhalt", password, iterations = 100_000)
        assertEquals(Unlocked.Ok("inhalt"), BackupCrypto.decrypt(block, password))
        // Zerlegter Umlaut (u + Trema) ist dasselbe Passwort.
        val umlaut = BackupCrypto.encrypt("x", "Schl\u00fcsselwort", 100_000)
        assertEquals(Unlocked.Ok("x"), BackupCrypto.decrypt(umlaut, "Schlu\u0308sselwort"))

        fun flip(s: String) = (if (s[0] == 'A') "B" else "A") + s.drop(1)
        listOf(
            block to "falsches Passwort", block to "", block.copy(data = flip(block.data)) to password,
            block.copy(salt = flip(block.salt)) to password, block.copy(iv = flip(block.iv)) to password,
            block.copy(iterations = 100_001) to password, block.copy(data = "") to password,
            block.copy(salt = "") to password, block.copy(iv = "") to password, block.copy(data = "%%") to password,
        ).forEach { (b, p) -> assertEquals(Unlocked.Rejected, BackupCrypto.decrypt(b, p)) }
        listOf(block.copy(iterations = 1), block.copy(iterations = Int.MAX_VALUE), block.copy(v = 2), block.copy(cipher = "x"))
            .forEach { assertEquals(Unlocked.Unsupported, BackupCrypto.decrypt(it, password)) }

        val again = BackupCrypto.encrypt("inhalt", password, 100_000)
        assertNotEquals(block.salt, again.salt)
        assertNotEquals(block.iv, again.iv)
        assertTrue(BackupCrypto.ITERATIONS >= 600_000)
    }

    @Test
    fun withoutConnectionsOrPasswordNothingIsAdded() = runBlocking {
        val d = Device("leer")
        assertFalse(d.connections.any())
        val (a, _) = source("a3")
        assertTrue(a.connections.any())
        val plain = a.backup.export().encode()
        assertNull(read(plain).secure)
        assertFalse(plain.contains("geheim"))
        // Die Datei bleibt ohne Passwort für alles andere nutzbar.
        val file = read(a.file())
        assertNull(d.connections.unlock(file.secure!!, "falsches Passwort"))
        d.backup.import(file, ImportMode.MERGE, applySettings = false)
        assertEquals(1, d.repo.getAll().size)
        assertTrue(d.connectors().isEmpty())
    }

    @Test
    fun commandTokenLeavesTheAndroidBackupAndMissingTokenBlocksCommands() {
        val prefs = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
        val secrets = ctx.getSharedPreferences(SettingsStore.SECRETS, Context.MODE_PRIVATE)
        prefs.edit().putString("command_token", "alt").commit()
        assertEquals("alt", SettingsStore(ctx).current.commandToken)
        assertFalse(prefs.contains("command_token"))
        assertEquals("alt", secrets.getString("command_token", null))

        // Wiederherstellung aus dem Android-Backup: Einstellungen da, Zugangsdaten nicht.
        secrets.edit().clear().commit()
        val restored = SettingsStore(ctx)
        assertTrue(restored.current.commandTokenMissing)
        restored.update { it.copy(vibrate = true) }
        assertTrue("bleibt bei anderen Änderungen gesperrt", SettingsStore(ctx).current.commandTokenMissing)
        restored.update { it.copy(commandToken = "neu") }
        assertFalse(SettingsStore(ctx).current.commandTokenMissing)
        // Bewusst entfernt ist nicht „fehlt“.
        restored.update { it.copy(commandToken = "") }
        assertFalse(SettingsStore(ctx).current.commandTokenMissing)

        listOf("backup_rules", "data_extraction_rules").forEach {
            val xml = File("src/main/res/xml/$it.xml").readText()
            listOf(SettingsStore.SECRETS, ConnectorSecrets.PREFS, NextcloudStore.PREFS, CalendarSourcesStore.PREFS).forEach { p ->
                assertTrue("$p in $it", xml.contains("$p.xml"))
            }
        }
    }
}
