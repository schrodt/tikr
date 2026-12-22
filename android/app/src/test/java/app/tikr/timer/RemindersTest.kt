package app.tikr.timer

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import app.tikr.TikrApp
import app.tikr.domain.ReminderRules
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

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class RemindersTest {
    private val app = ApplicationProvider.getApplicationContext<TikrApp>()
    private val manager = app.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private fun shown() = shadowOf(manager).getNotification(Reminders.NOTIFICATION_ID)

    @Test
    fun longSessionShowsReminderWithActionsAndClockOutRemovesIt() = runBlocking {
        shadowOf(app as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val c = app.container
        c.settings.update { it.copy(remindLong = true, remindLongHours = 4) }
        val start = System.currentTimeMillis() - 5 * 3_600_000L
        c.repository.startTimer(projectId = null, startAtMs = start)
        c.reminders.refresh()
        assertNotNull(shown())
        assertEquals(2, shown().actions.size)

        c.reminders.snooze(ReminderRules.Type.LONG)
        assertNull(shown())

        c.repository.stopTimer()
        c.reminders.refresh()
        assertNull(shown())
    }

    @Test
    fun nothingWhenSwitchedOff() = runBlocking {
        val c = app.container
        c.repository.startTimer(projectId = null, startAtMs = System.currentTimeMillis() - 20 * 3_600_000L)
        c.reminders.refresh()
        assertNull(shown())
    }
}
