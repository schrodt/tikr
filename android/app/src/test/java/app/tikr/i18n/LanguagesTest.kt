package app.tikr.i18n

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.LocaleList
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import app.tikr.R
import app.tikr.ui.MainActivity
import app.tikr.ui.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

/** Alle angebotenen Sprachen haben eigene Texte, und Sprachangaben des Systems werden richtig zugeordnet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class LanguagesTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    private fun res(tag: String): Context {
        val c = Configuration(app.resources.configuration)
        c.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return app.createConfigurationContext(c)
    }

    @Test
    fun everyLanguageHasOwnTexts() {
        val english = res("en").getString(R.string.timer_clock_in)
        val seen = mutableMapOf<String, String>()
        for (tag in Lang.SUPPORTED) {
            val text = res(tag).getString(R.string.timer_clock_in)
            if (tag != "en") assertNotEquals("$tag fällt auf Englisch zurück", english, text)
            seen[tag] = text
            // Pluralformen lassen sich in jeder Sprache auflösen
            for (n in listOf(1, 2, 5, 22)) res(tag).resources.getQuantityString(R.plurals.nc_last_days, n, n)
        }
        assertNotEquals(res("zh-Hans").getString(R.string.common_project), res("zh-Hant").getString(R.string.common_project))
    }

    @Test
    fun systemTagsAreMapped() {
        assertEquals("de", Lang.supportedTag("de-AT"))
        assertEquals("fr", Lang.supportedTag("fr-CA"))
        assertEquals("zh-Hans", Lang.supportedTag("zh-CN"))
        assertEquals("zh-Hans", Lang.supportedTag("zh-Hans-SG"))
        assertEquals("zh-Hant", Lang.supportedTag("zh-TW"))
        assertEquals("zh-Hant", Lang.supportedTag("zh-HK"))
        assertEquals("zh-Hant", Lang.supportedTag("zh-Hant-CN"))
        assertEquals("pt", Lang.supportedTag("pt-BR"))
        assertEquals("", Lang.supportedTag("sv-SE"))
        assertEquals("", Lang.supportedTag(""))
    }

    @Test
    fun screenshotsOfTodayInEveryLanguage() {
        for (tag in Lang.SUPPORTED.filter { it != "de" && it != "en" }) {
            Lang.set(app, tag)
            val expected = res(tag).getString(R.string.timer_clock_in)
            ActivityScenario.launch(MainActivity::class.java).use { sc ->
                compose.waitUntil(10_000) { compose.onAllNodesWithText(expected).fetchSemanticsNodes().isNotEmpty() }
                compose.waitForIdle()
                sc.onActivity { a ->
                    val v = a.window.decorView
                    val bmp = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
                    v.draw(android.graphics.Canvas(bmp))
                    File("build/screenshots").apply { mkdirs() }.resolve("lang_$tag.png").outputStream().use {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                    }
                }
            }
        }
        Lang.set(app, "de")
    }
}
