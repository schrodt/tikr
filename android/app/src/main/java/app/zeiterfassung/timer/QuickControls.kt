package app.zeiterfassung.timer

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.View
import android.widget.RemoteViews
import app.zeiterfassung.R
import app.zeiterfassung.ZeiterfassungApp
import app.zeiterfassung.data.db.EntryWithDetails
import app.zeiterfassung.domain.netSeconds
import app.zeiterfassung.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Gemeinsamer Zustand für Widget und Schnellkachel. */
data class QuickState(val running: EntryWithDetails?, val todaySeconds: Long, val now: Long) {
    val paused get() = running?.entry?.pauseStartedAtMs != null
    val title get() = running?.project?.project?.name ?: "Eingestempelt"

    companion object {
        suspend fun load(context: Context, now: Long = System.currentTimeMillis()): QuickState {
            val repo = (context.applicationContext as ZeiterfassungApp).container.repository
            val zone = ZoneId.systemDefault()
            val dayStart = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
            val today = repo.getRange(dayStart, now + 1)
            val running = today.lastOrNull { it.entry.endEpochMs == null }
                ?: repo.getRange(0, now + 1).lastOrNull { it.entry.endEpochMs == null }
            val done = today.filter { it.entry.endEpochMs != null }.sumOf { it.entry.netSeconds(now) }
            return QuickState(running, done, now)
        }
    }
}

object QuickControls {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Widget und Kachel neu zeichnen, z. B. nach jeder Änderung am laufenden Eintrag. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        scope.launch {
            runCatching { TimerWidget.updateAll(app, QuickState.load(app)) }
            runCatching { TileService.requestListeningState(app, ComponentName(app, TimerTileService::class.java)) }
        }
    }

    fun actionIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, TimerActionReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun hm(seconds: Long) = "%d:%02d".format(seconds / 3600, seconds / 60 % 60)
}

class TimerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        QuickControls.refresh(context)
    }

    companion object {
        fun updateAll(context: Context, state: QuickState) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TimerWidget::class.java))
            if (ids.isEmpty()) return
            manager.updateAppWidget(ids, views(context, state))
        }

        fun views(context: Context, s: QuickState): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_timer)
            val running = s.running
            val open = PendingIntent.getActivity(
                context, 10, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            v.setOnClickPendingIntent(R.id.widget_root, open)
            if (running == null) {
                v.setTextViewText(R.id.widget_status, "Ausgestempelt")
                v.setChronometer(R.id.widget_time, SystemClock.elapsedRealtime() - s.todaySeconds * 1000, null, false)
                v.setTextViewText(R.id.widget_today, if (s.todaySeconds > 0) "Heute gearbeitet" else "Noch nichts erfasst")
                v.setTextViewText(R.id.widget_main, "Kommen")
                v.setViewVisibility(R.id.widget_pause, View.GONE)
            } else {
                // Chronometer zählt die Nettozeit des laufenden Eintrags, während einer Pause steht er.
                val net = running.entry.netSeconds(s.now)
                v.setTextViewText(R.id.widget_status, if (s.paused) listOfNotNull("Pause", running.project?.project?.name).joinToString(" · ") else s.title)
                v.setChronometer(R.id.widget_time, SystemClock.elapsedRealtime() - net * 1000, null, !s.paused)
                v.setTextViewText(
                    R.id.widget_today,
                    if (s.todaySeconds > 0) "Heute vorher ${QuickControls.hm(s.todaySeconds)} h" else "Seit ${hhmm(running.entry.startEpochMs)} Uhr",
                )
                v.setTextViewText(R.id.widget_main, "Gehen")
                v.setViewVisibility(R.id.widget_pause, View.VISIBLE)
                v.setTextViewText(R.id.widget_pause, if (s.paused) "Weiter" else "Pause")
            }
            v.setOnClickPendingIntent(R.id.widget_main, QuickControls.actionIntent(context, TimerNotifier.ACTION_TOGGLE, 11))
            v.setOnClickPendingIntent(R.id.widget_pause, QuickControls.actionIntent(context, TimerNotifier.ACTION_PAUSE, 12))
            return v
        }

        private fun hhmm(ms: Long) = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
            .toLocalTime().toString().take(5)
    }
}

/** Schnellkachel: Tippen stempelt ein bzw. aus. */
class TimerTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        scope.launch {
            val s = QuickState.load(this@TimerTileService)
            val tile = qsTile ?: return@launch
            tile.icon = Icon.createWithResource(this@TimerTileService, R.drawable.ic_notification)
            tile.label = when {
                s.running == null -> "Kommen"
                s.paused -> "Pause"
                else -> "Eingestempelt"
            }
            if (android.os.Build.VERSION.SDK_INT >= 29) tile.subtitle = s.running?.let { "${s.title} · ${QuickControls.hm(it.entry.netSeconds(s.now))}" } ?: "Ausgestempelt"
            tile.state = if (s.running == null) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            tile.updateTile()
        }
    }

    override fun onClick() {
        val repo = (applicationContext as ZeiterfassungApp).container.repository
        scope.launch {
            if (!repo.stopTimer()) repo.startTimer(projectId = null)
            onStartListening()
        }
    }
}
