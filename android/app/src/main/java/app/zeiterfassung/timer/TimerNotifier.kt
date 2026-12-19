package app.zeiterfassung.timer

import android.Manifest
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
import app.zeiterfassung.R
import app.zeiterfassung.ZeiterfassungApp
import app.zeiterfassung.data.db.EntryWithDetails
import app.zeiterfassung.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Zeigt eine dauerhafte Benachrichtigung mit laufender Zeit und einem Stopp-Knopf. */
class TimerNotifier(private val context: Context) {

    fun createChannel() {
        val channel = NotificationChannel(CHANNEL, "Laufender Timer", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Zeigt die laufende Zeit an"
            setShowBadge(false)
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun update(running: EntryWithDetails?, enabled: Boolean) {
        val manager = NotificationManagerCompat.from(context)
        if (running == null || !enabled) {
            manager.cancel(NOTIFICATION_ID)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val title = running.project?.project?.name ?: "Ohne Projekt"
        val text = listOfNotNull(
            running.project?.client?.name,
            running.entry.note.takeIf { it.isNotBlank() },
        ).joinToString(" · ")

        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getBroadcast(
            context, 1,
            Intent(context, TimerActionReceiver::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text.ifEmpty { "Timer läuft" })
            .setWhen(running.entry.startEpochMs)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(open)
            .addAction(0, "Stopp", stop)
            .build()
        @Suppress("MissingPermission")
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL = "timer"
        const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "app.zeiterfassung.internal.STOP"
    }
}

class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TimerNotifier.ACTION_STOP) return
        val repo = (context.applicationContext as ZeiterfassungApp).container.repository
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                repo.stopTimer()
            } finally {
                pending.finish()
            }
        }
    }
}
