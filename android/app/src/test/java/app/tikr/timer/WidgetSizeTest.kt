package app.tikr.timer

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import app.tikr.R
import app.tikr.data.db.ProjectEntity
import app.tikr.ui.TestApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Jede Widget-Größe an ihrer Untergrenze: Knöpfe und Projektkacheln sind mindestens 48 dp hoch und
 * nichts Sichtbares ragt aus dem Widget.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "de-w411dp-h891dp-xxhdpi")
open class WidgetSizeTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val repo get() = app.container.repository
    private val targets = listOf(R.id.w_main, R.id.w_pause, R.id.w_chip0, R.id.w_chip1, R.id.w_chip2, R.id.w_chip3)

    private val sizes = listOf(
        140 to 100, 140 to 115, 140 to 130, 250 to 130, 140 to 145, 250 to 169,
        180 to 100, 180 to 145, 200 to 170, 200 to 210, 260 to 180, 280 to 150, 320 to 180, 280 to 210,
    )

    private fun problems(state: QuickState): List<String> {
        val d = app.resources.displayMetrics.density
        return sizes.flatMap { (wd, hd) ->
            val view = TimerWidget.views(app, state, TimerWidget.stage(wd.toFloat(), hd.toFloat()), hd.toFloat(), wd.toFloat())
                .apply(app, FrameLayout(app)) as ViewGroup
            val w = (wd * d).toInt()
            val h = (hd * d).toInt()
            view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, w, h)

            val found = mutableListOf<String>()
            fun walk(v: View) {
                if (v.visibility != View.VISIBLE) return
                val r = Rect(0, 0, v.width, v.height).also { view.offsetDescendantRectToMyCoords(v, it) }
                val name = if (v.id == View.NO_ID) v.javaClass.simpleName else app.resources.getResourceEntryName(v.id)
                val leaf = v !is ViewGroup || v.id in targets
                if (leaf && (v.height > 0 || v is ProgressBar) && (r.bottom > h - view.paddingBottom || r.right > w))
                    found += "$wd×$hd: $name ragt heraus (${r.bottom / d} von ${(h - view.paddingBottom) / d} dp)"
                // Halbes dp Spielraum für Rundungen.
                if (v.id in targets && (v.height < 47.5f * d || v.width < 47.5f * d))
                    found += "$wd×$hd: $name nur ${v.width / d}×${v.height / d} dp"
                // Die Zeit darf nie abgeschnitten werden.
                if (v is TextView && (v.id == R.id.w_time || v.id == R.id.w_time_static) && v.paint.measureText(v.text.toString()) > v.width + 1)
                    found += "$wd×$hd: Zeit „${v.text}“ abgeschnitten"
                if (v is ViewGroup && v.id !in targets) (0 until v.childCount).forEach { walk(v.getChildAt(it)) }
            }
            walk(view)
            found
        }
    }

    private fun addProjects() = runBlocking {
        listOf("Website", "Vertrieb", "Wartung", "Garten").forEachIndexed { i, n ->
            repo.saveProject(ProjectEntity("p$i", n, color = 0xFF1F5F8B, isPrivate = i == 3))
            repo.startTimer(projectId = "p$i", startAtMs = System.currentTimeMillis() - (5 - i) * 60_000L)
            repo.stopTimer()
        }
    }

    private fun load() = runBlocking { QuickState.load(app) }.copy(targetSeconds = 8 * 3600)

    @Test
    fun everythingFitsClockedOut() {
        addProjects()
        assertEquals(emptyList<String>(), problems(load()))
    }

    @Test
    fun everythingFitsWhileRunningWithPrivateTime() {
        addProjects()
        runBlocking { repo.startTimer(projectId = "p0", startAtMs = System.currentTimeMillis() - 11 * 3600_000L) }
        assertEquals(emptyList<String>(), problems(load()))
    }

    @Test
    fun privateTimeHasItsOwnBar() {
        fun bar(state: QuickState) = TimerWidget.views(app, state, WidgetStage.LARGE).apply(app, FrameLayout(app))
            .findViewById<ProgressBar>(R.id.w_bar_p)
        assertEquals(View.GONE, bar(load()).visibility)

        addProjects() // eines der vier Projekte ist privat
        val state = load()
        assertEquals(View.VISIBLE, bar(state).visibility)
        assertEquals(state.privateSeconds * 1000 / state.targetSeconds, bar(state).progress.toLong())
        // Private Zeit zählt weiterhin nicht zur Arbeitszeit: 5 + 4 + 3 Minuten Arbeit, 2 Minuten privat.
        assertEquals(720L, state.totalSeconds)
        assertEquals(120L, state.privateSeconds)
    }
}

/** Dieselben Prüfungen mit größter Systemschrift (#15). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "de-w411dp-h891dp-xxhdpi", fontScale = 2.0f)
class WidgetSizeLargeFontTest : WidgetSizeTest()
