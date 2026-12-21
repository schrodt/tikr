package app.tikr.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.ColorVision
import app.tikr.data.EntryDraft
import app.tikr.data.ThemeMode
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.ParameterizedRobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Heute-Bildschirm in allen Kombinationen aus Hell/Dunkel, Farbsehen und hohem Kontrast. */
@RunWith(ParameterizedRobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AccessibilityMatrixTest(private val mode: ThemeMode, private val vision: ColorVision, private val hc: Boolean) {
    companion object {
        @JvmStatic
        @ParameterizedRobolectricTestRunner.Parameters(name = "{0}-{1}-hc{2}")
        fun params() = listOf(ThemeMode.LIGHT, ThemeMode.DARK).flatMap { m ->
            ColorVision.entries.flatMap { v -> listOf(false, true).map { arrayOf<Any>(m, v, it) } }
        }
    }

    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    @Test
    fun today() {
        runBlocking {
            app.container.settings.update {
                it.copy(themeMode = mode, colorVision = vision, highContrast = hc,
                    weeklyTargetMinutes = 5 * 60, workdays = java.time.DayOfWeek.entries.toSet())
            }
            val p = app.container.repository.findOrCreateProject("Website-Relaunch")
            val zone = java.time.ZoneId.systemDefault()
            val day = java.time.LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
            app.container.repository.saveEntry(EntryDraft(projectId = p.id, startEpochMs = day, endEpochMs = day + 3600_000L))
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Kommen").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(10_000) { compose.onAllNodesWithContentDescription("Tagesziel erreicht", substring = true).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/screenshots/a11y").apply { mkdirs() }.resolve("${mode.name.lowercase()}_${vision.name.lowercase()}${if (hc) "_hc" else ""}.png")
            .outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
