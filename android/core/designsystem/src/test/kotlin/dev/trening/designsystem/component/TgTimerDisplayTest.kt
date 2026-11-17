package dev.trening.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgTimerDisplayTest {
    // Sistemski font 2.0 se postavlja pre pravljenja Activity-ja (order = 0), pa stiže i u prozore
    // dijaloga i sheet-a; posle testa se vraća na 1.0 (D136, T091 C8).
    @get:Rule(order = 0)
    val systemFont = SystemFontScaleRule(2f)

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val noLiveRegion = SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion)
    private val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)

    @Test
    fun liveRegionChangesOnlyOnEvents() {
        var time by mutableStateOf("01:30")
        var event by mutableStateOf<TgTimerEvent?>(null)
        composeRule.setCoreContent {
            TgTimerDisplay(time = time, event = event, timeDescription = "1 minut i 30 sekundi")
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

        event = TgTimerEvent("Pauza završena", sequence = 1)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assert(polite).assertTextEquals("Pauza završena")
        composeRule.onNodeWithTag(TG_TIMER_TIME_TAG).assert(noLiveRegion)

        time = "01:25"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assertTextEquals("Pauza završena")
    }

    @Test
    fun repeatedEventWithNewSequenceIsClearedForOneFrameThenShownAgain() {
        var event by mutableStateOf<TgTimerEvent?>(TgTimerEvent("Još 10 sekundi", sequence = 1))
        composeRule.setCoreContent { TgTimerDisplay(time = "00:10", event = event) }
        composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assertTextEquals("Još 10 sekundi")

        // ručno stepenovanje frejmova da se vidi međustanje
        composeRule.mainClock.autoAdvance = false
        event = TgTimerEvent("Još 10 sekundi", sequence = 2)
        val seen = mutableListOf<String>()
        repeat(6) {
            composeRule.mainClock.advanceTimeByFrame()
            seen += composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).fetchTexts()
        }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        check("" in seen) { "red za događaje se nije ispraznio između istih događaja: $seen" }
        composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assertTextEquals("Još 10 sekundi")
        check(seen.indexOf("") < seen.lastIndexOf("Još 10 sekundi")) { "tekst se nije vratio posle pražnjenja: $seen" }
    }

    @Test
    fun sameEventDoesNotBlinkWhenSequenceIsUnchanged() {
        var time by mutableStateOf("00:10")
        composeRule.setCoreContent {
            TgTimerDisplay(time = time, event = TgTimerEvent("Krug 3", sequence = 4))
        }
        time = "00:09"
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assertTextEquals("Krug 3")
    }

    @Test
    fun timeIsSpokenWithDescription() {
        composeRule.setCoreContent { TgTimerDisplay(time = "01:30", timeDescription = "1 minut i 30 sekundi") }
        composeRule.onNodeWithTag(TG_TIMER_TIME_TAG).assert(
            SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("1 minut i 30 sekundi")),
        )
    }

    @Test
    fun largeTimeShrinksToFitAtFontScaleTwo() {
        composeRule.setCoreContent { TgTimerDisplay(time = "12:45", event = TgTimerEvent("Krug 3", sequence = 1)) }
        composeRule.onNodeWithTag(TG_TIMER_TIME_TAG).assertTextEquals("12:45")
        composeRule.onNodeWithTag(TG_TIMER_EVENT_TAG).assertTextEquals("Krug 3")
        composeRule.assertCoreNoClipping()
    }
}

private fun androidx.compose.ui.test.SemanticsNodeInteraction.fetchTexts(): List<String> =
    fetchSemanticsNode()
        .config
        .getOrNull(SemanticsProperties.Text)
        .orEmpty()
        .map { it.text }
        .ifEmpty { listOf("") }
