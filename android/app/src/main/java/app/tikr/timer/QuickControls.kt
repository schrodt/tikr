package app.tikr.timer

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
import app.tikr.R
import app.tikr.i18n.tr
import app.tikr.TikrApp
import app.tikr.domain.DurationStyle
import app.tikr.data.ThemeMode
import app.tikr.data.db.EntryWithDetails
import app.tikr.data.db.ProjectWithClient
import app.tikr.domain.Reports
import kotlinx.coroutines.flow.first
import app.tikr.domain.netSeconds
import app.tikr.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/** Gemeinsamer Zustand für Widget und Schnellkachel. */
data class QuickState(
    val running: EntryWithDetails?,
    /** Heute bereits abgeschlossene Nettozeit (ohne den laufenden Eintrag). */
    val todaySeconds: Long,
    val now: Long,
    /** Tagessoll heute (0 = freier Tag). */
    val targetSeconds: Long = 0,
    /** Zuletzt genutzte Projekte für die große Widget-Stufe. */
    val recent: List<ProjectWithClient> = emptyList(),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColors: Boolean = false,
    val colorVision: app.tikr.data.ColorVision = app.tikr.data.ColorVision.STANDARD,
    val highContrast: Boolean = false,
    /** Heute abgeschlossene private Zeit (ohne den laufenden Eintrag). */
    val privateDoneSeconds: Long = 0,
) {
    val paused get() = running?.entry?.pauseStartedAtMs != null
    val title get() = running?.project?.project?.name ?: tr(R.string.timer_clocked_in)
    /** Heutige Arbeitszeit inkl. laufendem Eintrag; Privates zählt nicht. */
    val totalSeconds get() = todaySeconds +
        (running?.takeIf { it.project?.project?.isPrivate != true }?.entry?.netSeconds(now) ?: 0)

    /** Heutige private Zeit inkl. laufendem Eintrag. */
    val privateSeconds get() = privateDoneSeconds +
        (running?.takeIf { it.project?.project?.isPrivate == true }?.entry?.netSeconds(now) ?: 0)

    companion object {
        suspend fun load(context: Context, now: Long = System.currentTimeMillis()): QuickState {
            val repo = (context.applicationContext as TikrApp).container.repository
            val zone = ZoneId.systemDefault()
            val dayStart = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
            val today = repo.getRange(dayStart, now + 1)
            // Ein laufender Eintrag ist auch dann dabei, wenn er vor heute begonnen hat.
            val running = today.lastOrNull { it.entry.endEpochMs == null }
            val (private, work) = today.filter { it.entry.endEpochMs != null }
                .partition { it.project?.project?.isPrivate == true }
            val done = work.sumOf { it.entry.netSeconds(now) }
            val settings = (context.applicationContext as TikrApp).container.settings.current
            val target = Reports.dailyTargetSeconds(settings.weeklyTargetMinutes, settings.workdays, LocalDate.now(zone), repo.daysOff())
            val projects = repo.observeProjects().first()
            val recent = repo.observeRecentProjectIds(8).first()
                .mapNotNull { id -> projects.firstOrNull { it.project.id == id && !it.project.archived } }
                .take(4)
            return QuickState(running, done, now, target, recent, settings.themeMode, settings.dynamicColors,
                settings.colorVision, settings.highContrast, private.sumOf { it.entry.netSeconds(now) })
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

    fun hm(seconds: Long) = DurationStyle.format(seconds, app.tikr.i18n.Lang.locale())

    /** Für Stellen ohne „h“ im Text: Dezimalstunden brauchen die Einheit, sonst sind sie missverständlich. */
    fun hmWithUnit(seconds: Long) = if (DurationStyle.decimal) "${hm(seconds)} h" else hm(seconds)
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
                s.running == null -> tr(R.string.timer_clock_in)
                s.paused -> tr(R.string.timer_break)
                else -> tr(R.string.timer_clocked_in)
            }
            if (android.os.Build.VERSION.SDK_INT >= 29) tile.subtitle = s.running?.let { "${s.title} · ${QuickControls.hmWithUnit(it.entry.netSeconds(s.now))}" } ?: tr(R.string.timer_clocked_out)
            tile.state = if (s.running == null) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
            tile.updateTile()
        }
    }

    override fun onClick() {
        val repo = (applicationContext as TikrApp).container.repository
        scope.launch {
            Haptics.around(this@TimerTileService) { if (!repo.stopTimer()) repo.startTimer(projectId = null) }
            onStartListening()
        }
    }
}
