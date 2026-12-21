package app.tikr.tmetric

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

/**
 * Zuletzt geladene TMetric-Projekte je Konto. Damit kann die App auch ohne Netz anzeigen, welche tikr-Projekte
 * kein Gegenstück in TMetric haben, und der Dialog „Neues Projekt“ eine Auswahl anbieten.
 */
object TMetricProjectCache {
    private const val PREFS = "tmetric_projects"
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(TMetricProject.serializer())
    private val _version = MutableStateFlow(0)

    /** Ändert sich bei jedem Speichern, damit Anzeigen neu berechnet werden. */
    val version: StateFlow<Int> = _version

    fun get(context: Context, accountId: Long): List<TMetricProject>? {
        if (accountId == 0L) return null
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(accountId.toString(), null) ?: return null
        return runCatching { json.decodeFromString(serializer, raw) }.getOrNull()
    }

    /** Ob die gespeicherte Liste älter als [maxAgeMs] ist (oder fehlt). */
    fun stale(context: Context, accountId: Long, maxAgeMs: Long = 6 * 60 * 60 * 1000L): Boolean {
        val at = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("$accountId.at", 0)
        return System.currentTimeMillis() - at > maxAgeMs
    }

    fun put(context: Context, accountId: Long, projects: List<TMetricProject>) {
        if (accountId == 0L) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(accountId.toString(), json.encodeToString(serializer, projects))
            .putLong("$accountId.at", System.currentTimeMillis())
            .apply()
        _version.value++
    }
}
