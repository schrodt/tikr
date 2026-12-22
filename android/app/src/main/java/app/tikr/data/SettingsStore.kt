package app.tikr.data

import android.content.Context
import app.tikr.domain.DurationStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.DayOfWeek
import java.util.UUID

/** Hell, dunkel oder wie im System eingestellt. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** Farben für Farbsehschwächen: Standard, Rot-Grün-sicher (Blau/Orange) oder Blau-Gelb-sicher (Türkis/Magenta). */
enum class ColorVision { STANDARD, RED_GREEN, BLUE_YELLOW }

data class AppSettings(
    val deviceId: String,
    /** Wöchentliche Sollarbeitszeit in Minuten. */
    val weeklyTargetMinutes: Int = 40 * 60,
    val workdays: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
    ),
    /** Wenn gesetzt, müssen Befehle von außen (Tasker etc.) dieses Token im Extra "token" mitsenden. */
    val commandToken: String = "",
    /**
     * Es war ein Token gesetzt, das nach einer Wiederherstellung aus dem Android-Backup fehlt. Bis ein neues gesetzt
     * oder bewusst darauf verzichtet wird, lehnt tikr Befehle ab, statt sie plötzlich von jeder App anzunehmen.
     */
    val commandTokenMissing: Boolean = false,
    val showTimerNotification: Boolean = true,
    /** Gesetzliche Mindestpausen (ArbZG) beim Ausstempeln automatisch ergänzen. */
    val autoLegalBreaks: Boolean = true,
    /** Name, der auf PDF-Berichten erscheint. */
    val reportName: String = "",
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Farben aus dem Hintergrundbild übernehmen (Android 12+), statt der Markenfarben. */
    val dynamicColors: Boolean = false,
    /** Timer-Einträge, die netto kürzer sind, werden beim Stoppen oder Wechseln verworfen. 0 = nie verwerfen. */
    val minEntryMinutes: Int = 1,
    /** Benachrichtigen, wenn ein Problem mit einer Verbindung länger als einen Tag besteht. */
    val notifyProblems: Boolean = false,
    /** Barrierefreiheit: Farben für Farbsehschwächen. */
    val colorVision: ColorVision = ColorVision.STANDARD,
    /** Barrierefreiheit: hoher Kontrast (reines Weiß/Schwarz, dunklere Schrift, Rahmen). */
    val highContrast: Boolean = false,
    /** Barrierefreiheit: Vibration beim Kommen, Gehen, bei Pause und Projektwechsel. */
    val vibrate: Boolean = false,
    /** Täglich nach einer neuen Version der GitHub-APK suchen. */
    val checkUpdates: Boolean = true,
    /** Auch Vorabversionen (rc, beta, alpha) melden. */
    val updatePrereleases: Boolean = false,
    /** Dauern als Dezimalstunden (1,75 h) statt Stunden:Minuten (1:45 h). */
    val decimalHours: Boolean = false,
    /** Erinnerung „Noch eingestempelt?“ nach dieser Anwesenheit. */
    val remindLong: Boolean = false,
    val remindLongHours: Int = 10,
    /** Erinnerung zu einer Uhrzeit, wenn noch eingestempelt (Minuten seit Mitternacht). */
    val remindClockOut: Boolean = false,
    val remindClockOutMinute: Int = 18 * 60,
    /** Erinnerung an Arbeitstagen, wenn noch nichts erfasst ist. */
    val remindClockIn: Boolean = false,
    val remindClockInMinute: Int = 9 * 60,
)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Vom Android-Backup ausgenommen, siehe `backup_rules.xml`. */
    private val secrets = context.getSharedPreferences(SECRETS, Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load().also { DurationStyle.decimal = it.decimalHours })
    val settings: StateFlow<AppSettings> = state.asStateFlow()

    val current: AppSettings get() = state.value

    /** Befehls-Token früherer Versionen auslagern; es stand bei den übrigen Einstellungen. */
    private fun moveCommandToken() {
        val old = prefs.getString("command_token", null) ?: return
        if (old.isNotEmpty() && secrets.getString("command_token", "").isNullOrEmpty()) {
            secrets.edit().putString("command_token", old).commit()
            prefs.edit().putBoolean("command_token_set", true).commit()
        }
        prefs.edit().remove("command_token").commit()
    }

    private fun load(): AppSettings {
        moveCommandToken()
        val commandToken = secrets.getString("command_token", "") ?: ""
        val deviceId = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also {
            prefs.edit().putString("device_id", it).apply()
        }
        val workdays = prefs.getStringSet("workdays", null)
            ?.mapNotNull { runCatching { DayOfWeek.valueOf(it) }.getOrNull() }?.toSet()
        val defaults = AppSettings(deviceId)
        return AppSettings(
            deviceId = deviceId,
            weeklyTargetMinutes = prefs.getInt("weekly_target_minutes", defaults.weeklyTargetMinutes),
            workdays = workdays ?: defaults.workdays,
            commandToken = commandToken,
            commandTokenMissing = commandToken.isEmpty() && prefs.getBoolean("command_token_set", false),
            showTimerNotification = prefs.getBoolean("show_timer_notification", true),
            autoLegalBreaks = prefs.getBoolean("auto_legal_breaks", true),
            reportName = prefs.getString("report_name", "") ?: "",
            themeMode = prefs.getString("theme_mode", null)?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.SYSTEM,
            dynamicColors = prefs.getBoolean("dynamic_colors", false),
            minEntryMinutes = prefs.getInt("min_entry_minutes", defaults.minEntryMinutes),
            notifyProblems = prefs.getBoolean("notify_problems", false),
            colorVision = prefs.getString("color_vision", null)?.let { runCatching { ColorVision.valueOf(it) }.getOrNull() } ?: ColorVision.STANDARD,
            highContrast = prefs.getBoolean("high_contrast", false),
            vibrate = prefs.getBoolean("vibrate", false),
            checkUpdates = prefs.getBoolean("check_updates", true),
            updatePrereleases = prefs.getBoolean("update_prereleases", false),
            decimalHours = prefs.getBoolean("decimal_hours", false),
            remindLong = prefs.getBoolean("remind_long", false),
            remindLongHours = prefs.getInt("remind_long_hours", defaults.remindLongHours),
            remindClockOut = prefs.getBoolean("remind_clock_out", false),
            remindClockOutMinute = prefs.getInt("remind_clock_out_minute", defaults.remindClockOutMinute),
            remindClockIn = prefs.getBoolean("remind_clock_in", false),
            remindClockInMinute = prefs.getInt("remind_clock_in_minute", defaults.remindClockInMinute),
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(state.value).let { if (it.commandToken.isEmpty()) it else it.copy(commandTokenMissing = false) }
        if (next.commandToken != state.value.commandToken) secrets.edit().putString("command_token", next.commandToken).apply()
        prefs.edit()
            .putInt("weekly_target_minutes", next.weeklyTargetMinutes)
            .putStringSet("workdays", next.workdays.map { it.name }.toSet())
            .putBoolean("command_token_set", next.commandToken.isNotEmpty() || next.commandTokenMissing)
            .putBoolean("show_timer_notification", next.showTimerNotification)
            .putBoolean("auto_legal_breaks", next.autoLegalBreaks)
            .putString("report_name", next.reportName)
            .putString("theme_mode", next.themeMode.name)
            .putBoolean("dynamic_colors", next.dynamicColors)
            .putInt("min_entry_minutes", next.minEntryMinutes)
            .putBoolean("notify_problems", next.notifyProblems)
            .putString("color_vision", next.colorVision.name)
            .putBoolean("high_contrast", next.highContrast)
            .putBoolean("vibrate", next.vibrate)
            .putBoolean("check_updates", next.checkUpdates)
            .putBoolean("update_prereleases", next.updatePrereleases)
            .putBoolean("decimal_hours", next.decimalHours)
            .putBoolean("remind_long", next.remindLong)
            .putInt("remind_long_hours", next.remindLongHours)
            .putBoolean("remind_clock_out", next.remindClockOut)
            .putInt("remind_clock_out_minute", next.remindClockOutMinute)
            .putBoolean("remind_clock_in", next.remindClockIn)
            .putInt("remind_clock_in_minute", next.remindClockInMinute)
            .apply()
        DurationStyle.decimal = next.decimalHours
        state.value = next
    }

    companion object {
        const val SECRETS = "settings_secrets"
    }
}
