package app.tikr.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.tikr.R
import app.tikr.domain.PeriodKind
import app.tikr.i18n.Lang
import app.tikr.i18n.tr
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

class TestAppEnglish : TestApp() {
    override val testLanguage = "en"
}

/** Prüft, dass die englische Oberfläche und Formate greifen, wenn Englisch gewählt ist. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestAppEnglish::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class EnglishUiTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestAppEnglish>()

    private fun waitForText(text: String) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun shot(name: String) {
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun appShowsEnglishTextsAndFormats() {
        assertEquals("en", Lang.chosen(app))
        assertEquals("No project", tr(R.string.common_no_project))
        assertEquals("Month", PeriodKind.MONTH.label)
        // Datumsformat folgt der Sprache (kein deutsches "01.12.2026")
        val day = Fmt.date(LocalDate.of(2026, 12, 1))
        assert(!day.contains("01.12.")) { day }

        waitForText("Clock in")
        waitForText("Today")
        shot("en_01_today")
        compose.onNodeWithText("Options").performClick()
        waitForText("Appearance")
        shot("en_02_options")
        compose.onNodeWithText("Appearance").performClick()
        waitForText("Language")
        shot("en_03_appearance")
    }
}
