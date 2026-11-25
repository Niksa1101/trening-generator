package dev.trening.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.DialogNavigator
import androidx.test.core.app.ApplicationProvider
import dev.trening.app.di.AppContainer
import dev.trening.app.di.SessionContainer
import dev.trening.app.feature.danas.DANAS_SCREEN_TAG
import dev.trening.app.feature.kljuc.KljucNevazi
import dev.trening.app.feature.reminders.ACTION_OPEN_REMINDERS
import dev.trening.app.lock.UnlockedAppRule
import dev.trening.app.nav.AppNavigator
import dev.trening.app.nav.FeatureContext
import dev.trening.app.nav.TopLevelTab
import dev.trening.app.nav.bottomBarTabTag
import dev.trening.app.nav.buildAppGraph
import dev.trening.app.time.FakeAppClock
import dev.trening.app.ui.placeholderTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner

/**
 * Aplikacija nema deep link-ove: Intent sa `NavController.KEY_DEEP_LINK_IDS` ne sme da otvori rutu
 * mimo Danas (npr. `KljucNevazi`), pa `MainActivity` skida extras i data (C1, T091).
 */
@RunWith(RobolectricTestRunner::class)
class MainActivityDeepLinkTest {
    @get:Rule(order = 0)
    val unlocked = UnlockedAppRule()

    @get:Rule(order = 1)
    val composeRule = createEmptyComposeRule()

    private val context: Context = ApplicationProvider.getApplicationContext()

    /** Id destinacije `KljucNevazi` iz stvarnog grafa aplikacije (isti id koji bi deep link ciljao). */
    private fun kljucNevaziId(): Int {
        val app = AppContainer(context, clock = FakeAppClock())
        val controller =
            NavHostController(context).apply {
                navigatorProvider.addNavigator(ComposeNavigator())
                navigatorProvider.addNavigator(DialogNavigator())
            }
        val featureContext = FeatureContext(app, SessionContainer(), AppNavigator(controller))
        val graph = buildAppGraph(controller, featureContext)
        return requireNotNull(graph.findNode(KljucNevazi)) { "KljucNevazi nije u grafu" }.id
    }

    private fun deepLinkIntent(): Intent =
        Intent(context, MainActivity::class.java).apply {
            putExtra(NavController.KEY_DEEP_LINK_IDS, intArrayOf(kljucNevaziId()))
            putExtra(NavController.KEY_DEEP_LINK_EXTRAS, Bundle())
            data = Uri.parse("dev.trening://kljuc")
        }

    @Test
    fun intentSaDeepLinkExtrasOtvaraDanasAKljucNevaziNe() {
        val controller = Robolectric.buildActivity(MainActivity::class.java, deepLinkIntent()).setup()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertExists()
        assertNoPlaceholder("KljucNevazi")
        assertNull(controller.get().intent.extras)
        assertNull(controller.get().intent.data)
    }

    @Test
    fun noviIntentSeCistiPreNegoStigneDoNavigacije() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        val activity = controller.get()
        controller.newIntent(deepLinkIntent())
        composeRule.waitForIdle()
        assertNull(activity.intent.extras)
        assertNull(activity.intent.data)
        assertNotNull(activity.intent.component)
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertExists()
        assertNoPlaceholder("KljucNevazi")
    }

    @Test
    fun tapNaPodsetnikVodiNaDanasBezPodmetnuteRute() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        composeRule.onNodeWithTag(bottomBarTabTag(TopLevelTab.PODESAVANJA)).performClick()

        controller.newIntent(deepLinkIntent().setAction(ACTION_OPEN_REMINDERS))

        composeRule.waitForIdle()
        composeRule.onNodeWithTag(DANAS_SCREEN_TAG).assertExists()
        assertNoPlaceholder("KljucNevazi")
        assertNull(controller.get().intent.extras)
        assertNull(controller.get().intent.data)
    }

    private fun assertNoPlaceholder(name: String) {
        val found = composeRule.onAllNodes(hasTestTag(placeholderTag(name))).fetchSemanticsNodes().size
        assertEquals("ekran $name ne sme da se otvori preko Intent-a", 0, found)
    }
}
