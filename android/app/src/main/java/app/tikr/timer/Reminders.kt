package app.tikr.timer

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import app.tikr.R
import app.tikr.TikrApp
import app.tikr.data.AppSettings
import app.tikr.data.SettingsStore
import app.tikr.data.TimeRepository
import app.tikr.domain.ReminderRules
import app.tikr.domain.ReminderRules.Type
import app.tikr.i18n.tr
import app.tikr.ui.Fmt
import app.tikr.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * Zeigt und plant die Erinnerungen ans Ein- und Ausstempeln (#24). Geplant wird mit einem ungenauen
 * Alarm: Das braucht keine Sonderberechtigung, Android darf ihn aber etwas verzögern.
 */
class Reminders(
    private val context: Context,
    private val settings: SettingsStore,
    private val repository: TimeRepository,
) {
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)
    private val mutex = Mutex()

    private fun config(s: AppSettings) = ReminderRules.Config(
        longHours = s.remindLongHours.takeIf { s.remindLong },
        clockOutAt = minuteOfDay(s.remindClockOutMinute).takeIf { s.remindClockOut },
        clockInAt = minuteOfDay(s.remindClockInMinute).takeIf { s.remindClockIn },
        workdays = s.workdays,
    )

    /** Prüft den Stand: zeigt Fälliges, entfernt Erledigtes und stellt den nächsten Alarm. */
    suspend fun refresh(now: Long = System.currentTimeMillis()): Unit = mutex.withLock {
        val s = settings.current
        val config = config(s).copy(daysOff = repository.daysOff())
        if (config.longHours == null && config.clockOutAt == null && config.clockInAt == null) {
            cancelShown()
            schedule(null)
            return
        }
        val zone = ZoneId.systemDefault()
        val current = repository.getRunning()
        val dayStart = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
        // Erinnerungen drehen sich um Arbeitszeit; private Einträge (#63) zählen nicht.
        val all = repository.getRange(minOf(dayStart, current?.startEpochMs ?: dayStart) - 2 * DAY, now + DAY)
        val entries = all.filter { it.project?.project?.isPrivate != true }
        val running = current?.takeIf { c -> all.none { it.entry.id == c.id && it.project?.project?.isPrivate == true } }
        val session = running?.let { r ->
            ReminderRules.sessionStart(r.startEpochMs, entries.mapNotNull { e -> e.entry.endEpochMs?.let { e.entry.startEpochMs to it } })
        }
        val trackedToday = entries.any { it.entry.startEpochMs >= dayStart }

        // Hinfällige Benachrichtigung entfernen.
        val shown = prefs.getString("shown", null)?.let { runCatching { Type.valueOf(it) }.getOrNull() }
        val obsolete = when (shown) {
            Type.LONG -> session == null || !s.remindLong
            Type.CLOCK_OUT -> session == null || !s.remindClockOut
            Type.CLOCK_IN -> session != null || trackedToday || !s.remindClockIn
            null -> false
        }
        if (obsolete) cancelShown()

        val fired = prefs.getStringSet("fired", null).orEmpty()
        val snoozed = Type.entries.mapNotNull { t -> prefs.getLong("snooze_$t", 0).takeIf { it > 0 }?.let { t to it } }.toMap()
        fun pending(done: Set<String>) = ReminderRules.pending(now, zone, config, session, trackedToday, done, snoozed)
        val due = pending(fired).filter { it.at <= now + TOLERANCE_MS }
        if (due.isNotEmpty() && show(due.maxBy { it.at }.type, session)) {
            prefs.edit().putStringSet("fired", (fired.toList().takeLast(20) + due.map { it.key }).toSet()).apply()
        }
        schedule(pending(prefs.getStringSet("fired", null).orEmpty()).map { it.at }.filter { it > now + TOLERANCE_MS }.minOrNull())
    }

    /** „Weiter“: in einer Stunde noch einmal erinnern. */
    suspend fun snooze(type: Type, now: Long = System.currentTimeMillis()) {
        prefs.edit().putLong("snooze_$type", now + ReminderRules.SNOOZE_MS).apply()
        cancelShown()
        refresh(now)
    }

    private fun cancelShown() {
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        prefs.edit().remove("shown").apply()
    }

    private fun alarmIntent() = PendingIntent.getBroadcast(
        context, NOTIFICATION_ID, Intent(context, ReminderReceiver::class.java).setAction(ACTION_CHECK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun schedule(at: Long?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        if (at == null) alarms.cancel(alarmIntent())
        else alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent())
    }

    private fun show(type: Type, session: Long?): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, tr(R.string.remind_title), NotificationManager.IMPORTANCE_HIGH),
        )
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun action(code: Int, intent: Intent) = PendingIntent.getBroadcast(
            context, code, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val timer = Intent(context, TimerActionReceiver::class.java)
        val builder = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
        if (type == Type.CLOCK_IN) {
            builder.setContentTitle(tr(R.string.remind_notif_in_title))
                .setContentText(tr(R.string.remind_notif_in_text))
                .addAction(0, tr(R.string.timer_clock_in), action(21, timer.setAction(TimerNotifier.ACTION_CLOCK_IN)))
        } else {
            val since = session ?: return false
            builder.setContentTitle(tr(R.string.remind_notif_out_title))
                .setContentText(tr(R.string.remind_notif_out_text, Fmt.time(since)))
                .addAction(0, tr(R.string.timer_clock_out), action(1, timer.setAction(TimerNotifier.ACTION_STOP)))
                .addAction(
                    0, tr(R.string.remind_continue),
                    action(22, Intent(context, ReminderReceiver::class.java).setAction(ACTION_SNOOZE).putExtra(EXTRA_TYPE, type.name)),
                )
        }
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        prefs.edit().putString("shown", type.name).apply()
        return true
    }

    companion object {
        const val CHANNEL = "reminders"
        const val NOTIFICATION_ID = 9
        const val ACTION_CHECK = "app.tikr.internal.REMINDER_CHECK"
        const val ACTION_SNOOZE = "app.tikr.internal.REMINDER_SNOOZE"
        const val EXTRA_TYPE = "type"
        private const val DAY = 24 * 60 * 60_000L
        private const val TOLERANCE_MS = 60_000L

        fun minuteOfDay(minute: Int): LocalTime = LocalTime.ofSecondOfDay(minute.coerceIn(0, 24 * 60 - 1) * 60L)
    }
}

/** Alarm, „Weiter“ und Neuplanen nach Neustart, Update oder Zeitumstellung. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val reminders = (context.applicationContext as TikrApp).container.reminders
        val pending: PendingResult? = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val type = intent.getStringExtra(Reminders.EXTRA_TYPE)?.let { runCatching { Type.valueOf(it) }.getOrNull() }
                if (intent.action == Reminders.ACTION_SNOOZE && type != null) reminders.snooze(type) else reminders.refresh()
            } finally {
                pending?.finish()
            }
        }
    }
}
