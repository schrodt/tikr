package app.tikr.ui

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Regel für den Unterstützen-Hinweis (#7). */
class SupportHintRuleTest {
    private val day = 24L * 60 * 60 * 1000
    private val first = 1_000_000_000_000L

    @Test fun hiddenDuringFirst30Days() {
        val s = SupportHint.State(first, 0, false)
        assertFalse(SupportHint.shouldShow(s, first + 29 * day))
        assertTrue(SupportHint.shouldShow(s, first + 30 * day))
    }

    @Test fun snoozeHidesFor90Days() {
        val now = first + 40 * day
        val s = SupportHint.State(first, now + SupportHint.SNOOZE_MS, false)
        assertFalse(SupportHint.shouldShow(s, now + 89 * day))
        assertTrue(SupportHint.shouldShow(s, now + 90 * day))
    }

    @Test fun dismissedNeverShows() {
        assertFalse(SupportHint.shouldShow(SupportHint.State(first, 0, true), first + 1000 * day))
    }
}

/** Karte und Knöpfe. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "de-w411dp-h891dp-xxhdpi")
class SupportHintCardTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val day = 24L * 60 * 60 * 1000
    private val now = 2_000_000_000_000L
    private fun prefs() = ctx.getSharedPreferences("support_hint", Context.MODE_PRIVATE)

    private fun show() = compose.setContent {
        androidx.compose.runtime.CompositionLocalProvider(LocalContainer provides (ctx as app.tikr.TikrApp).container) {
            TikrTheme { androidx.compose.material3.Surface { SupportHintCard(nowMs = { now }) } }
        }
    }

    @Test fun notShownOnFirstStart() {
        show()
        assertEquals(0, compose.onAllNodesWithText("Gefällt dir tikr?").fetchSemanticsNodes().size)
        assertEquals(now, prefs().getLong("first_seen", 0))
    }

    @Test fun laterSnoozes90Days() {
        prefs().edit().putLong("first_seen", now - 31 * day).commit()
        show()
        compose.onNodeWithText("Gefällt dir tikr?").assertIsDisplayed()
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        java.io.File("build/screenshots").apply { mkdirs() }.resolve("81_support_hint.png").outputStream().use {
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
        compose.onNodeWithText("Später erinnern").performClick()
        assertEquals(0, compose.onAllNodesWithText("Gefällt dir tikr?").fetchSemanticsNodes().size)
        assertEquals(now + SupportHint.SNOOZE_MS, prefs().getLong("snooze_until", 0))
    }

    @Test fun neverDismissesPermanently() {
        prefs().edit().putLong("first_seen", now - 31 * day).commit()
        show()
        compose.onNodeWithText("Nicht mehr anzeigen").performClick()
        assertTrue(prefs().getBoolean("dismissed", false))
    }
}
