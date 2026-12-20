package app.tikr.health

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.tikr.R
import app.tikr.TikrApp
import app.tikr.i18n.tr
import app.tikr.i18n.trPlural
import app.tikr.ui.MainActivity
import java.util.concurrent.TimeUnit

/**
 * Benachrichtigung bei Problemen, die länger als einen Tag bestehen (Einstellung, standardmäßig aus).
 * Je Problem wird höchstens einmal benachrichtigt; ist alles behoben, verschwindet die Benachrichtigung.
 */
object ProblemNotifier {
    const val CHANNEL = "problems"
    const val NOTIFICATION_ID = 7
    const val EXTRA_OPEN = "app.tikr.extra.OPEN"
    const val OPEN_SETTINGS = "settings"
    private const val PREFS = "problem_notifier"
    private const val KEY_NOTIFIED = "notified"

    /** Probleme, die gemeldet werden sollen. */
    fun due(problems: List<Problem>, now: Long): List<Problem> =
        problems.filter { it.notify && now - it.since >= Problems.DAY }

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, tr(R.string.notif_problems_channel), NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = tr(R.string.notif_problems_channel_description)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    /** Prüft den aktuellen Stand und zeigt, aktualisiert oder entfernt die Benachrichtigung. */
    suspend fun check(context: Context, now: Long = System.currentTimeMillis()) {
        val app = context.applicationContext as TikrApp
        val manager = NotificationManagerCompat.from(context)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!app.container.settings.current.notifyProblems) {
            manager.cancel(NOTIFICATION_ID)
            prefs.edit().remove(KEY_NOTIFIED).apply()
            return
        }
        val due = due(Problems.collect(context, app.container, now), now)
        val notified = prefs.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty()
        val keys = due.map { it.key }.toSet()
        // Behobene Probleme vergessen, damit sie bei erneutem Auftreten wieder gemeldet werden.
        prefs.edit().putStringSet(KEY_NOTIFIED, notified intersect keys).apply()
        if (due.isEmpty()) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        if (keys.all { it in notified }) return
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        createChannel(context)
        val open = PendingIntent.getActivity(
            context, 7,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(EXTRA_OPEN, OPEN_SETTINGS),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val lines = due.map { it.line }
        val style = NotificationCompat.InboxStyle().also { s -> lines.forEach { s.addLine(it) } }
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(trPlural(R.plurals.notif_problems_title, due.size))
            .setContentText(lines.first())
            .setStyle(style)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
        prefs.edit().putStringSet(KEY_NOTIFIED, keys).apply()
    }
}

class ProblemCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { ProblemNotifier.check(applicationContext) }
            .onFailure { android.util.Log.w("tikr", "Prüfung auf Probleme fehlgeschlagen", it) }
        return Result.success()
    }
}

object ProblemCheckScheduler {
    private const val PERIODIC = "problem-check"

    /** Alle 3 Stunden prüfen, solange die Einstellung an ist; beim Einschalten sofort einmal. */
    fun update(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) {
            wm.cancelUniqueWork(PERIODIC)
            NotificationManagerCompat.from(context).cancel(ProblemNotifier.NOTIFICATION_ID)
            return
        }
        wm.enqueueUniquePeriodicWork(
            PERIODIC, ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<ProblemCheckWorker>(3, TimeUnit.HOURS).build(),
        )
        wm.enqueue(OneTimeWorkRequestBuilder<ProblemCheckWorker>().build())
    }
}
