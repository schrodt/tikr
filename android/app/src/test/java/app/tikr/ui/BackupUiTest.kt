package app.tikr.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.tikr.backup.BackupFile
import app.tikr.backup.BackupRead
import app.tikr.backup.ImportMode
import app.tikr.data.db.TimeEntryEntity
import app.tikr.sync.Snapshot
import app.tikr.sync.SyncEntry
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Backup-Bereich in „Daten & Export“. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class BackupSectionTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun waitForText(text: String, substring: Boolean = false) =
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty() }

    @Test
    fun backupButtonsInDataSection() {
        waitForText("Kommen")
        compose.onAllNodesWithText("Optionen").onFirst().performClick()
        waitForText("Backup · CSV", substring = true)
        compose.onNodeWithText("Daten & Export").performClick()
        compose.onNodeWithText("Backup erstellen").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Backup einspielen").performScrollTo().assertIsDisplayed()
        compose.waitForIdle()
        val view = compose.activity.window.decorView
        val bmp = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        java.io.File("build/screenshots").apply { mkdirs() }.resolve("70_backup.png").outputStream().use {
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}

/** Vorschau und Moduswahl beim Einspielen. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "de-w411dp-h891dp-xxhdpi")
class BackupImportDialogTest {
    @get:Rule val compose = createComposeRule()

    private val file = BackupFile(
        appVersion = "0.7.0",
        createdAt = 1_766_200_000_000L,
        data = Snapshot(
            exportedAt = 0, deviceId = "",
            entries = listOf(1, 2).map {
                SyncEntry(TimeEntryEntity("e$it", null, 1_766_000_000_000L + it * 3_600_000L, 1_766_000_000_000L + it * 3_700_000L,
                    zoneId = "Europe/Berlin", createdAt = 0, updatedAt = 0))
            },
        ),
        settings = null,
    )

    @Test
    fun replaceNeedsConfirmation() {
        var chosen: Pair<ImportMode, Boolean>? = null
        compose.setContent {
            androidx.compose.material3.MaterialTheme { ImportDialog(BackupRead.Ok(file, newerMinor = true), syncActive = true, onDismiss = {}, onImport = { m, s -> chosen = m to s }) }
        }
        compose.onNodeWithText("2 Einträge", substring = true).assertExists()
        compose.onNodeWithText("tikr 0.7.0", substring = true).assertExists()
        compose.onNodeWithText("neueren tikr-Version", substring = true).assertExists()
        // Ohne Einstellungen im Backup kein Haken
        assertEquals(0, compose.onAllNodesWithText("Einstellungen übernehmen", substring = true).fetchSemanticsNodes().size)
        compose.onNodeWithText("Ersetzen").performClick()
        compose.onNodeWithText("aus der Nextcloud zurückkommen", substring = true).assertExists()
        compose.onNodeWithText("Einspielen").performClick()
        assertEquals(null, chosen)
        compose.onNodeWithText("lässt sich nicht rückgängig machen", substring = true).assertExists()
        compose.onAllNodesWithText("Ersetzen").fetchSemanticsNodes().let { assert(it.size >= 2) }
        compose.onAllNodesWithText("Ersetzen")[compose.onAllNodesWithText("Ersetzen").fetchSemanticsNodes().size - 1].performClick()
        assertEquals(ImportMode.REPLACE to false, chosen)
    }
}
