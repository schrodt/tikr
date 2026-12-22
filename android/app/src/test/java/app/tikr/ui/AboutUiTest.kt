package app.tikr.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.junit.Assert.assertEquals

/** „Über tikr“: Unterstützen, Lizenz und Quellcode öffnen die richtigen Seiten. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class AboutSectionTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForText(text: String, substring: Boolean = false) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

    private fun openAbout() {
        waitForText("Kommen")
        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        waitForText("Über tikr")
        compose.onNodeWithText("Über tikr").performScrollTo().performClick()
        waitForText("tikr unterstützen")
    }

    private fun openedUrl(): String? =
        shadowOf(compose.activity).nextStartedActivity?.data?.toString()

    @Test
    fun aboutShowsSupportLicenseAndSource() {
        openAbout()
        compose.onNodeWithText("tikr unterstützen").assertIsDisplayed()
        compose.onNodeWithText("Lizenz").assertIsDisplayed()
        compose.onNodeWithText("MIT").assertIsDisplayed()
        compose.onNodeWithText("Quellcode").assertIsDisplayed()
        compose.onNodeWithText("Geräte-ID", substring = true).assertIsDisplayed()
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        java.io.File("build/screenshots").apply { mkdirs() }.resolve("80_about.png").outputStream().use {
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    @Test
    fun linksOpenTheRightPages() {
        openAbout()
        compose.onNodeWithText("Ko-fi").performClick()
        assertEquals(KOFI_URL, openedUrl())
        compose.onNodeWithText("GitHub Sponsors").performClick()
        assertEquals(SPONSOR_URL, openedUrl())
        compose.onNodeWithText("Lizenz").performClick()
        assertEquals(LICENSE_URL, openedUrl())
        compose.onNodeWithText("Quellcode").performClick()
        assertEquals(SOURCE_URL, openedUrl())
        compose.onNodeWithText("Datenschutzerklärung").performScrollTo().performClick()
        assertEquals("https://github.com/schrodt/tikr/blob/main/docs/de/privacy.md", openedUrl())
    }

    @Test
    fun privacyPolicyIsEnglishForOtherLanguages() {
        listOf("en", "fr", "zh").forEach {
            assertEquals("https://github.com/schrodt/tikr/blob/main/docs/en/privacy.md", privacyUrl(it))
        }
    }
}

/** Play-Version: kein „Unterstützen“ mit externen Bezahlwegen, Lizenz und Quellcode bleiben. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PlayDistributionTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createComposeRule()

    @Test
    fun fossBuildShowsSupport() {
        // Die Tests laufen gegen die foss-Variante (GitHub/F-Droid).
        assertEquals("foss", app.tikr.BuildConfig.DISTRIBUTION)
        assertEquals(true, app.tikr.BuildConfig.SUPPORT_LINKS)
    }

    @Test
    fun playHidesSupportLinksAndHint() {
        // Texte aus derselben Sprache wie die Oberfläche; feste deutsche Texte würden hier nie gefunden.
        var privacy = ""
        var support = ""
        var hint = ""
        compose.setContent {
            privacy = androidx.compose.ui.res.stringResource(app.tikr.R.string.about_privacy)
            support = androidx.compose.ui.res.stringResource(app.tikr.R.string.about_support_title)
            hint = androidx.compose.ui.res.stringResource(app.tikr.R.string.support_hint_title)
            androidx.compose.material3.MaterialTheme {
                // „Neu in Version …“ braucht den Container, sobald es zur gebauten Version Hinweise gibt.
                val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<TestApp>()
                androidx.compose.runtime.CompositionLocalProvider(LocalContainer provides app.container) {
                    androidx.compose.foundation.layout.Column {
                        SupportHintCard(nowMs = { Long.MAX_VALUE / 2 }, enabled = false)
                        AboutSection(deviceId = "abc", showSupport = false)
                    }
                }
            }
        }
        compose.onNodeWithText("MIT").assertExists()
        // Google Play verlangt die Datenschutzerklärung auch in der App.
        compose.onNodeWithText(privacy).assertExists()
        assertEquals(0, compose.onAllNodesWithText(support).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText("Ko-fi").fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(hint).fetchSemanticsNodes().size)
    }
}
