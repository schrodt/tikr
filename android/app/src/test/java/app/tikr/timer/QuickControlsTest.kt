package app.tikr.timer

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import app.tikr.R
import app.tikr.data.ThemeMode
import app.tikr.data.db.ProjectEntity
import app.tikr.ui.TestApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class QuickControlsTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val repo get() = app.container.repository

    private fun render(
        name: String,
        stage: WidgetStage = WidgetStage.MEDIUM,
        tweak: (QuickState) -> QuickState = { it },
    ): View {
        val state = tweak(runBlocking { QuickState.load(app) })
        val parent = FrameLayout(app)
        val view = TimerWidget.views(app, state, stage).apply(app, parent)
        val (wd, hd) = when (stage) {
            WidgetStage.SMALL -> 250 to 80
            WidgetStage.MEDIUM -> 250 to 150
            WidgetStage.LARGE -> 320 to 200
        }
        val w = (wd * app.resources.displayMetrics.density).toInt()
        val h = (hd * app.resources.displayMetrics.density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        File("build/screenshots").apply { mkdirs() }.resolve("widget-$name.png").outputStream().use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        return view
    }

    private fun send(action: String) {
        TimerActionReceiver().onReceive(app, Intent(action))
        // Der Receiver arbeitet asynchron auf Dispatchers.IO.
        repeat(50) { Thread.sleep(20); shadowOf(android.os.Looper.getMainLooper()).idle() }
    }

    @Test
    fun widgetFollowsClockInPauseClockOut() {
        val idle = render("1-aus")
        assertEquals("Kommen", idle.findViewById<TextView>(R.id.w_main).text)
        // Ohne laufenden Timer: feste Zeit statt Stoppuhr (die beim Neuzeichnen weiterzählen würde).
        assertEquals(View.GONE, idle.findViewById<View>(R.id.w_time).visibility)
        assertEquals(View.VISIBLE, idle.findViewById<View>(R.id.w_time_static).visibility)
        assertEquals("0:00", idle.findViewById<TextView>(R.id.w_time_static).text.toString())
        assertEquals(View.GONE, idle.findViewById<View>(R.id.w_pause).visibility)

        send(TimerNotifier.ACTION_TOGGLE)
        assertNotNull(runBlocking { QuickState.load(app).running })
        val running = render("2-ein")
        assertEquals("Gehen", running.findViewById<TextView>(R.id.w_main).text)
        assertEquals(View.VISIBLE, running.findViewById<View>(R.id.w_time).visibility)
        assertEquals(View.GONE, running.findViewById<View>(R.id.w_time_static).visibility)
        assertEquals("Pause", running.findViewById<TextView>(R.id.w_pause).text)

        send(TimerNotifier.ACTION_PAUSE)
        val paused = render("3-pause")
        assertEquals("Weiter", paused.findViewById<TextView>(R.id.w_pause).text)
        assertEquals(View.VISIBLE, paused.findViewById<View>(R.id.w_time_static).visibility)

        send(TimerNotifier.ACTION_TOGGLE)
        assertNull(runBlocking { QuickState.load(app).running })
        assertEquals(1, runBlocking { repo.getRange(0, Long.MAX_VALUE) }.size)
    }

    @Test
    fun stagesFollowSize() {
        assertEquals(WidgetStage.SMALL, TimerWidget.stage(250f, 80f))
        assertEquals(WidgetStage.SMALL, TimerWidget.stage(110f, 180f))
        assertEquals(WidgetStage.MEDIUM, TimerWidget.stage(250f, 150f))
        assertEquals(WidgetStage.LARGE, TimerWidget.stage(250f, 230f))
        assertEquals(WidgetStage.LARGE, TimerWidget.stage(320f, 150f))
    }

    @Test
    fun largeStageSwitchesProjectsAndFollowsTheme() {
        val a = "p-a"
        val b = "p-b"
        runBlocking {
            repo.saveProject(ProjectEntity(id = a, name = "Website Müller", color = 0xFF2E7D32))
            repo.saveProject(ProjectEntity(id = b, name = "Intern", color = 0xFFC62828))
        }
        runBlocking { repo.startTimer(a); repo.stopTimer(); repo.startTimer(b); repo.stopTimer() }

        val idle = render("4-gross-aus", WidgetStage.LARGE)
        assertEquals("Intern", idle.findViewById<TextView>(R.id.w_chip0_text).text)
        assertEquals("Website Müller", idle.findViewById<TextView>(R.id.w_chip1_text).text)
        assertEquals(View.GONE, idle.findViewById<View>(R.id.w_pause).visibility)

        // Tipp auf eine Projekt-Kachel startet den Timer auf diesem Projekt …
        sendProject(a)
        assertEquals(a, runBlocking { QuickState.load(app).running }?.entry?.projectId)
        // … und ein weiterer Tipp wechselt das Projekt.
        sendProject(b)
        assertEquals(b, runBlocking { QuickState.load(app).running }?.entry?.projectId)
        render("5-gross-ein", WidgetStage.LARGE)
        render("6-gross-dunkel", WidgetStage.LARGE) { it.copy(themeMode = ThemeMode.DARK) }
        render("7-mittel-dunkel", WidgetStage.MEDIUM) { it.copy(themeMode = ThemeMode.DARK) }
        val small = render("8-klein-dunkel", WidgetStage.SMALL) { it.copy(themeMode = ThemeMode.DARK) }
        assertEquals(0xFFFFFFFF.toInt(), small.findViewById<TextView>(R.id.w_time).currentTextColor)
        render("9-klein-hell", WidgetStage.SMALL)
    }

    @Test
    fun switchingBackFromSystemColorsResetsColors() {
        // Der Startbildschirm wendet neue Ansichten auf die vorhandenen an. Nach Systemfarben müssen die
        // tikr-Farben jede Farbe wieder ausdrücklich setzen.
        val state = runBlocking { QuickState.load(app) }
        val parent = FrameLayout(app)
        val view = TimerWidget.views(app, state.copy(dynamicColors = true), WidgetStage.MEDIUM).apply(app, parent)
        TimerWidget.views(app, state.copy(dynamicColors = false), WidgetStage.MEDIUM).reapply(app, view)
        val time = view.findViewById<TextView>(R.id.w_time_static)
        assertEquals(WidgetPalette.Light.text, time.currentTextColor)
        assertEquals(WidgetPalette.Light.surface, view.findViewById<View>(R.id.w_root).backgroundTintList?.defaultColor)
        assertEquals(WidgetPalette.Light.primary, view.findViewById<View>(R.id.w_main).backgroundTintList?.defaultColor)

        // Und von „Dunkel“ zurück auf „System“: helles Logo und helle Farben.
        TimerWidget.views(app, state.copy(themeMode = ThemeMode.DARK), WidgetStage.MEDIUM).reapply(app, view)
        assertEquals(WidgetPalette.Dark.text, time.currentTextColor)
        TimerWidget.views(app, state, WidgetStage.MEDIUM).reapply(app, view)
        assertEquals(WidgetPalette.Light.text, time.currentTextColor)
    }

    private fun sendProject(id: String) {
        TimerActionReceiver().onReceive(
            app,
            Intent(TimerNotifier.ACTION_START_PROJECT).putExtra(TimerNotifier.EXTRA_PROJECT, id),
        )
        repeat(50) { Thread.sleep(20); shadowOf(android.os.Looper.getMainLooper()).idle() }
    }
}
