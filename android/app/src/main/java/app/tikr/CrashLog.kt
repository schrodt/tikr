package app.tikr

import android.content.Context
import android.os.Build
import app.tikr.i18n.tr
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Hält den Fehlerbericht des letzten Absturzes fest, damit er beim nächsten Start unter „Optionen“
 * angezeigt und geteilt werden kann. Enthält nur Version, Gerät und den Stacktrace.
 */
object CrashLog {
    private const val FILE = "letzter_absturz.txt"
    private val _version = MutableStateFlow(0)

    /** Ändert sich, wenn der Bericht verworfen wird, damit Anzeigen neu lesen. */
    val version: StateFlow<Int> = _version

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { file(app).writeText(format(thread, error)) }
            previous?.uncaughtException(thread, error)
        }
    }

    fun read(context: Context): String? = file(context).takeIf { it.exists() }?.readText()?.takeIf { it.isNotBlank() }

    fun clear(context: Context) {
        file(context).delete()
        _version.value++
    }

    fun format(thread: Thread, error: Throwable): String {
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        return buildString {
            appendLine("tikr ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
            // Beim Absturz kann der Sprachkontext fehlen; dann bleibt es beim deutschen Wort.
            val time = runCatching { tr(R.string.crash_time) }.getOrDefault("Zeit")
            appendLine("$time: ${ZonedDateTime.now().format(DateTimeFormatter.ISO_OFFSET_DATE_TIME)}")
            appendLine("Thread: ${thread.name}")
            appendLine()
            append(trace)
        }
    }

    private fun file(context: Context) = File(context.applicationContext.filesDir, FILE)
}
