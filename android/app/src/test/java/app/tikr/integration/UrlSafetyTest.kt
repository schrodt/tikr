package app.tikr.integration

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Robolectric mit TestApp, damit übersetzte Texte (Lang/tr) verfügbar sind; Sprache Deutsch.
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = app.tikr.ui.TestApp::class, sdk = [34])
class UrlSafetyTest {
    @Test
    fun localHosts() {
        listOf("192.168.1.20", "10.0.0.5", "172.20.1.1", "127.0.0.1", "100.101.2.3", "localhost", "truenas",
            "nas.local", "server.lan", "box.fritz.box", "pi.home.arpa", "nas.tail1234.ts.net", "::1", "fd00::5")
            .forEach { assertTrue(it, UrlSafety.isLocal(it)) }
        listOf("example.com", "8.8.8.8", "172.32.0.1", "192.169.0.1", "cloud.example.de")
            .forEach { assertFalse(it, UrlSafety.isLocal(it)) }
    }

    @Test
    fun hints() {
        assertNull(UrlSafety.cleartextHint("https://example.com/api/v1/events"))
        assertNull(UrlSafety.cleartextHint("cloud.example.de"))
        assertEquals("192.168.1.20", UrlSafety.host("http://192.168.1.20:8000/api/v1/events"))
        assertTrue(UrlSafety.cleartextHint("http://192.168.1.20:8000/api/v1/events")!!.contains("eigenen Netz"))
        assertTrue(UrlSafety.cleartextHint("HTTP://example.com/x/{{entry.id}}")!!.contains("Internet"))
        assertNotNull(UrlSafety.cleartextHint("http://"))
    }
}
