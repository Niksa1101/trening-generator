package dev.trening.app

import android.view.WindowManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.trening.app.nav.TopLevelTab
import dev.trening.app.nav.bottomBarTabTag
import dev.trening.app.ui.placeholderTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * FLAG_SECURE i recents (TECH 6.5, PRD F1.6). Release uvek ima `SECURE_SCREENS = true`; u debug-u
 * se zastita iskljucuje samo sa `-Papp.debugSecureScreens=false`, i tada test proverava da je
 * iskljucena.
 */
@RunWith(RobolectricTestRunner::class)
class MainActivitySecurityTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun prozorJeZasticen() {
        val activity = composeRule.activity
        val secure = activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        assertEquals(BuildConfig.SECURE_SCREENS, secure)
        assertEquals(!BuildConfig.SECURE_SCREENS, activity.recentsScreenshotEnabled)
    }

    @Test
    fun startPrikazujeDanasSaDonjomTrakom() {
        composeRule.onNodeWithTag(placeholderTag("Danas")).assertExists()
        TopLevelTab.entries.forEach { composeRule.onNodeWithTag(bottomBarTabTag(it)).assertExists() }
        assertFalse(composeRule.activity.isFinishing)
    }
}
