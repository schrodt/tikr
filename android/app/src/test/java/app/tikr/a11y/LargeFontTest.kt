package app.tikr.a11y

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import app.tikr.R
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.ui.MainActivity
import app.tikr.ui.TestApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Große Systemschrift (#15): Auf den Bildschirmen darf kein Wort mitten durchbrechen und kein Text
 * abgeschnitten werden. Bilder zum Ansehen landen in `build/large-font/`.
 */
abstract class LargeFontBase(private val tag: String) {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val found = linkedSetOf<String>()

    private fun check(screen: String) {
        compose.waitForIdle()
        val v = compose.activity.window.decorView
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/large-font").apply { mkdirs() }.resolve("$tag-$screen.png").outputStream()
            .use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // „Weiter“ in der Zeitraumwahl darf nicht aus dem Bild geschoben werden.
        compose.onAllNodes(hasContentDescription("Weiter"), useUnmergedTree = true).fetchSemanticsNodes().forEach {
            if (it.boundsInRoot.width < 20 * app.resources.displayMetrics.density) found += "$screen: „Weiter“ nicht sichtbar"
        }
        val texts = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
        compose.onAllNodes(texts, useUnmergedTree = true).fetchSemanticsNodes().forEach { node -> problem(node)?.let { found += "$screen: $it" } }
    }

    private fun problem(node: SemanticsNode): String? {
        val results = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(results)
        val r = results.firstOrNull() ?: return null
        val text = r.layoutInput.text.text
        // Die Geräte-ID ist ein einziges langes Wort und darf umbrechen.
        if (text.startsWith("Geräte-ID")) return null
        for (line in 0 until r.lineCount - 1) {
            val end = r.getLineEnd(line)
            if (end in 1 until text.length && text[end - 1].isLetterOrDigit() && text[end].isLetterOrDigit()) return "Wortbruch „$text“"
        }
        if ((0 until r.lineCount).any { r.isLineEllipsized(it) }) return "gekürzt „$text“"
        if (r.didOverflowHeight || r.lineCount > 0 && r.getLineEnd(r.lineCount - 1, visibleEnd = true) < text.trimEnd().length) return "abgeschnitten „$text“"
        return null
    }

    private fun tap(text: String) {
        compose.onAllNodes(hasText(text) and hasClickAction()).onLast().performClick()
    }

    private fun setUp() = runBlocking {
        val r = app.container.repository
        r.saveClient(ClientEntity("c1", "Muster GmbH"))
        listOf("Website-Relaunch", "Support", "Interne Meetings").forEachIndexed { i, n ->
            r.saveProject(ProjectEntity("p$i", n, clientId = "c1", color = 0xFF1F5F8B))
            r.startTimer(projectId = "p$i", startAtMs = System.currentTimeMillis() - (4 - i) * 1800_000L)
            r.stopTimer()
        }
    }

    @Test fun screensStayReadable() {
        setUp()
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Kommen").fetchSemanticsNodes().isNotEmpty() }
        check("heute-aus")
        runBlocking { app.container.repository.startTimer(projectId = "p0", note = "Navigation", startAtMs = System.currentTimeMillis() - 3600_000L) }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Gehen").fetchSemanticsNodes().isNotEmpty() }
        check("heute-ein")
        tap("Einträge"); check("eintraege")
        compose.onAllNodes(hasContentDescription(app.getString(R.string.entries_add))).onLast().performClick()
        check("eintrag-bearbeiten")
        compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        tap("Berichte"); check("berichte-woche")
        tap("Monat"); check("berichte-monat")
        tap("Jahr"); check("berichte-jahr")
        tap("Projekte"); check("projekte")
        tap("Optionen"); check("optionen")
        listOf("Arbeitszeit", "Verbindungen", "Darstellung", "Daten & Export", "Über tikr").forEach { section ->
            tap("Optionen")
            compose.onAllNodes(hasText(section, substring = true) and hasClickAction()).onFirst().performClick()
            check("optionen-" + section.substringBefore(' '))
            compose.activityRule.scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            compose.waitForIdle()
        }
        assertEquals("", found.joinToString("\n"))
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "de-w360dp-h2400dp-xhdpi", fontScale = 1.0f)
class LargeFont100Test : LargeFontBase("100")

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "de-w360dp-h2400dp-xhdpi", fontScale = 1.3f)
class LargeFont130Test : LargeFontBase("130")

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "de-w360dp-h2400dp-xhdpi", fontScale = 2.0f)
class LargeFont200Test : LargeFontBase("200")
