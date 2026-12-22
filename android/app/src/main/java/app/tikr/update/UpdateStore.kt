package app.tikr.update

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Ergebnis der letzten Suche. Bleibt auf dem Gerät und gehört nicht ins Backup. */
class UpdateStore(context: Context) {
    data class State(
        val checkedAt: Long = 0,
        /** Die letzte Suche ist gescheitert (kein Netz, Rate-Limit …). */
        val failed: Boolean = false,
        val release: UpdateCheck.Release? = null,
        /** Version, deren Hinweis ausgeblendet wurde. */
        val hidden: String = "",
    ) {
        /** Die gefundene Version, falls sie (noch) neuer als [installed] ist. */
        fun available(installed: String): UpdateCheck.Release? =
            release?.takeIf { UpdateCheck.isNewer(it.version, installed) }

        /** Für Karte und Benachrichtigung: verfügbar und nicht ausgeblendet. */
        fun hint(installed: String): UpdateCheck.Release? = available(installed)?.takeIf { it.version != hidden }
    }

    private val prefs = context.getSharedPreferences("update_check", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<State> = _state

    private fun load(): State {
        val version = prefs.getString("version", null)
        val url = prefs.getString("url", null)
        return State(
            checkedAt = prefs.getLong("checked_at", 0),
            failed = prefs.getBoolean("failed", false),
            release = if (version != null && url != null) UpdateCheck.Release(version, url) else null,
            hidden = prefs.getString("hidden", "") ?: "",
        )
    }

    private fun save(next: State) {
        prefs.edit()
            .putLong("checked_at", next.checkedAt)
            .putBoolean("failed", next.failed)
            .putString("version", next.release?.version)
            .putString("url", next.release?.url)
            .putString("hidden", next.hidden)
            .apply()
        _state.value = next
    }

    @Synchronized
    fun found(release: UpdateCheck.Release?, now: Long) =
        save(_state.value.copy(checkedAt = now, failed = false, release = release))

    /** Ein früher gefundenes Update bleibt stehen. */
    @Synchronized
    fun failed() = save(_state.value.copy(failed = true))

    @Synchronized
    fun hide(version: String) = save(_state.value.copy(hidden = version))
}
