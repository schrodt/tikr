package app.tikr.premium

import android.content.Context
import app.tikr.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Funktionen, die in der Play-Version Premium brauchen. Neue Premium-Funktionen hier eintragen und in der
 * Oberfläche mit [app.tikr.ui.PremiumLock] umschließen bzw. mit [PremiumStore.has] prüfen.
 *
 * In der Version von GitHub und F-Droid („foss“) ist immer alles frei.
 */
enum class PremiumFeature

/**
 * Premium-Status. Bleibt nur auf dem Gerät (eigene Einstellungsdatei, nicht im Backup); in der Play-Version
 * setzt ihn später der Kauf über Google Play.
 *
 * @param alwaysUnlocked true in der foss-Variante.
 */
class PremiumStore(context: Context, val alwaysUnlocked: Boolean = BuildConfig.DISTRIBUTION != "play") {
    private val prefs = context.getSharedPreferences("premium", Context.MODE_PRIVATE)
    private val _unlocked = MutableStateFlow(alwaysUnlocked || prefs.getBoolean(KEY_PURCHASED, false))

    /** true, wenn alle Premium-Funktionen nutzbar sind. */
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    fun has(@Suppress("UNUSED_PARAMETER") feature: PremiumFeature): Boolean = _unlocked.value

    /** Vom Kauf bzw. „Käufe wiederherstellen“ gesetzt. In der foss-Variante ohne Wirkung. */
    fun setPurchased(purchased: Boolean) {
        prefs.edit().putBoolean(KEY_PURCHASED, purchased).apply()
        _unlocked.value = alwaysUnlocked || purchased
    }

    private companion object {
        const val KEY_PURCHASED = "purchased"
    }
}
