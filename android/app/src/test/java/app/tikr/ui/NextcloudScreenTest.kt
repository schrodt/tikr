package app.tikr.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import app.tikr.integration.ConnectorFactory
import app.tikr.nextcloud.NextcloudAccount
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials
import okhttp3.Request
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Nextcloud-Bildschirm bedienen; braucht eine erreichbare Nextcloud (siehe NextcloudIntegrationTest). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class NextcloudScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val url = System.getenv("NC_URL") ?: "http://localhost"
    private val user = System.getenv("NC_USER") ?: "admin"
    private val password = System.getenv("NC_PASSWORD") ?: "admin-pass-123"
    private val http = ConnectorFactory.sharedHttpClient

    private fun shot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun waitForText(text: String, substring: Boolean = false) =
        compose.waitUntil(15_000) { compose.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty() }

    private fun appPassword(): String =
        http.newCall(
            Request.Builder().url("$url/ocs/v2.php/core/getapppassword?format=json")
                .header("Authorization", Credentials.basic(user, password))
                .header("OCS-APIRequest", "true").build(),
        ).execute().use {
            Json.parseToJsonElement(it.body!!.string()).jsonObject["ocs"]!!.jsonObject["data"]!!
                .jsonObject["apppassword"]!!.jsonPrimitive.content
        }

    @Test
    fun connectWithAppPasswordAndChooseCalendar() {
        val up = runCatching {
            http.newCall(Request.Builder().url("$url/status.php").build()).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        assumeTrue(up)

        waitForText("Kommen")
        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        compose.onNodeWithText("Verbindungen").performClick()
        waitForText("Nicht verbunden")
        shot("20_optionen_nextcloud")
        compose.onNodeWithText("Nicht verbunden").performClick()
        waitForText("Mit Nextcloud verbinden")
        compose.onNode(hasSetTextAction() and hasText("Server-Adresse")).performTextInput(url.removePrefix("http://"))
        shot("21_nextcloud_anmelden")

        // Anmeldung per App-Passwort (der Browser-Login lässt sich hier nicht bedienen)
        compose.onNodeWithText("Stattdessen App-Passwort eingeben").performClick()
        val pw = appPassword()
        compose.onNode(hasSetTextAction() and hasText("Benutzername")).performTextInput(user)
        compose.onNode(hasSetTextAction() and hasText("App-Passwort")).performTextInput(pw)
        // Server im Test über http erreichbar: Adresse direkt mit Schema setzen
        runBlocking { app.container.nextcloud.connect(NextcloudAccount(url, user, pw)) }
        waitForText("Einträge in Kalender schreiben")
        waitForText("Personal")
        shot("22_nextcloud_verbunden")

        compose.onNodeWithText("Eigenen Kalender „Arbeitszeit“ anlegen").performScrollTo().performClick()
        waitForText("Deine Einträge erscheinen als Termine in „Arbeitszeit“")
        compose.onNodeWithText("Monatsberichte ablegen").performScrollTo().performClick()
        compose.onNodeWithText("Backup & Abgleich zwischen Geräten").performScrollTo().performClick()
        compose.onNodeWithText("Jetzt abgleichen").performScrollTo()
        shot("23_nextcloud_eingerichtet")

        // Termine aus „Personal“ als Arbeitszeit vorschlagen lassen: gewählt wird auf der Seite „Kalender“ (#33).
        compose.onNodeWithText("Kalender auswählen").performScrollTo().performClick()
        waitForText("Kalender auf diesem Gerät")
        waitForText("Personal")
        compose.onAllNodesWithText("Personal").onFirst().performClick()
        compose.waitUntil(10_000) { app.container.nextcloudStore.current.importCalendars.map { it.name } == listOf("Personal") }
        shot("24_nextcloud_termine")
        compose.onNodeWithContentDescription("Zurück").performClick()
        waitForText("Zuordnungsregeln")
        // Selten gebrauchte Einstellungen liegen eingeklappt unter „Erweitert“.
        // Die Bestätigung unten kann „Erweitert“ verdecken: erst abwarten, bis sie weg ist.
        compose.waitUntil(15_000) { compose.onAllNodesWithText("“ angelegt", substring = true).fetchSemanticsNodes().isEmpty() }
        compose.onNodeWithText("Erweitert").performScrollTo().performClick()
        waitForText("Bisherige Einträge übertragen")
        compose.onNodeWithText("Bisherige Einträge übertragen").performScrollTo()
        shot("25_nextcloud_erweitert")
        // Aufräumen: Testkalender wieder entfernen
        val href = app.container.nextcloudStore.current.calendarHref!!
        http.newCall(Request.Builder().url(url + href).delete().header("Authorization", Credentials.basic(user, password)).build()).execute().close()
    }
}
