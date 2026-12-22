package app.tikr.timer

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
import app.tikr.R
import app.tikr.i18n.tr
import app.tikr.TikrApp
import app.tikr.data.db.EntryWithDetails
import app.tikr.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Zeigt eine dauerhafte Benachrichtigung mit laufender Zeit und einem Stopp-Knopf. */
class TimerNotifier(private val context: Context) {

    fun createChannel() {
        val channel = NotificationChannel(CHANNEL, tr(R.string.notif_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
            description = tr(R.string.notif_channel_description)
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
        val title = running.project?.project?.name ?: tr(R.string.common_no_project)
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
        val pause = PendingIntent.getBroadcast(
            context, 2,
            Intent(context, TimerActionReceiver::class.java).setAction(ACTION_PAUSE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val pausedSince = running.entry.pauseStartedAtMs
        // Chronometer zeigt Nettozeit: Startzeitpunkt um die bisherigen Pausen nach hinten verschieben.
        val base = running.entry.startEpochMs + running.entry.breakSeconds * 1000
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (pausedSince != null) tr(R.string.notif_title_paused, title) else title)
            .setContentText(text.ifEmpty { if (pausedSince != null) tr(R.string.notif_break_running) else tr(R.string.timer_clocked_in) })
            .setWhen(pausedSince ?: base)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .addAction(0, if (pausedSince != null) tr(R.string.timer_resume) else tr(R.string.timer_break), pause)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(open)
            .addAction(0, tr(R.string.timer_clock_out), stop)
            .build()
        @Suppress("MissingPermission")
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val CHANNEL = "timer"
        const val NOTIFICATION_ID = 1
        const val ACTION_STOP = "app.tikr.internal.STOP"
        const val ACTION_PAUSE = "app.tikr.internal.PAUSE"
        const val ACTION_TOGGLE = "app.tikr.internal.TOGGLE"
        /** Nur einstempeln; läuft schon ein Timer, passiert nichts. */
        const val ACTION_CLOCK_IN = "app.tikr.internal.CLOCK_IN"
        /** Timer auf ein Projekt starten bzw. dorthin wechseln (Extra [EXTRA_PROJECT]). */
        const val ACTION_START_PROJECT = "app.tikr.internal.START_PROJECT"
        const val EXTRA_PROJECT = "project"
    }
}

class TimerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action !in setOf(
                TimerNotifier.ACTION_STOP, TimerNotifier.ACTION_PAUSE, TimerNotifier.ACTION_TOGGLE,
                TimerNotifier.ACTION_START_PROJECT, TimerNotifier.ACTION_CLOCK_IN,
            )
        ) return
        val repo = (context.applicationContext as TikrApp).container.repository
        val pending: PendingResult? = goAsync() // null, wenn direkt (z. B. im Test) aufgerufen
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                Haptics.around(context) {
                    when (action) {
                        TimerNotifier.ACTION_STOP -> repo.stopTimer()
                        TimerNotifier.ACTION_PAUSE -> repo.togglePause()
                        TimerNotifier.ACTION_CLOCK_IN -> if (repo.getRunning() == null) repo.startTimer(projectId = null)
                        TimerNotifier.ACTION_START_PROJECT -> {
                            val projectId = intent.getStringExtra(TimerNotifier.EXTRA_PROJECT)
                            if (projectId != null && repo.getRunning()?.projectId != projectId) repo.startTimer(projectId)
                        }
                        else -> if (!repo.stopTimer()) repo.startTimer(projectId = null)
                    }
                }
            } finally {
                pending?.finish()
            }
        }
    }
}
