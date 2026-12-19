package app.tikr

import androidx.test.core.app.ApplicationProvider
import app.tikr.ui.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class CrashLogTest {
    @Test
    fun uncaughtExceptionIsRecorded() {
        val ctx = ApplicationProvider.getApplicationContext<TestApp>()
        CrashLog.clear(ctx)
        assertNull(CrashLog.read(ctx))
        var forwarded: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, e -> forwarded = e }
        CrashLog.install(ctx)
        val error = IllegalStateException("Testfehler")
        Thread.getDefaultUncaughtExceptionHandler()!!.uncaughtException(Thread.currentThread(), error)
        val report = CrashLog.read(ctx)!!
        assertTrue(report, report.startsWith("tikr "))
        assertTrue(report, "IllegalStateException: Testfehler" in report)
        assertEquals(error, forwarded) // Android bekommt den Absturz weiterhin
        CrashLog.clear(ctx)
        assertNull(CrashLog.read(ctx))
    }
}
