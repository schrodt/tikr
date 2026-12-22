package app.tikr.update

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.test.core.app.ApplicationProvider
import app.tikr.R
import app.tikr.data.SettingsStore
import app.tikr.ui.LocalContainer
import app.tikr.ui.TestApp
import app.tikr.ui.UpdateCard
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun release(tag: String, pre: Boolean = false, draft: Boolean = false, apk: Boolean = true) =
    """{"tag_name":"$tag","html_url":"https://github.com/schrodt/tikr/releases/tag/$tag","prerelease":$pre,"draft":$draft,
       "assets":[${if (apk) """{"name":"tikr.apk"}""" else ""}],"extra":1}"""

private fun list(vararg r: String) = r.joinToString(",", "[", "]")

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApp::class, sdk = [34])
class UpdateCheckTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val server = MockWebServer()
    private val app get() = ApplicationProvider.getApplicationContext<TestApp>()

    @After fun stop() = server.shutdown()

    private fun updates(installed: String = "0.7.0", enabled: Boolean = true, installer: String? = null) = Updates(
        app, SettingsStore(app), OkHttpClient(), installed, enabled, { installer }, server.url("/releases").toString(),
    )

    @Test
    fun versionsCompare() {
        val ordered = listOf("0.7.0", "0.7.1", "0.8.0-alpha", "0.8.0-beta1", "0.8.0-rc1", "0.8.0-rc2", "0.8.0", "0.10.0", "1.0.0")
        ordered.zipWithNext().forEach { (a, b) -> assertTrue("$a < $b", UpdateCheck.isNewer(b, a)) }
        assertFalse(UpdateCheck.isNewer("v0.7.0", "0.7.0"))
        assertFalse(UpdateCheck.isNewer("nightly", "0.7.0"))
    }

    @Test
    fun picksNewestFinalReleaseWithApk() {
        val body = list(
            release("v0.9.0-rc1", pre = true), release("v0.8.1", apk = false), release("v0.8.2", draft = true),
            release("v0.8.0"), release("v0.7.1"),
        )
        assertEquals("0.8.0", UpdateCheck.newest(body, "0.7.0", prereleases = false)?.version)
        assertEquals("0.9.0-rc1", UpdateCheck.newest(body, "0.7.0", prereleases = true)?.version)
        assertNull(UpdateCheck.newest(body, "0.8.0", prereleases = false))
        // Installierte Vorabversion: das passende finale Release wird gemeldet.
        assertEquals("0.8.0", UpdateCheck.newest(body, "0.8.0-rc1", prereleases = false)?.version)
        // Links außerhalb des Repositorys werden nicht geöffnet.
        assertNull(UpdateCheck.newest(body.replace("github.com/schrodt/", "example.org/"), "0.7.0", prereleases = false))
    }

    @Test
    fun checkStoresResultAndKeepsItOnErrors() = runBlocking {
        val u = updates()
        server.enqueue(MockResponse().setBody(list(release("v0.7.1"))))
        assertTrue(u.check(now = 1000))
        assertEquals("0.7.1", u.store.state.value.hint("0.7.0")?.version)
        server.enqueue(MockResponse().setResponseCode(403))
        assertFalse(u.check(now = 2000))
        assertTrue(u.store.state.value.failed)
        assertEquals("0.7.1", u.store.state.value.available("0.7.0")?.version)
        // Nach dem Update gilt das gemerkte Release nicht mehr.
        assertNull(u.store.state.value.available("0.7.1"))
    }

    @Test
    fun hidingAppliesToThisVersionOnly() = runBlocking {
        val u = updates()
        server.enqueue(MockResponse().setBody(list(release("v0.7.1"))))
        u.check()
        u.hide("0.7.1")
        assertNull(u.store.state.value.hint("0.7.0"))
        assertEquals("0.7.1", u.store.state.value.available("0.7.0")?.version)
        server.enqueue(MockResponse().setBody(list(release("v0.7.2"), release("v0.7.1"))))
        u.check()
        assertEquals("0.7.2", u.store.state.value.hint("0.7.0")?.version)
    }

    @Test
    fun noRequestInPlayBuildOrStoreInstall() = runBlocking {
        listOf(updates(enabled = false), updates(installer = "org.fdroid.fdroid"), updates(installer = "com.android.vending"))
            .forEach { assertFalse(it.supported); it.check() }
        assertTrue(updates(installer = "com.google.android.packageinstaller").supported)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun cardShowsAndCanBeHidden() {
        val container = app.container
        container.updates.store.found(
            UpdateCheck.Release("99.0.0", "https://github.com/schrodt/tikr/releases/tag/v99.0.0"), 1,
        )
        compose.setContent { CompositionLocalProvider(LocalContainer provides container) { UpdateCard() } }
        val title = compose.activity.getString(R.string.update_available, "99.0.0")
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithText(compose.activity.getString(R.string.update_hide)).performClick()
        compose.onNodeWithText(title).assertDoesNotExist()
    }
}
