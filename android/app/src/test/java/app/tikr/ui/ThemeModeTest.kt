package app.tikr.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ThemeModeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    private fun shot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun waitForText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun switchBetweenLightAndDark() {
        runBlocking {
            val p = app.container.repository.findOrCreateProject("Website-Relaunch")
            app.container.repository.startTimer(projectId = p.id, note = "Startseite umbauen")
        }
        waitForText("Gehen")
        shot("50_hell_heute")

        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        compose.onNodeWithText("Darstellung").performClick()
        compose.onNodeWithText("Dunkel").performScrollTo().performClick()
        compose.waitUntil(5_000) { app.container.settings.current.themeMode == ThemeMode.DARK }
        compose.onNodeWithContentDescription("Zurück").performClick()
        waitForText("Verbindungen")
        shot("51_dunkel_optionen")
        compose.onAllNodesWithText("Heute").onFirst().performClick()
        waitForText("Gehen")
        shot("52_dunkel_heute")

        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        compose.onNodeWithText("Darstellung").performClick()
        compose.onNodeWithText("Hell").performScrollTo().performClick()
        assertEquals(ThemeMode.LIGHT, app.container.settings.current.themeMode)
        compose.onNodeWithText("System").performScrollTo().performClick()
        assertEquals(ThemeMode.SYSTEM, app.container.settings.current.themeMode)

        compose.onNodeWithText("Systemfarben").performScrollTo().performClick()
        compose.waitUntil(5_000) { app.container.settings.current.dynamicColors }
        compose.onNodeWithContentDescription("Zurück").performClick()
        waitForText("Verbindungen")
        compose.onAllNodesWithText("Heute").onFirst().performClick()
        waitForText("Gehen")
        shot("53_systemfarben_heute")
    }
}
