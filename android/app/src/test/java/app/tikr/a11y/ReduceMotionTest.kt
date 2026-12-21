package app.tikr.a11y

import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import app.tikr.ui.TestApp
import app.tikr.ui.reduceMotion
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class ReduceMotionTest {
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    @Test
    fun followsSystemAnimationScale() {
        val r = app.contentResolver
        Settings.Global.putFloat(r, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        Settings.Global.putFloat(r, Settings.Global.TRANSITION_ANIMATION_SCALE, 1f)
        assertFalse(reduceMotion(app))
        Settings.Global.putFloat(r, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertTrue(reduceMotion(app))
        Settings.Global.putFloat(r, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        Settings.Global.putFloat(r, Settings.Global.TRANSITION_ANIMATION_SCALE, 0f)
        assertTrue(reduceMotion(app))
    }
}
