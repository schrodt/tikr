package app.tikr.i18n

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import java.util.Locale

/**
 * Sprache der App.
 *
 * Gespeichert wird die gewählte Sprache ("" = wie das Gerät) in den Einstellungen. Ab Android 13 setzt tikr sie
 * zusätzlich über den [LocaleManager], damit sie auch in den Android-Einstellungen („App-Sprachen“) erscheint und
 * dort geändert werden kann. Darunter erzeugt tikr für Oberfläche und Hintergrundarbeit Kontexte mit dieser Sprache.
 *
 * Texte außerhalb von Compose holt man mit [tr] bzw. [trPlural]; in Compose mit `stringResource`.
 */
object Lang {
    /** Sprachen mit eigener Übersetzung. Englisch ist auch die Rückfallsprache für alle anderen. */
    val SUPPORTED = listOf("de", "en", "es", "fr", "it", "nl", "pl", "pt", "tr", "uk", "zh-Hans", "zh-Hant")

    /**
     * Ordnet eine beliebige Sprachangabe ("de-DE", "zh-TW", "zh-Hans-CN") einer unterstützten Sprache zu,
     * "" wenn keine passt. Chinesisch wird nach Schrift unterschieden.
     */
    fun supportedTag(tag: String): String {
        if (tag.isEmpty()) return ""
        if (tag in SUPPORTED) return tag
        val l = Locale.forLanguageTag(tag)
        if (l.language == "zh") {
            val traditional = l.script == "Hant" || (l.script.isEmpty() && l.country in setOf("TW", "HK", "MO"))
            return if (traditional) "zh-Hant" else "zh-Hans"
        }
        return SUPPORTED.firstOrNull { it == l.language }.orEmpty()
    }

    private const val PREFS = "settings"
    private const val KEY = "app_language"

    @Volatile private var app: Context? = null
    @Volatile private var cache: Pair<String, Context>? = null

    fun init(context: Context) {
        app = context.applicationContext
        syncFromSystem(context)
    }

    /** Eingestellte Sprache, "" = Gerätesprache. */
    fun chosen(context: Context): String {
        if (Build.VERSION.SDK_INT >= 33) {
            val system = context.getSystemService(LocaleManager::class.java)?.applicationLocales
            if (system != null && !system.isEmpty) return system[0].toLanguageTag()
        }
        return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "") ?: ""
    }

    /** Wurde die Sprache in den Android-Einstellungen geändert, die eigene Einstellung nachziehen. */
    private fun syncFromSystem(context: Context) {
        if (Build.VERSION.SDK_INT < 33) return
        val system = context.getSystemService(LocaleManager::class.java)?.applicationLocales ?: return
        val tag = if (system.isEmpty) "" else system[0].toLanguageTag()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).apply()
    }

    /** Sprache wählen. Unter Android 13 muss die Activity danach neu erstellt werden (macht ab 13 das System). */
    fun set(context: Context, tag: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, tag).commit()
        cache = null
        if (Build.VERSION.SDK_INT >= 33) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        }
    }

    /** Locale für Formate (Datum, Zahlen): gewählte Sprache oder die des Geräts. */
    fun locale(context: Context? = app): Locale {
        val tag = context?.let { chosen(it) }.orEmpty()
        return if (tag.isNotEmpty()) Locale.forLanguageTag(tag) else Resources.getSystem().configuration.locales[0]
    }

    /** Kontext mit der gewählten Sprache (für Activity-Basis, Benachrichtigungen, Widgets, Exporte …). */
    fun wrap(base: Context): Context {
        val tag = chosen(base)
        if (tag.isEmpty()) return base
        val locale = Locale.forLanguageTag(tag)
        // Ab Android 13 hat das System die Sprache meist schon gesetzt; dann nichts tun.
        val current = base.resources.configuration.locales[0]
        if (current.language == locale.language && supportedTag(current.toLanguageTag()) == supportedTag(tag)) return base
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(locale))
        return base.createConfigurationContext(config)
    }

    /** Lokalisierter App-Kontext, zwischengespeichert je Sprache. */
    fun context(): Context {
        val base = app ?: error("Lang.init fehlt")
        val tag = chosen(base) + "|" + base.resources.configuration.locales.toLanguageTags()
        cache?.let { (t, c) -> if (t == tag) return c }
        return wrap(base).also { cache = tag to it }
    }
}

/** Übersetzter Text außerhalb von Compose. */
fun tr(@StringRes id: Int, vararg args: Any): String =
    if (args.isEmpty()) Lang.context().getString(id) else Lang.context().getString(id, *args)

/** Übersetzter Text mit Mehrzahlformen außerhalb von Compose. */
fun trPlural(@PluralsRes id: Int, count: Int, vararg args: Any): String =
    Lang.context().resources.getQuantityString(id, count, *(if (args.isEmpty()) arrayOf<Any>(count) else args))
