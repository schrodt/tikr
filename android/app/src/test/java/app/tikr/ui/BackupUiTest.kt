package app.tikr.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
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
import app.tikr.backup.RestoreItem
import app.tikr.data.db.TimeEntryEntity
import app.tikr.sync.Snapshot
import app.tikr.sync.SyncEntry
import androidx.compose.ui.unit.dp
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
            androidx.compose.material3.MaterialTheme { ImportDialog(BackupRead.Ok(file, newerMinor = true), syncActive = true, onDismiss = {}, onImport = { m, s, _, _ -> chosen = m to s }) }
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

    private fun shot(name: String) {
        val bmp = android.graphics.Bitmap.createBitmap(1233, 2200, android.graphics.Bitmap.Config.ARGB_8888)
        root!!.draw(android.graphics.Canvas(bmp))
        java.io.File("build/screenshots").apply { mkdirs() }.resolve("$name.png").outputStream().use {
            bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it)
        }
    }
    private var root: android.view.View? = null

    @androidx.compose.runtime.Composable
    private fun Page(content: @androidx.compose.runtime.Composable () -> Unit) {
        root = androidx.compose.ui.platform.LocalView.current
        androidx.compose.material3.MaterialTheme {
            androidx.compose.material3.Surface(Modifier.fillMaxSize()) { Column(Modifier.padding(16.dp)) { content() } }
        }
    }

    @Test
    fun choiceShowsTargetsAndLocksExisting() {
        val items = listOf(
            RestoreItem("a", RestoreItem.Kind.NEXTCLOUD, "Nextcloud", "alex · cloud.example.com", exists = true),
            RestoreItem("b", RestoreItem.Kind.CONNECTOR, "Mein Server", "tikr.example.com", exists = false),
            RestoreItem("c", RestoreItem.Kind.COMMAND_TOKEN, "", "", exists = false),
        )
        var keys by mutableStateOf(setOf("b", "c"))
        compose.setContent { Page { ConnectionChoice(items, keys) { keys = it } } }
        compose.onNodeWithText("tikr.example.com", substring = true).assertExists()
        compose.onNodeWithText("Token für Befehle anderer Apps").assertExists()
        compose.onNodeWithText("Schon vorhanden", substring = true).assertIsNotEnabled()
        compose.waitForIdle(); shot("71_backup_connections")
        compose.onNodeWithText("Mein Server").performClick()
        assertEquals(setOf("c"), keys)
    }

    @Test
    fun newPasswordExplainsWhatIsMissing() {
        compose.setContent { Page { NewPassword("kurz", {}, "anders", {}, busy = false) } }
        compose.onNodeWithText("Mindestens 12 Zeichen").assertExists()
        compose.onNodeWithText("Die Passwörter stimmen nicht überein").assertExists()
        compose.onNodeWithText("tikr speichert es nicht", substring = true).assertExists()
        compose.waitForIdle(); shot("72_backup_password")
    }

    @Test
    fun unlockShowsWrongPasswordAndUnsupported() {
        var supported by mutableStateOf(true)
        var clicked = false
        compose.setContent { Page { UnlockConnections(supported, "falsch", {}, wrong = true, busy = false) { clicked = true } } }
        compose.onNodeWithText("Passwort falsch oder Datei beschädigt").assertExists()
        compose.onNodeWithText("Entschlüsseln").performClick()
        assertEquals(true, clicked)
        supported = false
        compose.onNodeWithText("nicht entschlüsseln", substring = true).assertExists()
        assertEquals(0, compose.onAllNodesWithText("Entschlüsseln").fetchSemanticsNodes().size)
    }
}
