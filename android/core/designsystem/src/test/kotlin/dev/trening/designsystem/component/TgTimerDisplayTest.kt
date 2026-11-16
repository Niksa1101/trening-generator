package dev.trening.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import dev.trening.designsystem.theme.TgTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TgTimerDisplayTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val noLiveRegion = SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion)
    private val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    @Test
    fun liveRegionChangesOnlyOnEvents() {
        var time by mutableStateOf("01:30")
        var event by mutableStateOf<String?>(null)
        composeRule.setContent {
            TgTheme { TgTimerDisplay(time = time, event = event, timeDescription = "1 minut i 30 sekundi") }
        }
        composeRule.onNodeWithTag(TG_TIMER_TIME_TAG).assert(noLiveRegion)
        composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assert(polite).assertTextEquals("")

        // vreme teče svake sekunde: red za događaje se ne dira
        listOf("01:29", "01:28", "01:27", "01:26").forEach {
            time = it
            composeRule.waitForIdle()
            composeRule.onNodeWithTag(TG_TIMER_TIME_TAG).assert(noLiveRegion)
            composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assertTextEquals("")
        }

        event = "Pauza završena"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assert(polite).assertTextEquals("Pauza završena")
        composeRule.onNodeWithTag(TG_TIMER_TIME_TAG).assert(noLiveRegion)

        time = "01:25"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assertTextEquals("Pauza završena")
    }

    @Test
    fun timeIsSpokenWithDescription() {
        composeRule.setContent { TgTheme { TgTimerDisplay(time = "01:30", timeDescription = "1 minut i 30 sekundi") } }
        composeRule.onNodeWithTag(TG_TIMER_TIME_TAG).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("1 minut i 30 sekundi")),
        )
    }

    @Test
    fun largeTimeShrinksToFitAtFontScaleTwo() {
        composeRule.setContent {
            TgTheme { OverlaysFontScale(2f) { TgTimerDisplay(time = "12:45", event = "Krug 3") } }
        }
        composeRule.onNodeWithTag(TG_TIMER_TIME_TAG).assertTextEquals("12:45")
        composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assertTextEquals("Krug 3")
    }
}
