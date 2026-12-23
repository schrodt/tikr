package app.tikr.report

import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import app.tikr.AppContainer
import app.tikr.BuildConfig
import app.tikr.calendars.DeviceCalendars
import app.tikr.timer.TimerWidget
import kotlinx.coroutines.flow.first

/** Empfänger für Fehlerberichte (#87). */
const val SUPPORT_EMAIL = "tikr@alexschrodt.de"

/**
 * Ordnet eine Fehlermeldung einer festen Kategorie zu. Meldungstexte können Adressen oder Projektnamen
 * enthalten, deshalb kommt nur die Kategorie in den Bericht, nie der Text selbst.
 */
fun errorKind(message: String?): String? {
    if (message.isNullOrBlank()) return null
    val m = message.lowercase()
    Regex("""\bhttp[ /]?(\d{3})\b""").find(m)?.let { return "HTTP ${it.groupValues[1]}" }
    return when {
        "cleartext" in m -> "cleartext blocked"
        "resolve host" in m || "unknownhost" in m -> "DNS"
        "timeout" in m || "timed out" in m -> "timeout"
        "ssl" in m || "certificate" in m || "trust anchor" in m || "handshake" in m -> "TLS"
        "connect" in m || "refused" in m || "unreachable" in m -> "connection"
        else -> "other"
    }
}

/**
 * Diagnosebericht (#88): Version, Gerät, Einstellungen, Anzahlen und Zustand der Verbindungen.
 * Bewusst ohne Zeiten, Namen, Notizen, Adressen, Benutzernamen und Zugangsdaten; die Schlüssel sind
 * englisch, damit der Bericht in jeder App-Sprache gleich aussieht.
 */
suspend fun diagnostics(context: Context, c: AppContainer, now: Long = System.currentTimeMillis()): String {
    val s = c.settings.settings.value
    val config = context.resources.configuration
    val nc = c.nextcloudStore.current
    val repo = c.repository
    val stats = repo.observeDeliveryStats().first().associateBy { it.connectorId }
    val entries = c.database.openHelper.readableDatabase.query("SELECT COUNT(*) FROM time_entries")
        .use { if (it.moveToFirst()) it.getInt(0) else 0 }
    return buildString {
        appendLine("tikr ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), ${BuildConfig.FLAVOR}")
        appendLine("Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}")
        appendLine("language=${config.locales[0].toLanguageTag()} fontScale=${config.fontScale} density=${config.densityDpi}")
        appendLine("theme=${s.themeMode} dynamicColors=${s.dynamicColors} colorVision=${s.colorVision} highContrast=${s.highContrast}")
        val notifications = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        appendLine("notifications=$notifications calendarPermission=${DeviceCalendars.hasPermission(context)}")
        appendLine("entries=$entries projects=${repo.observeProjects().first().size} clients=${repo.observeClients().first().size}")

        val connectors = repo.observeConnectors().first()
        appendLine("connections=${connectors.size}")
        connectors.forEach { k ->
            val d = stats[k.id]
            append("- ${k.type} enabled=${k.enabled} pending=${d?.pending ?: 0} failed=${d?.failed ?: 0} done=${d?.done ?: 0}")
            errorKind(d?.lastError)?.let { append(" lastError=$it") }
            d?.firstFailedAt?.let { append(" failingForHours=${(now - it) / 3_600_000}") }
            appendLine()
        }
        if (nc.account != null) {
            appendLine(
                "nextcloud calendar=${nc.calendarHref != null} reports=${nc.uploadReports} sync=${nc.syncData}" +
                    " importCalendars=${nc.importCalendars.size} failed=${nc.lastFailed} importFailed=${nc.importFailed}",
            )
            if (nc.lastFailed) errorKind(nc.lastMessage)?.let { appendLine("nextcloud lastError=$it") }
            if (nc.importFailed) errorKind(nc.importMessage)?.let { appendLine("nextcloud importError=$it") }
        }
        val manager = AppWidgetManager.getInstance(context)
        val widgets = manager.getAppWidgetIds(ComponentName(context, TimerWidget::class.java)).map { id ->
            val o = manager.getAppWidgetOptions(id)
            "${o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)}x${o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)}dp"
        }
        append("widgets=${widgets.joinToString().ifEmpty { "none" }}")
    }
}

/** E-Mail an [SUPPORT_EMAIL]; `false`, wenn keine Mail-App da ist. */
fun sendReportMail(context: Context, subject: String, body: String): Boolean {
    val mail = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$SUPPORT_EMAIL"))
        .putExtra(Intent.EXTRA_EMAIL, arrayOf(SUPPORT_EMAIL))
        .putExtra(Intent.EXTRA_SUBJECT, subject)
        .putExtra(Intent.EXTRA_TEXT, body)
    return runCatching { context.startActivity(mail) }.isSuccess
}
