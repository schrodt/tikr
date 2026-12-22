package app.tikr.docs

import app.tikr.i18n.trPlural
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import app.tikr.nextcloud.NextcloudAccount
import app.tikr.integration.WebhookConfig
import app.tikr.integration.PayloadJson
import app.tikr.integration.ConnectorType
import app.tikr.data.db.OutboxEventEntity
import app.tikr.data.db.DeliveryStatus
import app.tikr.data.db.DeliveryEntity
import app.tikr.data.db.ConnectorEntity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import android.provider.CalendarContract
import app.tikr.R
import app.tikr.calendars.CalDavAccount
import app.tikr.calendars.DeviceCalendarRef
import app.tikr.calendars.FakeCalendarProvider
import app.tikr.nextcloud.ImportCalendar
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import app.tikr.data.db.ClientEntity
import app.tikr.data.EntryDraft
import app.tikr.data.db.ProjectEntity
import app.tikr.data.ThemeMode
import app.tikr.i18n.tr
import app.tikr.timer.QuickState
import app.tikr.timer.TimerWidget
import app.tikr.timer.WidgetStage
import app.tikr.ui.MainActivity
import app.tikr.ui.TestApp
import app.tikr.ui.TestAppEnglish
import kotlinx.coroutines.runBlocking
import org.junit.AfterClass
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.TimeZone

/**
 * Erzeugt die Screenshots für README und Dokumentation (build/docs-screenshots/<sprache>/) mit Beispieldaten.
 * Übernehmen mit: docs/tools/update-screenshots.sh
 */
abstract class DocsScreenshotsBase {
    companion object {
        private var originalZone: TimeZone? = null

        /** Zeitzone so wählen, dass es vor Ort etwa 15 Uhr ist – dann sehen die Beispielzeiten echt aus. */
        @JvmStatic @BeforeClass
        fun afternoon() {
            val utc = java.time.LocalTime.now(ZoneOffset.UTC)
            var h = Math.round(15.5 - (utc.hour + utc.minute / 60.0)).toInt()
            if (h > 14) h -= 24
            if (h < -12) h += 24
            originalZone = TimeZone.getDefault()
            TimeZone.setDefault(TimeZone.getTimeZone(ZoneOffset.ofHours(h)))
        }

        /** Andere Testklassen laufen im selben Prozess und sollen die normale Zeitzone sehen. */
        @JvmStatic @AfterClass
        fun restoreZone() {
            originalZone?.let { TimeZone.setDefault(it) }
        }
    }

    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    abstract val lang: String
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    /** Zielordner unter build/: Doku-Bilder oder Bilder für den Store-Eintrag (anderes Seitenverhältnis). */
    open val outDir = "docs-screenshots"
    private val dir get() = File("build/$outDir/$lang").apply { mkdirs() }

    private class Demo(
        val client: String, val web: String, val support: String, val internal: String,
        val notes: List<String>, val running: String,
    )

    private val demo get() = if (lang == "de") Demo(
        "Muster GmbH", "Website-Relaunch", "Support", "Interne Meetings",
        listOf("Startseite umbauen", "Tickets bearbeiten", "Teamrunde", "Formulare testen", "Release vorbereiten"),
        "Navigation überarbeiten",
    ) else Demo(
        "Acme Ltd", "Website relaunch", "Support", "Internal meetings",
        listOf("Rebuild home page", "Work through tickets", "Team meeting", "Test forms", "Prepare release"),
        "Rework navigation",
    )

    private fun waitForText(text: String, substring: Boolean = false) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

    /** Reiter der Navigation (unten im Hochformat, an der Seite im Querformat), nicht gleichlautender Text im Inhalt. */
    private fun tab(id: Int) {
        val route = mapOf(R.string.nav_today to "timer", R.string.nav_entries to "entries", R.string.nav_reports to "reports",
            R.string.nav_projects to "manage", R.string.nav_settings to "settings").getValue(id)
        compose.onNodeWithTag("nav_$route").performClick()
    }

    private fun shot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        dir.resolve("$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun widget(name: String, stage: WidgetStage) {
        val state = runBlocking { QuickState.load(app) }
        val view = TimerWidget.views(app, state, stage).apply(app, FrameLayout(app))
        val d = app.resources.displayMetrics.density
        val (w, h) = when (stage) {
            WidgetStage.SMALL -> (250 * d).toInt() to (80 * d).toInt()
            WidgetStage.MEDIUM -> (250 * d).toInt() to (150 * d).toInt()
            WidgetStage.LARGE -> (320 * d).toInt() to (200 * d).toInt()
        }
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        dir.resolve("$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun seed() = runBlocking {
        val repo = app.container.repository
        val d = demo
        repo.saveClient(ClientEntity("c1", d.client))
        repo.saveProject(ProjectEntity("p1", d.web, clientId = "c1", color = 0xFF1F5F8B, hourlyRate = 95.0))
        repo.saveProject(ProjectEntity("p2", d.support, clientId = "c1", color = 0xFF2E8A00, hourlyRate = 80.0))
        repo.saveProject(ProjectEntity("p3", d.internal, color = 0xFF8E44AD, billable = false))
        val zone = ZoneId.systemDefault()
        fun at(day: LocalDate, h: Int, m: Int) = day.atTime(LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()
        // Die letzten fünf Werktage vor heute.
        val days = generateSequence(LocalDate.now(zone).minusDays(1)) { it.minusDays(1) }
            .filter { it.dayOfWeek != DayOfWeek.SATURDAY && it.dayOfWeek != DayOfWeek.SUNDAY }
            .take(5).toList()
        days.forEachIndexed { i, day ->
            repo.saveEntry(EntryDraft(projectId = "p1", startEpochMs = at(day, 8, 30), endEpochMs = at(day, 12, 15), note = d.notes[i]))
            if (i % 2 == 0) {
                repo.saveEntry(EntryDraft(projectId = "p3", startEpochMs = at(day, 13, 0), endEpochMs = at(day, 13, 45), note = d.notes[2]))
                repo.saveEntry(EntryDraft(projectId = "p2", startEpochMs = at(day, 13, 45), endEpochMs = at(day, 17, 0), breakSeconds = 15 * 60, note = d.notes[1]))
            } else {
                repo.saveEntry(EntryDraft(projectId = "p2", startEpochMs = at(day, 13, 0), endEpochMs = at(day, 16, 30), note = d.notes[1]))
            }
        }
        val today = LocalDate.now(zone)
        repo.saveEntry(EntryDraft(projectId = "p2", startEpochMs = at(today, 8, 30), endEpochMs = at(today, 12, 0), note = d.notes[1]))
        repo.startTimer(projectId = "p1", note = d.running, startAtMs = at(today, 12, 45))
        // Verbindungen: verbundene Nextcloud und ein eigener Server mit zugestellten Ereignissen
        app.container.nextcloudStore.update {
            it.copy(account = NextcloudAccount("https://cloud.example.com", "alex", "demo"), calendarName = d.web)
        }
        repo.saveConnector(
            ConnectorEntity(
                "w1", if (lang == "de") "Eigener Server" else "Own server", ConnectorType.WEBHOOK.name,
                configJson = PayloadJson.encodeToString(WebhookConfig.serializer(), WebhookConfig(url = "https://tikr.example.com/api/v1/events")),
                createdAt = System.currentTimeMillis(),
            ),
        )
        repeat(24) { delivery(DeliveryStatus.DONE, null) }
    }

    /** Ein Ereignis für den eigenen Server mit festem Zustellstand. */
    private suspend fun delivery(status: String, error: String?) {
        val dao = app.container.database.integrationDao()
        val id = java.util.UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        dao.insertEvent(OutboxEventEntity(id, "entry.updated", null, "{}", now))
        dao.insertDeliveries(listOf(DeliveryEntity(id, "w1", status, attempts = 1, nextAttemptAt = now, lastError = error, updatedAt = now)))
    }

    @Test
    fun screenshots() {
        app.container.settings.update { it.copy(reportName = if (lang == "de") "Alex Beispiel" else "Alex Example") }
        seed()
        waitForText(tr(R.string.nav_today))
        waitForText(demo.running)
        shot("today")
        tab(R.string.nav_entries); compose.waitForIdle(); shot("entries")
        tab(R.string.nav_reports); compose.waitForIdle(); shot("reports")
        tab(R.string.nav_projects); waitForText(demo.internal); shot("projects")
        tab(R.string.nav_settings); waitForText("Nextcloud", substring = true); shot("options")
        compose.onNodeWithText(tr(R.string.settings_section_connections)).performClick()
        waitForText(if (lang == "de") "Eigener Server" else "Own server")
        shot("connections")
        // Seite „Kalender“: Nextcloud-Kalender, Gerätekalender (einer davon derselbe wie in Nextcloud, über DAVx⁵)
        // und ein CalDAV-Konto. Für die Kalenderliste antwortet kurz ein lokaler Server an Stelle der Nextcloud.
        val de = lang == "de"
        val ncNames = if (de) listOf("Team", "Projekte") else listOf("Team", "Projects")
        val dav = okhttp3.mockwebserver.MockWebServer().apply {
            dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest) = okhttp3.mockwebserver.MockResponse()
                    .setResponseCode(207).setHeader("Content-Type", "application/xml").setBody(
                        """<?xml version="1.0"?><d:multistatus xmlns:d="DAV:" xmlns:c="urn:ietf:params:xml:ns:caldav" xmlns:a="http://apple.com/ns/ical/">""" +
                            listOf("team" to ncNames[0] to "#2E8A00", "projekte" to ncNames[1] to "#1F5F8B").joinToString("") { (p, color) ->
                                """<d:response><d:href>/remote.php/dav/calendars/alex/${p.first}/</d:href><d:propstat><d:prop>
                                <d:displayname>${p.second}</d:displayname><d:resourcetype><d:collection/><c:calendar/></d:resourcetype>
                                <c:supported-calendar-component-set><c:comp name="VEVENT"/></c:supported-calendar-component-set>
                                <a:calendar-color>$color</a:calendar-color></d:prop><d:status>HTTP/1.1 200 OK</d:status></d:propstat></d:response>"""
                            } + "</d:multistatus>",
                    )
            }
            start()
        }
        val base = dav.url("/").toString().trimEnd('/')
        val oldNc = app.container.nextcloudStore.current
        app.container.nextcloudStore.update {
            it.copy(
                account = NextcloudAccount(base, "alex", "demo"),
                importCalendars = listOf(ImportCalendar("/remote.php/dav/calendars/alex/team/", ncNames[0])),
            )
        }
        shadowOf(app).grantPermissions(android.Manifest.permission.READ_CALENDAR)
        FakeCalendarProvider.names = if (de) listOf("Arbeit", "Team") else listOf("Work", "Team")
        FakeCalendarProvider.teamUrl = "$base/remote.php/dav/calendars/alex/team/"
        Robolectric.setupContentProvider(FakeCalendarProvider::class.java, CalendarContract.AUTHORITY)
        app.container.calendarSources.update {
            it.copy(
                device = listOf(DeviceCalendarRef(7, FakeCalendarProvider.names[0], "me@example.org")),
                caldav = listOf(CalDavAccount("acc", "mailbox.org", "http://127.0.0.1:9", "alex@example.com", "demo",
                    listOf(ImportCalendar("http://127.0.0.1:9/cal/", demo.web)))),
            )
        }
        compose.onNodeWithText(tr(R.string.cal_title)).performClick()
        waitForText(ncNames[1])
        waitForText(tr(R.string.cal_device_via_nc))
        shot("calendars")
        FakeCalendarProvider.names = listOf("Arbeit", "Team")
        FakeCalendarProvider.teamUrl = "https://cloud.example.com/remote.php/dav/calendars/me/team/"
        app.container.nextcloudStore.update { oldNc }
        dav.shutdown()
        compose.onNodeWithContentDescription(tr(R.string.common_back)).performClick()
        waitForText(if (lang == "de") "Eigener Server" else "Own server")
        // Ein endgültig fehlgeschlagenes Ereignis: Hinweis-Karte und Zahl am Reiter
        runBlocking { delivery(DeliveryStatus.FAILED, "HTTP 503") }
        compose.onNodeWithContentDescription(tr(R.string.common_back)).performClick()
        waitForText(trPlural(R.plurals.problems_title, 1))
        shot("options-issues")
        widget("widget-large", WidgetStage.LARGE)
        widget("widget-small", WidgetStage.SMALL)
        // Ab hier wieder ohne Hinweis auf eine fehlgeschlagene Übertragung.
        app.container.database.openHelper.writableDatabase.execSQL("DELETE FROM deliveries WHERE status = 'FAILED'")
        app.container.database.invalidationTracker.refreshVersionsAsync()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText(trPlural(R.plurals.problems_title, 1)).fetchSemanticsNodes().isEmpty()
        }
        app.container.settings.update { it.copy(themeMode = ThemeMode.DARK) }
        tab(R.string.nav_today)
        waitForText(demo.running)
        shot("today-dark")
        // Erst am Ende, damit die übrigen Bilder ohne private Zeit bleiben.
        app.container.settings.update { it.copy(themeMode = ThemeMode.LIGHT) }
        val garden = if (lang == "de") "Garten" else "Garden"
        runBlocking {
            val repo = app.container.repository
            repo.saveProject(ProjectEntity("p4", garden, color = 0xFF8D6E63, billable = false, isPrivate = true))
            val day = LocalDate.now().atStartOfDay(ZoneId.systemDefault())
            repo.saveEntry(EntryDraft(projectId = "p4", startEpochMs = day.plusMinutes(390).toInstant().toEpochMilli(),
                endEpochMs = day.plusMinutes(480).toInstant().toEpochMilli()))
        }
        waitForText(garden)
        shot("today-private")
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DocsScreenshotsGermanTest : DocsScreenshotsBase() {
    override val lang = "de"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestAppEnglish::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class DocsScreenshotsEnglishTest : DocsScreenshotsBase() {
    override val lang = "en"
}

/** Bilder für Google Play: 1080 × 1920 (9:16), Übernahme mit docs/tools/update-store-screenshots.py. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi")
class StoreScreenshotsGermanTest : DocsScreenshotsBase() {
    override val lang = "de"
    override val outDir = "store-screenshots"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestAppEnglish::class, sdk = [34], qualifiers = "w360dp-h640dp-xxhdpi")
class StoreScreenshotsEnglishTest : DocsScreenshotsBase() {
    override val lang = "en"
    override val outDir = "store-screenshots"
}

/** Tablet-Bilder für Google Play, nur auf Wunsch (Umgebungsvariable TIKR_STORE_TABLETS=1), sonst übersprungen. */
abstract class StoreTabletBase : DocsScreenshotsBase() {
    @org.junit.Before
    fun onlyOnRequest() = org.junit.Assume.assumeTrue(System.getenv("TIKR_STORE_TABLETS") == "1")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w675dp-h1200dp-xhdpi")
class StoreSevenInchGermanTest : StoreTabletBase() {
    override val lang = "de"
    override val outDir = "store-tablet7"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestAppEnglish::class, sdk = [34], qualifiers = "w675dp-h1200dp-xhdpi")
class StoreSevenInchEnglishTest : StoreTabletBase() {
    override val lang = "en"
    override val outDir = "store-tablet7"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w1280dp-h720dp-land-xhdpi")
class StoreTenInchGermanTest : StoreTabletBase() {
    override val lang = "de"
    override val outDir = "store-tablet10"
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestAppEnglish::class, sdk = [34], qualifiers = "w1280dp-h720dp-land-xhdpi")
class StoreTenInchEnglishTest : StoreTabletBase() {
    override val lang = "en"
    override val outDir = "store-tablet10"
}
