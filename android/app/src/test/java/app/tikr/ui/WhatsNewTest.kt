package app.tikr.ui

import android.content.Context
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import app.tikr.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** „Neu in Version …“ nach einem Update. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class WhatsNewTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    @Test
    fun rules() {
        assertEquals("0.7.0", WhatsNew.baseVersion("0.7.0-rc1"))
        assertNotNull(WhatsNew.notesFor("0.7.0-rc2"))
        assertNull(WhatsNew.notesFor("0.6.2"))
        // Update von 0.6.x: zeigen; Neuinstallation: nicht; schon gesehen (auch als Vorabversion): nicht.
        assertTrue(WhatsNew.pending("0.7.0", "0.6.2", existingUser = true))
        assertTrue(WhatsNew.pending("0.7.0", null, existingUser = true))
        assertFalse(WhatsNew.pending("0.7.0", null, existingUser = false))
        assertFalse(WhatsNew.pending("0.7.0", "0.7.0-rc1", existingUser = true))
        assertFalse(WhatsNew.pending("0.6.2", "0.6.1", existingUser = true))
        assertTrue(WhatsNew.pending("0.8.0-rc1", "0.7.1", existingUser = true))
        assertFalse(WhatsNew.pending("0.8.0", "0.8.0-rc1", existingUser = true))
    }

    @Test
    fun usedBeforeFromStoredSettings() {
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("support_hint", Context.MODE_PRIVATE).edit().clear().commit()
        assertFalse(WhatsNew.usedBefore(app))
        // Geräte-ID und Sprache entstehen schon beim ersten Start: noch keine frühere Nutzung.
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit()
            .putString("device_id", "x").putString("app_language", "de").commit()
        assertFalse(WhatsNew.usedBefore(app))
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("weekly_target_minutes", 2400).commit()
        assertTrue(WhatsNew.usedBefore(app))
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("support_hint", Context.MODE_PRIVATE).edit().putLong("first_seen", 1).commit()
        assertTrue(WhatsNew.usedBefore(app))
    }

    /** Wie beim echten Start einer Version mit Hinweisen (die Test-App selbst hat 0.1.0). */
    @Test
    fun startupWithRealVersion() {
        val c = app.container
        // Neuinstallation: nur Geräte-ID und Sprache gespeichert → kein Dialog.
        app.getSharedPreferences("whats_new", Context.MODE_PRIVATE).edit().clear().commit()
        app.getSharedPreferences("support_hint", Context.MODE_PRIVATE).edit().clear().commit()
        c.whatsNew.value = false
        c.checkWhatsNew("0.7.0")
        assertFalse(c.whatsNew.value)
        // Update von 0.6.2 mit eigenen Einstellungen → Dialog genau einmal.
        app.getSharedPreferences("whats_new", Context.MODE_PRIVATE).edit().putString("last_seen", "0.6.2").commit()
        app.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putInt("weekly_target_minutes", 2400).commit()
        c.checkWhatsNew("0.7.0")
        assertTrue(c.whatsNew.value)
        c.whatsNew.value = false
        c.checkWhatsNew("0.7.0")
        assertFalse(c.whatsNew.value)
    }

    @Test
    fun noDialogOnFreshInstall() {
        assertEquals(0, compose.onAllNodesWithText("Los geht’s").fetchSemanticsNodes().size)
        assertFalse(app.container.whatsNew.value)
    }
}

/** Darstellung des Dialogs für 0.8.0 (die Test-App hat Version 0.1.0). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class WhatsNewDialogTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    @Test
    fun showsAllNotesAndCloses() {
        val res = compose.activity.resources
        val notes = res.getStringArray(R.array.whats_new_0_8_0)
        assertEquals(7, notes.size)
        var open by androidx.compose.runtime.mutableStateOf(true)
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(LocalContainer provides app.container) {
                TikrTheme { if (open) WhatsNewDialog("0.8.0") { open = false } }
            }
        }
        compose.onNodeWithText(res.getString(R.string.whats_new_title, "0.8.0")).assertExists()
        notes.forEach { note ->
            val (head, body) = WhatsNew.split(note)
            assertNotNull(head)
            compose.onNodeWithText(head!!, useUnmergedTree = true).assertExists()
            compose.onNodeWithText(body, useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithText(res.getString(R.string.whats_new_ok)).performClick()
        compose.waitForIdle()
        assertFalse(open)
    }
}
