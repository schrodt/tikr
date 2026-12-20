package app.tikr.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class CommandParseTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val today = LocalDate.of(2026, 12, 1)
    private val expected = 1_796_108_400_000L // 2026-12-01T08:00:00+01:00

    @Test
    fun acceptsSeveralFormats() {
        assertEquals(expected, CommandReceiver.parseTime("2026-12-01T08:00:00+01:00", zone, today))
        assertEquals(expected, CommandReceiver.parseTime("2026-12-01T08:00", zone, today))
        assertEquals(expected, CommandReceiver.parseTime("08:00", zone, today))
        assertEquals(expected, CommandReceiver.parseTime("$expected", zone, today))
        assertNull(CommandReceiver.parseTime("gestern", zone, today))
        assertNull(CommandReceiver.parseTime(null, zone, today))
    }
}
