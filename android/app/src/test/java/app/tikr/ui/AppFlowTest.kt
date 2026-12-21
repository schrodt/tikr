package app.tikr.ui

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import app.tikr.AppContainer
import app.tikr.TikrApp
import app.tikr.data.db.AppDatabase
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.integration.CommandReceiver
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

/** Anwendung mit In-Memory-Datenbank und synchronem WorkManager. */
open class TestApp : TikrApp() {
    /** Sprache der Tests; [TestAppEnglish] prüft die englische Oberfläche. */
    open val testLanguage = "de"

    override fun onCreate() {
        // Tests prüfen die deutschen Texte; einzelne Tests stellen auf andere Sprachen um.
        getSharedPreferences("settings", MODE_PRIVATE).edit().putString("app_language", testLanguage).commit()
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            getSystemService(android.app.LocaleManager::class.java)?.applicationLocales =
                android.os.LocaleList.forLanguageTags(testLanguage)
        }
        WorkManagerTestInitHelper.initializeTestWorkManager(
            this,
            Configuration.Builder().setExecutor(SynchronousExecutor()).build(),
        )
        super.onCreate()
    }

    override fun createContainer() = AppContainer(
        this,
        Room.inMemoryDatabaseBuilder(this, AppDatabase::class.java).build(),
    ).also {
        // Tests stoppen Timer oft sofort wieder; die Mindestdauer prüft ein eigener Test.
        it.repository.minEntrySeconds = 0
    }
}

/**
 * Bedient die echte App wie ein Mensch: Projekt anlegen, Timer starten und stoppen, Eintrag
 * nachtragen, Webhook einrichten und testen, Steuerung per Intent. Speichert Screenshots
 * nach build/screenshots/.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AppFlowTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private lateinit var server: MockWebServer
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val shots = File("build/screenshots").apply { mkdirs() }

    @Before fun setUp() { server = MockWebServer().apply { start() } }
    @After fun tearDown() { server.shutdown() }

    private fun shot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File(shots, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun waitForText(text: String, substring: Boolean = false) = try {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: androidx.compose.ui.test.ComposeTimeoutException) {
        throw AssertionError("Text nicht gefunden: „$text“", e)
    }

    private fun tab(label: String) = compose.onAllNodesWithText(label).onFirst().performClick()

    @Test
    fun fullFlow() {
        waitForText("Kommen")
        shot("01_heute_leer")

        // Projekt anlegen
        tab("Projekte")
        // Textfelder in Dialogfenstern lassen Robolectric nie "idle" werden; Projekt daher direkt anlegen.
        runBlocking {
            app.container.repository.saveClient(ClientEntity("c1", "Muster GmbH"))
            app.container.repository.saveProject(
                ProjectEntity("p1", "Website-Relaunch", clientId = "c1", hourlyRate = 95.0),
            )
        }
        waitForText("Website-Relaunch")
        shot("03_projekte")

        // Webhook einrichten, testen und speichern
        tab("Optionen")
        shot("05a_optionen")
        compose.onNodeWithText("Verbindungen").performClick()
        compose.onNodeWithText("Verbindung hinzufügen").performScrollTo().performClick()
        compose.onNodeWithText("Webhook / REST").performClick()
        compose.onNode(hasSetTextAction() and hasText("URL")).performTextInput(server.url("/hook").toString())
        compose.onNode(hasSetTextAction() and hasText("Bearer-Token (optional)")).performTextInput("geheim")
        server.enqueue(MockResponse().setResponseCode(200))
        compose.onNodeWithText("Test senden").performScrollTo().performClick()
        waitForText("OK: Testereignis zugestellt")
        val test = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("Bearer geheim", test.getHeader("Authorization"))
        assertEquals("test", test.getHeader("X-ZE-Event"))
        shot("04_webhook")
        compose.onNodeWithText("Speichern").performScrollTo().performClick()
        waitForText("Webhook / REST", substring = true)
        shot("05_einstellungen")
        compose.onNodeWithContentDescription("Zurück").performClick()
        waitForText("Darstellung")

        // Einstempeln mit Projekt und Notiz, Pause, Ausstempeln
        tab("Heute")
        compose.onNodeWithText("Projekt oder Notiz angeben").performClick()
        compose.onNodeWithText("Ohne Projekt").performClick()
        compose.onAllNodesWithText("Website-Relaunch", substring = true).onLast().performClick()
        compose.onNode(hasSetTextAction() and hasText("Notiz")).performTextInput("Startseite umbauen")
        repeat(4) { server.enqueue(MockResponse().setResponseCode(200)) }
        compose.onNodeWithText("Kommen").performClick()
        waitForText("Gehen")
        shot("06_eingestempelt")

        val started = server.takeRequest(10, TimeUnit.SECONDS)!!
        assertEquals("timer.started", started.getHeader("X-ZE-Event"))
        assertTrue(started.body.readUtf8().contains("\"name\":\"Website-Relaunch\""))

        compose.onNodeWithText("Pause").performClick()
        waitForText("Weiter")
        assertEquals("pause.started", server.takeRequest(10, TimeUnit.SECONDS)!!.getHeader("X-ZE-Event"))
        shot("07_pause")
        compose.onNodeWithText("Weiter").performClick()
        waitForText("Pause")
        assertEquals("pause.ended", server.takeRequest(10, TimeUnit.SECONDS)!!.getHeader("X-ZE-Event"))

        compose.onNodeWithText("Gehen").performClick()
        waitForText("Kommen")
        assertEquals("timer.stopped", server.takeRequest(10, TimeUnit.SECONDS)!!.getHeader("X-ZE-Event"))

        // Eintrag nachtragen
        tab("Einträge")
        compose.onNodeWithContentDescription("Eintrag hinzufügen").performClick()
        waitForText("Neuer Eintrag")
        compose.onNode(hasSetTextAction() and hasText("Notiz")).performTextInput("Kundentermin")
        compose.onNode(hasSetTextAction() and hasText("Tags (kommagetrennt)")).performTextInput("Meeting, vor Ort")
        shot("08_eintrag_neu")
        compose.onNodeWithText("Speichern").performScrollTo().performClick()
        waitForText("Kundentermin", substring = true)
        assertEquals("entry.created", server.takeRequest(10, TimeUnit.SECONDS)!!.getHeader("X-ZE-Event"))
        shot("09_eintraege")

        // Steuerung von außen (wie Tasker)
        server.enqueue(MockResponse().setResponseCode(200))
        app.sendBroadcast(
            Intent(CommandReceiver.ACTION_START).setPackage(app.packageName)
                .putExtra("project", "Support").putExtra("note", "per Tasker"),
        )
        shadowOf(android.os.Looper.getMainLooper()).idle()
        compose.waitUntil(10_000) {
            runBlocking { app.container.repository.getRange(0, Long.MAX_VALUE) }
                .any { it.entry.endEpochMs == null && it.project?.project?.name == "Support" }
        }
        assertEquals("timer.started", server.takeRequest(10, TimeUnit.SECONDS)!!.getHeader("X-ZE-Event"))
        tab("Heute")
        waitForText("per Tasker", substring = true)
        shot("10_timer_per_intent")

        // Auswertung
        tab("Berichte")
        waitForText("Saldo bis heute")
        shot("11_auswertung")
    }
}
