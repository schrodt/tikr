package app.tikr.health

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Merkt sich anhaltende Störungen, die nicht in der Zustell-Warteschlange stehen: abgelaufene Anmeldungen
 * und wiederholt fehlschlagende Abrufe. Je Schlüssel der Zeitpunkt, seit dem die Störung besteht.
 */
class HealthFlags(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())

    val flags: StateFlow<Map<String, Long>> = state.asStateFlow()
    val current: Map<String, Long> get() = state.value

    /** Störung festhalten; besteht sie schon, bleibt der erste Zeitpunkt. */
    @Synchronized
    fun mark(key: String, now: Long = System.currentTimeMillis()) {
        if (key in state.value) return
        prefs.edit().putLong(key, now).apply()
        state.value = state.value + (key to now)
    }

    @Synchronized
    fun clear(vararg keys: String) {
        if (keys.none { it in state.value }) return
        prefs.edit().apply { keys.forEach { remove(it) } }.apply()
        state.value = state.value - keys.toSet()
    }

    /** Ergebnis eines Versuchs festhalten: Fehler markieren, Erfolg aufheben. */
    fun record(key: String, failed: Boolean, now: Long = System.currentTimeMillis()) =
        if (failed) mark(key, now) else clear(key)

    private fun read(): Map<String, Long> = prefs.all.mapNotNull { (k, v) -> (v as? Long)?.let { k to it } }.toMap()

    companion object {
        const val PREFS = "health"
        const val TMETRIC_AUTH = "tmetric.auth"
        const val NEXTCLOUD_AUTH = "nextcloud.auth"
        const val NEXTCLOUD_SYNC = "nextcloud.sync"
        const val NEXTCLOUD_IMPORT = "nextcloud.import"
    }
}
