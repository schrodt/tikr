package app.tikr.timer

import android.util.TypedValue
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import app.tikr.R
import app.tikr.i18n.tr
import app.tikr.data.ThemeMode
import app.tikr.domain.netSeconds
import app.tikr.ui.MainActivity

/** Die drei Größenstufen des Widgets. */
enum class WidgetStage { SMALL, MEDIUM, LARGE }

/** Farbrollen des Widgets für eine Helligkeit. */
data class WidgetPalette(
    val surface: Int, val text: Int, val muted: Int,
    val primary: Int, val onPrimary: Int,
    val tonal: Int, val onTonal: Int,
    val chip: Int, val chipOn: Int,
    val track: Int, val accent: Int,
) {
    companion object {
        val Light = WidgetPalette(
            surface = 0xFFFFFFFF.toInt(), text = 0xFF141414.toInt(), muted = 0xFF6B6B6B.toInt(),
            primary = 0xFF141414.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
            tonal = 0xFFE4FFD1.toInt(), onTonal = 0xFF141414.toInt(),
            chip = 0xFFF1F1F1.toInt(), chipOn = 0xFFE4FFD1.toInt(),
            track = 0xFFECECEC.toInt(), accent = 0xFF141414.toInt(),
        )
        val Dark = WidgetPalette(
            surface = 0xFF161616.toInt(), text = 0xFFFFFFFF.toInt(), muted = 0xFFA0A0A0.toInt(),
            primary = 0xFF5FFF00.toInt(), onPrimary = 0xFF141414.toInt(),
            tonal = 0xFF26331C.toInt(), onTonal = 0xFFFFFFFF.toInt(),
            chip = 0xFF242424.toInt(), chipOn = 0xFF26331C.toInt(),
            track = 0xFF2A2A2A.toInt(), accent = 0xFF5FFF00.toInt(),
        )

        /** Farben aus dem Hintergrundbild (Android 12+), angelehnt an Material You. */
        /** Hoher Kontrast: reiner Grund, Nebentexte in voller Textfarbe, deutliche Flächen. */
        fun highContrast(dark: Boolean): WidgetPalette = if (dark) WidgetPalette(
            surface = 0xFF000000.toInt(), text = 0xFFFFFFFF.toInt(), muted = 0xFFFFFFFF.toInt(),
            primary = 0xFFFFFFFF.toInt(), onPrimary = 0xFF000000.toInt(),
            tonal = 0xFF3A3A3A.toInt(), onTonal = 0xFFFFFFFF.toInt(),
            chip = 0xFF2A2A2A.toInt(), chipOn = 0xFF5A5A5A.toInt(),
            track = 0xFF5A5A5A.toInt(), accent = 0xFFFFFFFF.toInt(),
        ) else WidgetPalette(
            surface = 0xFFFFFFFF.toInt(), text = 0xFF000000.toInt(), muted = 0xFF000000.toInt(),
            primary = 0xFF000000.toInt(), onPrimary = 0xFFFFFFFF.toInt(),
            tonal = 0xFFCCCCCC.toInt(), onTonal = 0xFF000000.toInt(),
            chip = 0xFFE0E0E0.toInt(), chipOn = 0xFFAAAAAA.toInt(),
            track = 0xFFAAAAAA.toInt(), accent = 0xFF000000.toInt(),
        )

        @RequiresApi(31)
        fun dynamic(context: Context, dark: Boolean): WidgetPalette {
            fun c(id: Int) = context.getColor(id)
            return if (!dark) WidgetPalette(
                surface = c(android.R.color.system_neutral1_50), text = c(android.R.color.system_neutral1_900),
                muted = c(android.R.color.system_neutral2_700),
                primary = c(android.R.color.system_accent1_600), onPrimary = c(android.R.color.system_accent1_0),
                tonal = c(android.R.color.system_accent2_100), onTonal = c(android.R.color.system_accent2_900),
                chip = c(android.R.color.system_neutral2_100), chipOn = c(android.R.color.system_accent2_100),
                track = c(android.R.color.system_neutral2_200), accent = c(android.R.color.system_accent1_600),
            ) else WidgetPalette(
                surface = c(android.R.color.system_neutral1_900), text = c(android.R.color.system_neutral1_50),
                muted = c(android.R.color.system_neutral2_200),
                primary = c(android.R.color.system_accent1_200), onPrimary = c(android.R.color.system_accent1_800),
                tonal = c(android.R.color.system_accent2_700), onTonal = c(android.R.color.system_accent2_50),
                chip = c(android.R.color.system_neutral2_800), chipOn = c(android.R.color.system_accent2_700),
                track = c(android.R.color.system_neutral2_700), accent = c(android.R.color.system_accent1_200),
            )
        }
    }
}

/**
 * Homescreen-Widget mit drei Stufen je nach Größe:
 * klein (Zeit + Kommen/Gehen), mittel (dazu Tagessoll und Pause), groß (dazu zuletzt genutzte Projekte).
 *
 * Farben: siehe [Painter]. Ab Android 12 wechselt das Widget im Design „System“ mit dem Gerät, ohne dass
 * die App läuft.
 */
class TimerWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = QuickControls.refresh(context)

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        // Vor Android 12 wählt die App die Stufe selbst anhand der gemeldeten Größe.
        if (Build.VERSION.SDK_INT < 31) QuickControls.refresh(context)
    }

    companion object {
        /** Stufe für eine Widgetgröße in dp. */
        fun stage(widthDp: Float, heightDp: Float): WidgetStage = when {
            heightDp < 100f || widthDp < 140f -> WidgetStage.SMALL
            (heightDp >= 170f && widthDp >= 200f) || (widthDp >= 280f && heightDp >= 150f) -> WidgetStage.LARGE
            else -> WidgetStage.MEDIUM
        }

        fun updateAll(context: Context, state: QuickState) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, TimerWidget::class.java))
            for (id in ids) {
                val views = if (Build.VERSION.SDK_INT >= 31) responsive(context, state) else {
                    val o = manager.getAppWidgetOptions(id)
                    val w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).toFloat()
                    val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 110).toFloat()
                    views(context, state, stage(w, h), h, w)
                }
                manager.updateAppWidget(id, views)
            }
        }

        /** Höhen in dp, ab denen mehr ins Widget passt – alle Knöpfe und Kacheln bleiben dabei 48 dp hoch. */
        /** Darunter haben im mittleren Widget neben der Zeit weder Symbol noch Projektname Platz. */
        private const val MEDIUM_NARROW = 180f
        /** Darunter braucht der Kopf des großen Widgets den Platz für die Zeit: ohne Symbol, kleinere Schrift. */
        private const val LARGE_NARROW = 280f
        private const val MAX_TEXT_SCALE = 1.3f
        /** Ab diesen Breiten ist bei normaler Schrift reichlich Platz. */
        private const val MEDIUM_WIDE = 250f
        private const val LARGE_WIDE = 320f
        private const val MEDIUM_BARS = 115f
        private const val MEDIUM_PRIVATE_BAR = 130f
        private const val MEDIUM_TEXT = 145f
        private const val LARGE_TWO_ROWS = 210f

        /** Ab Android 12 wählt der Startbildschirm aus diesen Größen (Breite × Höhe) die passende Ansicht. */
        private val sizes = listOf(
            40f to 40f,
            140f to 100f, 140f to MEDIUM_BARS, 140f to MEDIUM_PRIVATE_BAR, 140f to MEDIUM_TEXT,
            MEDIUM_NARROW to 100f, MEDIUM_NARROW to MEDIUM_BARS, MEDIUM_NARROW to MEDIUM_PRIVATE_BAR, MEDIUM_NARROW to MEDIUM_TEXT,
            200f to 170f, 200f to LARGE_TWO_ROWS,
            280f to 150f, 280f to LARGE_TWO_ROWS,
        )

        @RequiresApi(31)
        private fun responsive(context: Context, state: QuickState) = RemoteViews(
            sizes.associate { (w, h) -> SizeF(w, h) to views(context, state, stage(w, h), h, w) },
        )

        /**
         * Schriftgrößen (#15). Das Widget hat eine feste Größe: Die Schrift wächst mit der Systemschrift nur so weit,
         * wie Höhe und Breite Platz lassen, höchstens auf 130 %. Deshalb in dp gesetzt statt in sp.
         */
        private fun textSizes(context: Context, v: RemoteViews, stage: WidgetStage, heightDp: Float, widthDp: Float) {
            val room = when (stage) {
                WidgetStage.SMALL -> 1f
                WidgetStage.MEDIUM -> minOf(heightDp / MEDIUM_TEXT, widthDp / MEDIUM_WIDE)
                WidgetStage.LARGE -> minOf(heightDp / LARGE_TWO_ROWS, widthDp / LARGE_WIDE)
            }
            // Kleiner gestellte Systemschrift wird wie gewohnt übernommen.
            val system = context.resources.configuration.fontScale
            val scale = minOf(system, room.coerceIn(1f, MAX_TEXT_SCALE))
            fun size(base: Float, vararg ids: Int) =
                ids.forEach { v.setTextViewTextSize(it, TypedValue.COMPLEX_UNIT_DIP, base * scale) }
            val time = intArrayOf(R.id.w_time, R.id.w_time_static)
            when (stage) {
                WidgetStage.SMALL -> {
                    size(24f, *time)
                    size(12f, R.id.w_sub)
                }
                WidgetStage.MEDIUM -> {
                    size(if (widthDp >= MEDIUM_NARROW) 26f else 22f, *time)
                    size(13f, R.id.w_title)
                    size(12f, R.id.w_sub)
                    size(14f, R.id.w_pause, R.id.w_main)
                }
                WidgetStage.LARGE -> {
                    size(if (widthDp >= LARGE_NARROW) 26f else 16f, *time)
                    size(12f, R.id.w_sub, R.id.w_empty)
                    size(13f, R.id.w_chip0_text, R.id.w_chip1_text, R.id.w_chip2_text, R.id.w_chip3_text)
                }
            }
        }

        fun views(
            context: Context, s: QuickState, stage: WidgetStage = WidgetStage.MEDIUM,
            heightDp: Float = if (stage == WidgetStage.LARGE) LARGE_TWO_ROWS else MEDIUM_TEXT,
            widthDp: Float = if (stage == WidgetStage.LARGE) 320f else 250f,
        ): RemoteViews {
            val layout = when (stage) {
                WidgetStage.SMALL -> R.layout.widget_small
                WidgetStage.MEDIUM -> R.layout.widget_medium
                WidgetStage.LARGE -> R.layout.widget_large
            }
            val v = RemoteViews(context.packageName, layout)
            val running = s.running
            val paint = Painter.of(context, s)

            v.setOnClickPendingIntent(
                R.id.w_root,
                PendingIntent.getActivity(
                    context, 0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            v.setOnClickPendingIntent(R.id.w_main, QuickControls.actionIntent(context, TimerNotifier.ACTION_TOGGLE, 10))

            // Zeit: Läuft der Timer, zählt die Chronometer-Anzeige selbst weiter. Sonst ein fester Text –
            // ein angehaltener Chronometer würde beim Neuzeichnen durch den Startbildschirm weiterzählen.
            val shown = if (running != null) running.entry.netSeconds(s.now) else s.todaySeconds
            val ticking = running != null && !s.paused
            if (ticking) {
                v.setChronometer(R.id.w_time, SystemClock.elapsedRealtime() - shown * 1000, null, true)
            } else {
                v.setChronometer(R.id.w_time, SystemClock.elapsedRealtime(), null, false)
                v.setTextViewText(R.id.w_time_static, QuickControls.hmWithUnit(shown))
            }
            v.setViewVisibility(R.id.w_time, if (ticking) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.w_time_static, if (ticking) View.GONE else View.VISIBLE)

            val project = running?.project?.project?.name
            val client = running?.project?.client?.name
            val noProject = tr(R.string.common_no_project)
            val sub = when {
                running == null && s.todaySeconds == 0L -> tr(R.string.widget_nothing_tracked)
                running == null -> tr(R.string.widget_today_hours, QuickControls.hm(s.todaySeconds))
                stage == WidgetStage.MEDIUM -> progressText(s)
                else -> listOfNotNull(if (s.paused) tr(R.string.timer_break) else null, project ?: noProject).joinToString(" · ")
            }
            v.setTextViewText(R.id.w_sub, sub)

            if (stage == WidgetStage.MEDIUM) {
                v.setTextViewText(
                    R.id.w_title,
                    when {
                        running == null -> tr(R.string.timer_clocked_out)
                        s.paused -> tr(R.string.notif_title_paused, project ?: noProject)
                        else -> project ?: noProject
                    },
                )
                if (running == null && s.todaySeconds > 0) v.setTextViewText(R.id.w_sub, progressText(s))
            }

            // Fortschritt zum Tagessoll (mittel und groß), darunter die private Zeit im selben Maßstab.
            if (stage != WidgetStage.SMALL) {
                val bars = stage == WidgetStage.LARGE || heightDp >= MEDIUM_BARS
                val hasTarget = s.targetSeconds > 0
                paint.progress(v, if (hasTarget) ((s.totalSeconds * 1000) / s.targetSeconds).toInt().coerceIn(0, 1000) else 0, hasTarget && bars)

                val private = s.privateSeconds
                val scale = if (hasTarget) s.targetSeconds else 8 * 3600L // wie der innere Ring auf „Heute“
                v.setProgressBar(R.id.w_bar_p, 1000, ((private * 1000) / scale).toInt().coerceIn(0, 1000), false)
                val privateFits = stage == WidgetStage.LARGE || heightDp >= MEDIUM_PRIVATE_BAR
                v.setViewVisibility(R.id.w_bar_p, if (private > 0 && privateFits) View.VISIBLE else View.GONE)
                v.setContentDescription(R.id.w_bar_p, tr(R.string.today_private, QuickControls.hm(private)))

                // Bei wenig Höhe schmalerer Rand, damit Knöpfe und Kacheln ganz hineinpassen.
                val vertical = when {
                    stage == WidgetStage.MEDIUM -> if (heightDp < MEDIUM_TEXT) 8 else 10
                    else -> if (heightDp < LARGE_TWO_ROWS) 10 else 14
                }
                val density = context.resources.displayMetrics.density
                val side = ((if (stage == WidgetStage.LARGE && widthDp < LARGE_NARROW) 10 else 14) * density).toInt()
                v.setViewPadding(R.id.w_root, side, (vertical * density).toInt(), side, (vertical * density).toInt())
            }
            if (stage == WidgetStage.LARGE) {
                val narrow = widthDp < LARGE_NARROW
                v.setViewVisibility(R.id.w_mark, if (narrow) View.GONE else View.VISIBLE)
            }
            if (stage == WidgetStage.MEDIUM) {
                v.setViewVisibility(R.id.w_sub, if (heightDp >= MEDIUM_TEXT) View.VISIBLE else View.GONE)
                val wide = if (widthDp >= MEDIUM_NARROW) View.VISIBLE else View.GONE
                v.setViewVisibility(R.id.w_mark, wide)
                v.setViewVisibility(R.id.w_title, wide)
            }

            textSizes(context, v, stage, heightDp, widthDp)

            // Hauptknopf: Kommen (primär) bzw. Gehen (rot).
            val textButtons = stage == WidgetStage.MEDIUM
            if (textButtons) {
                v.setTextViewText(R.id.w_main, tr(if (running == null) R.string.timer_clock_in else R.string.timer_clock_out))
            } else {
                v.setImageViewResource(R.id.w_main_icon, if (running == null) R.drawable.w_ic_play else R.drawable.w_ic_stop)
                // Für TalkBack: Symbol-Knöpfe beschriften.
                v.setContentDescription(R.id.w_main, tr(if (running == null) R.string.timer_clock_in else R.string.timer_clock_out))
            }
            if (running == null) paint.primaryButton(v, R.id.w_main, round = !textButtons, iconOrText = if (textButtons) R.id.w_main else R.id.w_main_icon, isText = textButtons)
            else paint.stopButton(v, R.id.w_main, round = !textButtons, iconOrText = if (textButtons) R.id.w_main else R.id.w_main_icon, isText = textButtons)

            // Pause (mittel und groß, nur bei laufendem Timer).
            if (stage != WidgetStage.SMALL) {
                v.setViewVisibility(R.id.w_pause, if (running == null) View.GONE else View.VISIBLE)
                v.setOnClickPendingIntent(R.id.w_pause, QuickControls.actionIntent(context, TimerNotifier.ACTION_PAUSE, 11))
                if (textButtons) v.setTextViewText(R.id.w_pause, tr(if (s.paused) R.string.timer_resume else R.string.timer_break))
                else {
                    v.setImageViewResource(R.id.w_pause_icon, if (s.paused) R.drawable.w_ic_play else R.drawable.w_ic_pause)
                    v.setContentDescription(R.id.w_pause, tr(if (s.paused) R.string.timer_resume else R.string.timer_break))
                }
                paint.tonalButton(v, R.id.w_pause, round = !textButtons, iconOrText = if (textButtons) R.id.w_pause else R.id.w_pause_icon, isText = textButtons)
            }

            paint.base(v, stage)
            if (stage == WidgetStage.LARGE) chips(context, v, s, paint, twoRows = heightDp >= LARGE_TWO_ROWS)
            return v
        }

        private fun progressText(s: QuickState): String =
            if (s.targetSeconds > 0) tr(R.string.widget_today_of_target, QuickControls.hm(s.totalSeconds), QuickControls.hm(s.targetSeconds))
            else tr(R.string.widget_today_day_off, QuickControls.hm(s.totalSeconds))

        private val chipIds = listOf(
            Triple(R.id.w_chip0, R.id.w_chip0_dot, R.id.w_chip0_text),
            Triple(R.id.w_chip1, R.id.w_chip1_dot, R.id.w_chip1_text),
            Triple(R.id.w_chip2, R.id.w_chip2_dot, R.id.w_chip2_text),
            Triple(R.id.w_chip3, R.id.w_chip3_dot, R.id.w_chip3_text),
        )

        private fun chips(context: Context, v: RemoteViews, s: QuickState, paint: Painter, twoRows: Boolean) {
            val runningProject = s.running?.entry?.projectId
            chipIds.forEachIndexed { i, (chip, dot, text) ->
                val p = s.recent.getOrNull(i)
                if (p == null) {
                    v.setViewVisibility(chip, View.INVISIBLE)
                    return@forEachIndexed
                }
                v.setViewVisibility(chip, View.VISIBLE)
                v.setTextViewText(text, p.project.name)
                v.setInt(dot, "setColorFilter", p.project.color.toInt())
                val active = p.project.id == runningProject && s.running != null
                paint.chip(v, chip, text, active)
                v.setOnClickPendingIntent(
                    chip,
                    PendingIntent.getBroadcast(
                        context, 100 + i,
                        Intent(context, TimerActionReceiver::class.java)
                            .setAction(TimerNotifier.ACTION_START_PROJECT)
                            .setData(Uri.parse("tikr://widget/project/${p.project.id}"))
                            .putExtra(TimerNotifier.EXTRA_PROJECT, p.project.id),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    ),
                )
            }
            val any = s.recent.isNotEmpty()
            v.setViewVisibility(R.id.w_row0, if (any) View.VISIBLE else View.GONE)
            // Zweite Reihe nur, wenn sie ganz hineinpasst.
            v.setViewVisibility(R.id.w_row1, if (twoRows && s.recent.size > 2) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.w_empty, if (any) View.GONE else View.VISIBLE)
        }
    }
}

/**
 * Setzt die Farben des Widgets. Drei Fälle:
 * - [Dynamic] (Android 12+): tikr- oder Systemfarben als Paar hell/dunkel, der Startbildschirm wählt passend
 *   zum Gerät; bei „Hell“/„Dunkel“ zweimal dieselbe Palette. Setzt jede Farbe ausdrücklich.
 * - [Fixed] (vor Android 12): feste Drawables und Farben; „System“ nimmt den Modus beim Zeichnen.
 */
sealed interface Painter {
    /** Farbsehschwäche-Einstellung für den Stopp-Knopf. */
    val vision: app.tikr.data.ColorVision get() = app.tikr.data.ColorVision.STANDARD
    fun stopRes(round: Boolean): Int = when (vision) {
        app.tikr.data.ColorVision.STANDARD -> if (round) R.drawable.w_round_stop else R.drawable.w_pill_stop
        app.tikr.data.ColorVision.RED_GREEN -> if (round) R.drawable.w_round_stop_rg else R.drawable.w_pill_stop_rg
        app.tikr.data.ColorVision.BLUE_YELLOW -> if (round) R.drawable.w_round_stop_by else R.drawable.w_pill_stop_by
    }
    fun base(v: RemoteViews, stage: WidgetStage)
    fun progress(v: RemoteViews, value: Int, visible: Boolean)
    fun primaryButton(v: RemoteViews, id: Int, round: Boolean, iconOrText: Int, isText: Boolean)
    fun tonalButton(v: RemoteViews, id: Int, round: Boolean, iconOrText: Int, isText: Boolean)
    fun stopButton(v: RemoteViews, id: Int, round: Boolean, iconOrText: Int, isText: Boolean) {
        v.setInt(id, "setBackgroundResource", stopRes(round))
        if (isText) v.setTextColor(iconOrText, 0xFFFFFFFF.toInt()) else v.setInt(iconOrText, "setColorFilter", 0xFFFFFFFF.toInt())
    }
    fun chip(v: RemoteViews, id: Int, text: Int, active: Boolean)

    companion object {
        fun of(context: Context, s: QuickState): Painter {
            if (Build.VERSION.SDK_INT >= 31) {
                // Ab Android 12 immer alle Farben ausdrücklich setzen (als Paar hell/dunkel). Der Startbildschirm
                // wendet neue Ansichten auf die vorhandenen an; was nicht gesetzt wird, bliebe vom vorigen
                // Farbschema stehen (z. B. Systemfarben nach dem Zurückstellen auf tikr-Farben).
                val (l, d) = when {
                    s.highContrast -> WidgetPalette.highContrast(false) to WidgetPalette.highContrast(true)
                    s.dynamicColors -> WidgetPalette.dynamic(context, false) to WidgetPalette.dynamic(context, true)
                    else -> WidgetPalette.Light to WidgetPalette.Dark
                }
                return when (s.themeMode) {
                    ThemeMode.SYSTEM -> Dynamic(l, d, null, s.colorVision)
                    ThemeMode.LIGHT -> Dynamic(l, l, false, s.colorVision)
                    ThemeMode.DARK -> Dynamic(d, d, true, s.colorVision)
                }
            }
            val dark = when (s.themeMode) {
                ThemeMode.SYSTEM -> (context.resources.configuration.uiMode and
                    android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            return Fixed(dark, s.colorVision, s.highContrast)
        }

        private val textIds = listOf(R.id.w_time, R.id.w_time_static, R.id.w_title, R.id.w_empty)
        private val mutedIds = listOf(R.id.w_sub, R.id.w_empty)
        internal fun idsIn(stage: WidgetStage, ids: List<Int>) = ids.filter { id ->
            when (stage) {
                WidgetStage.SMALL -> id == R.id.w_time || id == R.id.w_time_static || id == R.id.w_sub
                WidgetStage.MEDIUM -> id != R.id.w_empty
                WidgetStage.LARGE -> id != R.id.w_title
            }
        }
        internal fun texts(stage: WidgetStage) = idsIn(stage, textIds - R.id.w_empty)
        internal fun muteds(stage: WidgetStage) = idsIn(stage, mutedIds)
    }

    /** Feste Helligkeit mit tikr-Farben. */
    data class Fixed(
        val dark: Boolean,
        override val vision: app.tikr.data.ColorVision = app.tikr.data.ColorVision.STANDARD,
        val highContrast: Boolean = false,
    ) : Painter {
        private val p = when {
            highContrast -> WidgetPalette.highContrast(dark)
            dark -> WidgetPalette.Dark
            else -> WidgetPalette.Light
        }
        private fun d(l: Int, dk: Int) = if (dark) dk else l

        override fun base(v: RemoteViews, stage: WidgetStage) {
            v.setInt(R.id.w_root, "setBackgroundResource", d(R.drawable.w_bg_l, R.drawable.w_bg_d))
            v.setImageViewResource(R.id.w_mark, d(R.drawable.w_mark_l, R.drawable.w_mark_d))
            Painter.texts(stage).forEach { v.setTextColor(it, p.text) }
            Painter.muteds(stage).forEach { v.setTextColor(it, p.muted) }
        }
        override fun progress(v: RemoteViews, value: Int, visible: Boolean) {
            val bar = if (dark) R.id.w_bar_d else R.id.w_bar_l
            v.setProgressBar(bar, 1000, value, false)
            v.setViewVisibility(R.id.w_bar, View.GONE)
            v.setViewVisibility(R.id.w_bar_l, if (visible && !dark) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.w_bar_d, if (visible && dark) View.VISIBLE else View.GONE)
        }
        override fun primaryButton(v: RemoteViews, id: Int, round: Boolean, iconOrText: Int, isText: Boolean) {
            v.setInt(id, "setBackgroundResource",
                if (round) d(R.drawable.w_round_primary_l, R.drawable.w_round_primary_d) else d(R.drawable.w_pill_primary_l, R.drawable.w_pill_primary_d))
            if (isText) v.setTextColor(iconOrText, p.onPrimary) else v.setInt(iconOrText, "setColorFilter", p.onPrimary)
        }
        override fun tonalButton(v: RemoteViews, id: Int, round: Boolean, iconOrText: Int, isText: Boolean) {
            v.setInt(id, "setBackgroundResource",
                if (round) d(R.drawable.w_round_tonal_l, R.drawable.w_round_tonal_d) else d(R.drawable.w_pill_tonal_l, R.drawable.w_pill_tonal_d))
            if (isText) v.setTextColor(iconOrText, p.onTonal) else v.setInt(iconOrText, "setColorFilter", p.onTonal)
        }
        override fun chip(v: RemoteViews, id: Int, text: Int, active: Boolean) {
            v.setInt(id, "setBackgroundResource",
                if (active) d(R.drawable.w_chip_on_l, R.drawable.w_chip_on_d) else d(R.drawable.w_chip_l, R.drawable.w_chip_d))
            v.setTextColor(text, p.text)
        }
    }

    /** Systemfarben: hell/dunkel als Paar, der Startbildschirm wählt (bei festem Modus zweimal dieselbe). */
    @RequiresApi(31)
    data class Dynamic(
        val l: WidgetPalette, val d: WidgetPalette, val forcedDark: Boolean?,
        override val vision: app.tikr.data.ColorVision = app.tikr.data.ColorVision.STANDARD,
    ) : Painter {
        private fun color(v: RemoteViews, id: Int, method: String, f: (WidgetPalette) -> Int) =
            v.setColorInt(id, method, f(l), f(d))
        private fun tint(v: RemoteViews, id: Int, method: String, f: (WidgetPalette) -> Int) =
            v.setColorStateList(id, method, ColorStateList.valueOf(f(l)), ColorStateList.valueOf(f(d)))

        override fun base(v: RemoteViews, stage: WidgetStage) {
            v.setInt(R.id.w_root, "setBackgroundResource", R.drawable.w_bg)
            tint(v, R.id.w_root, "setBackgroundTintList") { it.surface }
            v.setImageViewResource(R.id.w_mark, when (forcedDark) {
                null -> R.drawable.w_mark
                true -> R.drawable.w_mark_d
                false -> R.drawable.w_mark_l
            })
            Painter.texts(stage).forEach { color(v, it, "setTextColor") { p -> p.text } }
            Painter.muteds(stage).forEach { color(v, it, "setTextColor") { p -> p.muted } }
        }
        override fun progress(v: RemoteViews, value: Int, visible: Boolean) {
            v.setProgressBar(R.id.w_bar, 1000, value, false)
            v.setViewVisibility(R.id.w_bar, if (visible) View.VISIBLE else View.GONE)
            v.setViewVisibility(R.id.w_bar_l, View.GONE)
            v.setViewVisibility(R.id.w_bar_d, View.GONE)
            tint(v, R.id.w_bar, "setProgressTintList") { it.accent }
            tint(v, R.id.w_bar, "setProgressBackgroundTintList") { it.track }
        }
        override fun primaryButton(v: RemoteViews, id: Int, round: Boolean, iconOrText: Int, isText: Boolean) {
            v.setInt(id, "setBackgroundResource", if (round) R.drawable.w_round_primary else R.drawable.w_pill_primary)
            tint(v, id, "setBackgroundTintList") { it.primary }
            color(v, iconOrText, if (isText) "setTextColor" else "setColorFilter") { it.onPrimary }
        }
        override fun tonalButton(v: RemoteViews, id: Int, round: Boolean, iconOrText: Int, isText: Boolean) {
            v.setInt(id, "setBackgroundResource", if (round) R.drawable.w_round_tonal else R.drawable.w_pill_tonal)
            tint(v, id, "setBackgroundTintList") { it.tonal }
            color(v, iconOrText, if (isText) "setTextColor" else "setColorFilter") { it.onTonal }
        }
        override fun stopButton(v: RemoteViews, id: Int, round: Boolean, iconOrText: Int, isText: Boolean) {
            v.setInt(id, "setBackgroundResource", stopRes(round))
            v.setColorStateList(id, "setBackgroundTintList", null as ColorStateList?)
            if (isText) v.setTextColor(iconOrText, 0xFFFFFFFF.toInt()) else v.setInt(iconOrText, "setColorFilter", 0xFFFFFFFF.toInt())
        }
        override fun chip(v: RemoteViews, id: Int, text: Int, active: Boolean) {
            v.setInt(id, "setBackgroundResource", if (active) R.drawable.w_chip_on else R.drawable.w_chip)
            tint(v, id, "setBackgroundTintList") { if (active) it.chipOn else it.chip }
            color(v, text, "setTextColor") { it.text }
        }
    }
}
