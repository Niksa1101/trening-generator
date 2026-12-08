package dev.trening.app

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.core.view.WindowCompat
import dev.trening.app.lock.UnlockedAppRule
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/** Aplikacija je uvek tamna (D234), pa ikonice sistemskih traka moraju biti svetle i u svetloj temi sistema (D243). */
@RunWith(RobolectricTestRunner::class)
class MainActivitySystemBarsTest {
    @get:Rule(order = 0)
    val unlocked = UnlockedAppRule()

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    @Test
    fun ikoniceSistemskihTrakaSuSvetle() {
        val activity = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        val controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)

        assertFalse(controller.isAppearanceLightStatusBars)
        assertFalse(controller.isAppearanceLightNavigationBars)
    }
}
