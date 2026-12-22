package app.tikr.domain

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import kotlin.math.abs

/**
 * Schreibweise von Dauern: Stunden:Minuten (1:45) oder Dezimalstunden (1,75). Gesetzt aus den
 * Einstellungen; Summen werden immer aus Sekunden berechnet und erst hier gerundet.
 */
object DurationStyle {
    var decimal by mutableStateOf(false)

    /** Ohne Einheit, mit „−“ bei negativen Werten. */
    fun format(seconds: Long, locale: Locale): String {
        val s = abs(seconds)
        val text = if (decimal) String.format(locale, "%.2f", s / 3600.0)
        else "%d:%02d".format(s / 3600, (s % 3600) / 60)
        // Kein „−0,00“, wenn alles weggerundet wird.
        val zero = text.none { it in '1'..'9' }
        return if (seconds < 0 && !zero) "−$text" else text
    }
}
