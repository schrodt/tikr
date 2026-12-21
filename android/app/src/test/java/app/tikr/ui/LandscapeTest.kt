package app.tikr.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.tikr.R
import app.tikr.i18n.tr
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Querformat (#42): Navigation an der Seite, „Heute“ zweispaltig, alle Reiter erreichbar. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w891dp-h411dp-land-xhdpi")
class LandscapeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun shot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File("build/screenshots/landscape").apply { mkdirs() }.resolve("$name.png").outputStream()
            .use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun railAndTwoColumns() {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(tr(R.string.timer_clock_in)).fetchSemanticsNodes().isNotEmpty() }
        assertTrue(isWideLayoutFor(891, 411))
        // Stempeln und Wochenübersicht stehen nebeneinander, ohne zu scrollen.
        compose.onNodeWithText(tr(R.string.timer_clock_in)).assertIsDisplayed()
        compose.onNodeWithText(tr(R.string.today_this_week)).assertIsDisplayed()
        shot("today")
        for ((route, name) in listOf("entries" to "entries", "reports" to "reports", "manage" to "projects", "settings" to "options")) {
            compose.onNodeWithTag("nav_$route").assertIsDisplayed().performClick()
            compose.waitForIdle()
            shot(name)
        }
        compose.onNodeWithTag("nav_timer").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(tr(R.string.timer_clock_in)).assertIsDisplayed()
    }

    @Test
    fun portraitKeepsBottomBar() {
        assertTrue(!isWideLayoutFor(411, 891))
        assertTrue(!isWideLayoutFor(500, 400))
        assertTrue(isWideLayoutFor(1280, 800))
    }
}
