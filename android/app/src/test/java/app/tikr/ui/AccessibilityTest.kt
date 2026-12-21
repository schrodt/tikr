package app.tikr.ui

import android.graphics.Bitmap
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.tikr.R
import app.tikr.data.ColorVision
import app.tikr.data.EntryDraft
import app.tikr.data.ThemeMode
import app.tikr.timer.Painter
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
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
class AccessibilityTest {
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
    fun colorsFollowVisionAndContrast() {
        val light = lightColorScheme()
        val std = statusColors(light, dark = false, vision = ColorVision.STANDARD, highContrast = false)
        val rg = statusColors(light, dark = false, vision = ColorVision.RED_GREEN, highContrast = false)
        val by = statusColors(light, dark = false, vision = ColorVision.BLUE_YELLOW, highContrast = false)
        assertEquals(Color(0xFF0068A3), rg.positive)
        assertEquals(Color(0xFF00737C), by.positive)
        assertNotEquals(std.positive, rg.positive)

        val rgScheme = adjustScheme(light, dark = false, vision = ColorVision.RED_GREEN, highContrast = false)
        assertEquals(Color(0xFFB34700), rgScheme.error)
        val hc = adjustScheme(darkColorScheme(), dark = true, vision = ColorVision.STANDARD, highContrast = true)
        assertEquals(Color.Black, hc.background)
        assertEquals(Color.White, hc.onSurface)
        assertEquals(Color.White, hc.outline)

        assertEquals(R.drawable.w_pill_stop, Painter.Fixed(false).stopRes(round = false))
        assertEquals(R.drawable.w_round_stop_rg, Painter.Fixed(false, ColorVision.RED_GREEN).stopRes(round = true))
        assertEquals(R.drawable.w_pill_stop_by, Painter.Fixed(true, ColorVision.BLUE_YELLOW).stopRes(round = false))
        assertEquals(SafeProjectColors, projectColorsFor(ColorVision.BLUE_YELLOW))
        assertEquals(ProjectColors, projectColorsFor(ColorVision.STANDARD))
    }

    @Test
    fun settingsAndSymbols() {
        runBlocking {
            app.container.settings.update { it.copy(weeklyTargetMinutes = 5 * 60, workdays = java.time.DayOfWeek.entries.toSet()) }
            val p = app.container.repository.findOrCreateProject("Website-Relaunch")
            val zone = java.time.ZoneId.systemDefault()
            val day = java.time.LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
            app.container.repository.saveEntry(
                EntryDraft(projectId = p.id, startEpochMs = day, endEpochMs = day + 3600_000L, note = "Startseite"),
            )
        }
        waitForText("Kommen")
        // Symbol statt nur Farbe: Ring zeigt bei erreichtem Tagesziel ein Häkchen.
        compose.waitUntil(10_000) {
            compose.onAllNodesWithContentDescription("Tagesziel erreicht", substring = true).fetchSemanticsNodes().isNotEmpty()
        }

        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        compose.onNodeWithText("Darstellung").performClick()
        compose.onNodeWithText("Barrierefreiheit").performScrollTo()
        compose.onNodeWithText("Rot-Grün-sicher").performScrollTo().performClick()
        compose.waitUntil(5_000) { app.container.settings.current.colorVision == ColorVision.RED_GREEN }
        compose.onNodeWithText("Blau-Gelb-sicher").performScrollTo().performClick()
        compose.waitUntil(5_000) { app.container.settings.current.colorVision == ColorVision.BLUE_YELLOW }
        compose.onNodeWithText("Hoher Kontrast").performScrollTo().performClick()
        compose.waitUntil(5_000) { app.container.settings.current.highContrast }
        shot("60_barrierefreiheit")
        compose.onNodeWithContentDescription("Zurück").performClick()
        waitForText("Verbindungen")
        assertTrue(compose.onAllNodesWithText("Barrierefreiheit", substring = true).fetchSemanticsNodes().isNotEmpty())

        waitForText("Heute")
        compose.onAllNodesWithText("Heute").onFirst().performClick()
        waitForText("Kommen")
        shot("61_hoher_kontrast_heute")
        assertEquals(ThemeMode.SYSTEM, app.container.settings.current.themeMode)
    }
}
