package app.tikr.domain

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.util.Locale

class DurationStyleTest {
    @After fun reset() { DurationStyle.decimal = false }

    @Test
    fun hoursAndMinutesByDefault() {
        assertFalse(DurationStyle.decimal)
        assertEquals("1:45", DurationStyle.format(6300, Locale.GERMANY))
        assertEquals("−0:30", DurationStyle.format(-1800, Locale.GERMANY))
    }

    @Test
    fun decimalHours() {
        DurationStyle.decimal = true
        assertEquals("1,75", DurationStyle.format(6300, Locale.GERMANY))
        assertEquals("1.33", DurationStyle.format(4800, Locale.US))
        assertEquals("−0,50", DurationStyle.format(-1800, Locale.GERMANY))
        assertEquals("0,00", DurationStyle.format(-10, Locale.GERMANY))
        // Summen aus Sekunden: dreimal 1:20 h sind 4,00 h, nicht 3 × 1,33.
        assertEquals("4,00", DurationStyle.format(3 * 4800L, Locale.GERMANY))
    }
}
