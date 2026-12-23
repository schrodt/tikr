package app.tikr.a11y

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.db.ProjectEntity
import app.tikr.ui.MainActivity
import app.tikr.ui.ProjectColors
import app.tikr.ui.TestApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tippflächen mindestens 48 × 48 dp: Hauptbildschirme. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class TouchTargetTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    /** Sichtbare bedienbare Elemente, deren Tippfläche (nicht die Zeichnung) zu klein ist. */
    private fun tooSmall(screen: String): List<String> {
        compose.waitForIdle()
        val d = app.resources.displayMetrics.density
        val found = mutableListOf<String>()
        fun walk(n: SemanticsNode) {
            if (n.config.getOrNull(SemanticsActions.OnClick) != null) {
                val t = n.touchBoundsInRoot
                // Aus dem Bild gescrollte Elemente haben keine Fläche.
                val visible = t.width > 0 && t.height > 0 && n.boundsInRoot.height >= n.size.height
                if (visible && (t.width < 47.5f * d || t.height < 47.5f * d))
                    found += "$screen: ${t.width / d}×${t.height / d} dp ${n.config}"
            }
            n.children.forEach(::walk)
        }
        walk(compose.onRoot().fetchSemanticsNode())
        return found
    }

    @Test
    fun targetsAreLargeEnough() {
        runBlocking { app.container.repository.saveProject(ProjectEntity("p1", "Website", color = ProjectColors[0])) }
        val found = mutableListOf<String>()
        found += tooSmall("Heute")
        for (tab in listOf("Einträge", "Berichte", "Projekte", "Optionen")) {
            compose.onAllNodesWithText(tab).onLast().performClick()
            found += tooSmall(tab)
        }
        assertEquals(emptyList<String>(), found)
    }
}
