package app.tikr.premium

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import app.tikr.R
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import app.tikr.ui.PremiumLock
import app.tikr.ui.TestApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi")
class PremiumTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private fun t(id: Int) = compose.activity.getString(id)
    private val ctx get() = ApplicationProvider.getApplicationContext<TestApp>()

    @Test
    fun fossIsAlwaysUnlocked() {
        val store = PremiumStore(ctx)
        assertTrue(store.alwaysUnlocked)
        assertTrue(store.unlocked.value)
        store.setPurchased(false)
        assertTrue(store.unlocked.value)
        assertTrue(ctx.container.premium.unlocked.value)
    }

    @Test
    fun playUnlocksAfterPurchaseAndRemembersIt() {
        val store = PremiumStore(ctx, alwaysUnlocked = false)
        assertFalse(store.unlocked.value)
        store.setPurchased(true)
        assertTrue(store.unlocked.value)
        assertTrue(PremiumStore(ctx, alwaysUnlocked = false).unlocked.value)
        store.setPurchased(false)
        assertFalse(PremiumStore(ctx, alwaysUnlocked = false).unlocked.value)
    }

    @Test
    fun lockedContentCannotBeUsed() {
        val store = PremiumStore(ctx, alwaysUnlocked = false)
        var clicks = 0
        compose.setContent {
            MaterialTheme { PremiumLock(store) { TextButton(onClick = { clicks++ }) { Text("Sonderfunktion") } } }
        }
        compose.onNodeWithText(t(R.string.premium_badge)).assertExists()
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText("Sonderfunktion")).fetchSemanticsNodes().size)
        compose.onNodeWithContentDescription(t(R.string.premium_title)).performClick()
        compose.onNodeWithText(t(R.string.premium_locked_text)).assertExists()
        assertEquals(0, clicks)
        compose.onNodeWithText(t(R.string.common_ok)).performClick()

        // Nach dem Kauf frei
        compose.runOnIdle { store.setPurchased(true) }
        compose.onNodeWithText("Sonderfunktion").performClick()
        assertEquals(1, clicks)
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText(t(R.string.premium_badge))).fetchSemanticsNodes().size)
    }
}
