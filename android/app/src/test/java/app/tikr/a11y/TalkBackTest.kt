package app.tikr.a11y

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.EntryDraft
import app.tikr.data.db.ClientEntity
import app.tikr.data.db.ProjectEntity
import app.tikr.ui.Fmt
import app.tikr.ui.MainActivity
import app.tikr.ui.TestApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Prüft, was TalkBack vorliest: Dauern als Wörter, Zeilen als ein Satz, Überschriften, keine unbeschrifteten
 * Knöpfe. Schreibt zusätzlich den Semantik-Baum je Bildschirm nach build/a11y-audit (zur Durchsicht).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TalkBackTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    private fun dump(name: String) {
        compose.waitForIdle()
        File("build/a11y-audit").apply { mkdirs() }.resolve("$name.txt")
            .writeText(compose.onRoot().printToString(maxDepth = 100))
    }

    private fun desc(text: String) =
        compose.onAllNodesWithContentDescription(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    /** Bedienbare Elemente ohne Text und ohne Beschreibung – TalkBack sagt dann nur „unbeschriftet“. */
    private fun unlabeledClickables(): List<String> {
        val all = mutableListOf<SemanticsNode>()
        fun walk(n: SemanticsNode) { all += n; n.children.forEach(::walk) }
        walk(compose.onRoot().fetchSemanticsNode())
        return all.filter { it.config.getOrNull(SemanticsActions.OnClick) != null }
            .filter {
                it.config.getOrNull(SemanticsProperties.Text).isNullOrEmpty() &&
                    it.config.getOrNull(SemanticsProperties.ContentDescription).isNullOrEmpty()
            }
            .map { it.toString() }
    }

    private fun headings() =
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)).fetchSemanticsNodes().size

    @Test
    fun screensReadWell() {
        runBlocking {
            val repo = app.container.repository
            repo.saveClient(ClientEntity("c1", "Muster GmbH"))
            repo.saveProject(ProjectEntity("p1", "Website", clientId = "c1", color = 0xFF1F5F8B))
            val zone = ZoneId.systemDefault()
            fun at(d: LocalDate, h: Int) = d.atTime(LocalTime.of(h, 0)).atZone(zone).toInstant().toEpochMilli()
            val y = LocalDate.now(zone).minusDays(1)
            repo.saveEntry(EntryDraft(projectId = "p1", startEpochMs = at(y, 8), endEpochMs = at(y, 12), note = "Startseite", tagNames = listOf("Design")))
            // Höchstens eine Stunde zurück, aber nie vor Mitternacht – sonst fehlt „Projekte heute“.
            val nowMs = System.currentTimeMillis()
            val sinceMidnight = nowMs - LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
            repo.startTimer(projectId = "p1", note = "Navigation", startAtMs = nowMs - minOf(3600_000L, sinceMidnight / 2))
        }
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Gehen").fetchSemanticsNodes().isNotEmpty() }
        dump("1_heute")
        // Ring als ein Satz, Dauer in Worten
        assertTrue(desc("Heute gearbeitet: ") && desc(" von 8 Stunden"))
        assertTrue(desc("Läuft seit"))
        // Laufender Eintrag mit Projekt und Notiz
        assertTrue(desc("Website · Muster GmbH, Navigation"))
        // Saldo und Wochentage
        assertTrue(desc("Saldo minus"))
        assertTrue(compose.onAllNodesWithContentDescription("Montag", substring = true).fetchSemanticsNodes().isNotEmpty())
        assertTrue(headings() >= 3)
        assertEquals(emptyList<String>(), unlabeledClickables())

        compose.onAllNodesWithText("Einträge").onLast().performClick(); dump("2_eintraege")
        assertTrue(desc("bis läuft"))
        assertTrue(headings() >= 2)
        assertEquals(emptyList<String>(), unlabeledClickables())

        compose.onAllNodesWithText("Berichte").onLast().performClick(); dump("3_berichte")
        assertTrue(desc("Ist: ") && desc("Soll: 40 Stunden"))
        assertTrue(desc("CSV (Excel): Teilen"))
        assertEquals(emptyList<String>(), unlabeledClickables())

        compose.onAllNodesWithText("Projekte").onLast().performClick(); dump("4_projekte")
        assertEquals(emptyList<String>(), unlabeledClickables())
        compose.onAllNodesWithText("Optionen").onLast().performClick(); dump("5_optionen")
        assertEquals(emptyList<String>(), unlabeledClickables())
    }

    @Test
    fun spokenDurations() {
        assertEquals("0 Minuten", Fmt.spoken(0))
        assertEquals("1 Minute", Fmt.spoken(60))
        assertEquals("1 Stunde", Fmt.spoken(3600))
        assertEquals("2 Stunden 5 Minuten", Fmt.spoken(2 * 3600 + 5 * 60))
        assertEquals("7 Stunden", Fmt.spoken(-7 * 3600))
    }
}
