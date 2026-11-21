package dev.trening.app.feature.podesavanja

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Zvuk i vibracija (T056): odvojeni prekidači sa TalkBack semantikom, stanje se čuva, izbor alarm/obaveštenje. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ZvukTest {
    @get:Rule
    val compose = createComposeRule()

    @get:Rule
    val folder = TemporaryFolder()
    private lateinit var fixture: PodesavanjaFixture

    @Before
    fun prepare() {
        fixture = PodesavanjaFixture(folder.newFolder())
    }

    @After
    fun cleanUp() {
        fixture.close()
    }

    private fun show() {
        compose.showAtFontScale2 {
            ZvukIVibracijaScreen(fixture.dependencies(), title = "Zvuk i vibracija")
        }
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Vibracija")).fetchSemanticsNodes().isNotEmpty() }
    }

    private fun awaitPreference(condition: suspend () -> Boolean) = compose.awaitPreference(condition)

    private val switches = listOf(SOUND_SWITCH_TAG, VIBRATION_SWITCH_TAG, KEEP_SCREEN_SWITCH_TAG)

    @Test
    fun triOdvojenaPrekidacaSaUlogomPrekidacaIPodrazumevanoUkljuceno() {
        show()
        for (tag in switches) {
            compose
                .onNodeWithTag(tag)
                .performScrollTo()
                .assertHeightIsAtLeast(48.dp)
                .assertIsOn()
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        }
        compose.assertNoHorizontalScroll()
    }

    @Test
    fun svakiPrekidacSeMenjaNezavisnoICuva() {
        show()
        compose.onNodeWithTag(SOUND_SWITCH_TAG).performScrollTo().performClick()
        awaitPreference { !fixture.preferences.soundEnabled.first() }
        compose.onNodeWithTag(SOUND_SWITCH_TAG).assertIsOff()
        compose.onNodeWithTag(VIBRATION_SWITCH_TAG).assertIsOn()
        compose.onNodeWithTag(KEEP_SCREEN_SWITCH_TAG).assertIsOn()
        assertEquals(true, runBlocking { fixture.preferences.vibrationEnabled.first() })

        compose.onNodeWithTag(VIBRATION_SWITCH_TAG).performScrollTo().performClick()
        awaitPreference { !fixture.preferences.vibrationEnabled.first() }
        compose.onNodeWithTag(KEEP_SCREEN_SWITCH_TAG).performScrollTo().performClick()
        awaitPreference { !fixture.preferences.keepScreenOn.first() }
        val off = SemanticsMatcher.expectValue(SemanticsProperties.ToggleableState, ToggleableState.Off)
        for (tag in switches) {
            compose.onNodeWithTag(tag).assert(off)
        }
    }

    @Test
    fun izborAlarmIliObavestenjeSeMenjaICuva() {
        show()
        compose.waitUntil(5_000) { compose.onAllNodes(hasText("Kao alarm")).fetchSemanticsNodes().isNotEmpty() }
        compose
            .onNodeWithTag(USAGE_ALARM_TAG)
            .performScrollTo()
            .assertIsSelected()
            .assertHeightIsAtLeast(48.dp)
        compose
            .onNodeWithTag(USAGE_NOTIFICATION_TAG)
            .performScrollTo()
            .assertIsNotSelected()
            .performClick()
        awaitPreference { !fixture.preferences.soundUsageAlarm.first() }
        compose.onNodeWithTag(USAGE_NOTIFICATION_TAG).assertIsSelected()
        compose.onNodeWithTag(USAGE_ALARM_TAG).assertIsNotSelected()
        compose.onNodeWithTag(USAGE_ALARM_TAG).performScrollTo().performClick()
        awaitPreference { fixture.preferences.soundUsageAlarm.first() }
        compose.onNodeWithTag(USAGE_ALARM_TAG).assertIsSelected()
    }
}
