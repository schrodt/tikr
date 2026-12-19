package app.zeiterfassung.timer

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import app.zeiterfassung.R
import app.zeiterfassung.ui.TestApp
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

    private fun render(name: String): View {
        val state = runBlocking { QuickState.load(app) }
        val parent = FrameLayout(app)
        val view = TimerWidget.views(app, state).apply(app, parent)
        val w = (300 * app.resources.displayMetrics.density).toInt()
        val h = (150 * app.resources.displayMetrics.density).toInt()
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
        assertEquals("Kommen", idle.findViewById<TextView>(R.id.widget_main).text)
        assertEquals(View.GONE, idle.findViewById<View>(R.id.widget_pause).visibility)

        send(TimerNotifier.ACTION_TOGGLE)
        assertNotNull(runBlocking { QuickState.load(app).running })
        val running = render("2-ein")
        assertEquals("Gehen", running.findViewById<TextView>(R.id.widget_main).text)
        assertEquals("Pause", running.findViewById<TextView>(R.id.widget_pause).text)

        send(TimerNotifier.ACTION_PAUSE)
        val paused = render("3-pause")
        assertEquals("Weiter", paused.findViewById<TextView>(R.id.widget_pause).text)

        send(TimerNotifier.ACTION_TOGGLE)
        assertNull(runBlocking { QuickState.load(app).running })
        assertEquals(1, runBlocking { repo.getRange(0, Long.MAX_VALUE) }.size)
    }
}
