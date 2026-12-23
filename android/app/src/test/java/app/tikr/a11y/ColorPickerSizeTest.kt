package app.tikr.a11y

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import app.tikr.ui.COLOR_SWATCH
import app.tikr.ui.ColorPicker
import app.tikr.ui.ProjectColors
import app.tikr.ui.TestApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Farbauswahl im Projekt-Dialog (einzeln, weil der Dialog mit Textfeld im Test nie zur Ruhe kommt). */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class ColorPickerSizeTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun swatchesAreLargeEnoughAndSelectable() {
        var picked = 0L
        compose.setContent { ColorPicker(ProjectColors, ProjectColors[0]) { picked = it } }
        val swatches = compose.onAllNodesWithTag(COLOR_SWATCH)
        assertEquals(ProjectColors.size, swatches.fetchSemanticsNodes().size)
        repeat(ProjectColors.size) { swatches[it].assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp) }
        swatches[2].performClick()
        assertEquals(ProjectColors[2], picked)
    }
}
