package app.tikr.timer

import android.content.Intent
import android.os.Looper
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import app.tikr.data.db.TimeEntryEntity
import app.tikr.ui.TestApp
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowVibrator
import org.robolectric.annotation.Config

/** #19: Vibration beim Kommen, Gehen, Pause und Projektwechsel. */
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class HapticsTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()
    private val repo get() = app.container.repository
    private val vibrator: Vibrator get() = app.getSystemService(VibratorManager::class.java).defaultVibrator

    @Before fun setUp() = runBlocking {
        repo.stopTimer()
        ShadowVibrator.reset()
        app.container.settings.update { it.copy(vibrate = true) }
    }

    @After fun tearDown() = runBlocking {
        repo.stopTimer()
        app.container.settings.update { it.copy(vibrate = false) }
    }

    private fun send(action: String) {
        TimerActionReceiver().onReceive(app, Intent(action))
        repeat(50) { Thread.sleep(20); shadowOf(Looper.getMainLooper()).idle() }
    }

    /** Dauern der zuletzt ausgelösten Vibration in ms, z. B. [0, 50]. */
    private fun lastPattern(): List<Long> =
        shadowOf(vibrator).pattern?.toList().orEmpty()

    @Test
    fun eventsFromStateChanges() {
        val a = TimeEntryEntity(id = "a", projectId = null, startEpochMs = 0, endEpochMs = null, zoneId = "UTC", createdAt = 0, updatedAt = 0)
        assertNull(Haptics.eventFor(null, null))
        assertEquals(Haptics.Event.CLOCK_IN, Haptics.eventFor(null, a))
        assertEquals(Haptics.Event.CLOCK_OUT, Haptics.eventFor(a, null))
        assertEquals(Haptics.Event.SWITCH, Haptics.eventFor(a, a.copy(id = "b")))
        assertEquals(Haptics.Event.PAUSE_START, Haptics.eventFor(a, a.copy(pauseStartedAtMs = 1)))
        assertEquals(Haptics.Event.PAUSE_END, Haptics.eventFor(a.copy(pauseStartedAtMs = 1), a))
        assertNull(Haptics.eventFor(a, a.copy(note = "x")))
    }

    @Test
    fun widgetActionsVibrateWithDistinctPatterns() {
        send(TimerNotifier.ACTION_TOGGLE)
        assertEquals(listOf(0L, 50L), lastPattern())
        send(TimerNotifier.ACTION_PAUSE)
        assertEquals(listOf(0L, 200L), lastPattern())
        send(TimerNotifier.ACTION_PAUSE)
        assertEquals(listOf(0L, 200L, 100L, 50L), lastPattern())
        send(TimerNotifier.ACTION_STOP)
        assertEquals(listOf(0L, 50L, 100L, 50L), lastPattern())
    }

    @Test
    fun offByDefaultAndRespectsSystemSetting() {
        app.container.settings.update { it.copy(vibrate = false) }
        send(TimerNotifier.ACTION_TOGGLE)
        assertTrue(lastPattern().isEmpty())
        send(TimerNotifier.ACTION_STOP)
        assertTrue(lastPattern().isEmpty())

        app.container.settings.update { it.copy(vibrate = true) }
        Settings.System.putInt(app.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 0)
        try {
            send(TimerNotifier.ACTION_TOGGLE)
            assertTrue(lastPattern().isEmpty())
        } finally {
            Settings.System.putInt(app.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1)
        }
    }
}
