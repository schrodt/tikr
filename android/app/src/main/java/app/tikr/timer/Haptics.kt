package app.tikr.timer

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import app.tikr.TikrApp
import app.tikr.data.db.TimeEntryEntity

/**
 * Vibration als Rückmeldung beim Stempeln (#19), damit man ohne Hinsehen weiß, was passiert ist.
 * Nur, wenn in tikr eingeschaltet und die Vibration bei Berührung in Android nicht abgeschaltet ist.
 */
object Haptics {
    enum class Event(val pattern: LongArray) {
        /** Kommen: einmal kurz. */
        CLOCK_IN(longArrayOf(0, 50)),
        /** Gehen: zweimal kurz. */
        CLOCK_OUT(longArrayOf(0, 50, 100, 50)),
        /** Pause beginnt: einmal lang. */
        PAUSE_START(longArrayOf(0, 200)),
        /** Pause endet: lang, dann kurz. */
        PAUSE_END(longArrayOf(0, 200, 100, 50)),
        /** Projektwechsel: dreimal sehr kurz. */
        SWITCH(longArrayOf(0, 30, 60, 30, 60, 30)),
    }

    /** Leitet aus dem Zustand vorher und nachher ab, was passiert ist; null = nichts geändert. */
    fun eventFor(before: TimeEntryEntity?, after: TimeEntryEntity?): Event? = when {
        before == null && after == null -> null
        before == null -> Event.CLOCK_IN
        after == null -> Event.CLOCK_OUT
        before.id != after.id -> Event.SWITCH
        before.pauseStartedAtMs == null && after.pauseStartedAtMs != null -> Event.PAUSE_START
        before.pauseStartedAtMs != null && after.pauseStartedAtMs == null -> Event.PAUSE_END
        else -> null
    }

    /** Führt eine Timer-Aktion aus und vibriert passend dazu. */
    suspend fun <T> around(context: Context, action: suspend () -> T): T {
        val container = (context.applicationContext as TikrApp).container
        val repo = container.repository
        val before = repo.getRunning()
        val result = action()
        if (container.settings.settings.value.vibrate) {
            eventFor(before, repo.getRunning())?.let { vibrate(context, it) }
        }
        return result
    }

    fun vibrate(context: Context, event: Event) {
        if (!systemHapticsEnabled(context)) return
        val vibrator = vibrator(context) ?: return
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createWaveform(event.pattern, -1))
    }

    private fun systemHapticsEnabled(context: Context): Boolean =
        runCatching { Settings.System.getInt(context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1) != 0 }
            .getOrDefault(true)

    @Suppress("DEPRECATION")
    private fun vibrator(context: Context): Vibrator? =
        if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        }
}
