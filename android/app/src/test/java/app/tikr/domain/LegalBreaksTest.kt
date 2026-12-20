package app.tikr.domain

import org.junit.Assert.assertEquals
import org.junit.Test

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class LegalBreaksTest {
    private fun h(h: Double) = (h * 3600).toLong()
    private fun m(m: Int) = m * 60L

    @Test
    fun thresholds() {
        assertEquals(0L, LegalBreaks.requiredSeconds(h(6.0)))
        assertEquals(m(20), LegalBreaks.requiredSeconds(h(6.0) + m(20)))
        assertEquals(m(30), LegalBreaks.requiredSeconds(h(8.0)))
        assertEquals(m(30), LegalBreaks.requiredSeconds(h(9.5)))   // 9 h Arbeit + 30 min Pause
        assertEquals(m(40), LegalBreaks.requiredSeconds(h(9.0) + m(40)))
        assertEquals(m(45), LegalBreaks.requiredSeconds(h(11.0)))
    }

    @Test
    fun neverReducesRecordedBreak() {
        assertEquals(m(60), LegalBreaks.apply(h(8.0), m(60)))
        assertEquals(m(30), LegalBreaks.apply(h(8.0), m(10)))
    }
}
