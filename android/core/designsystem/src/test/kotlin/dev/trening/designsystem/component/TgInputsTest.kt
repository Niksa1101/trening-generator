package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertRangeInfoEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgInputsTest {
    @get:Rule
    val composeRule = createComposeRule()

    // TgTextField

    @Test
    fun textFieldAcceptsInputAndMeetsTouchTarget() {
        composeRule.setCoreContent {
            var text by remember { mutableStateOf("") }
            TgTextField(value = text, onValueChange = { text = it }, label = "Naziv", supportingText = "Pomoć")
        }
        composeRule.onNodeWithText("Naziv").assertIsEnabled().assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Naziv").performTextInput("Lakat")
        composeRule.onNodeWithText("Lakat").assertExists()
        composeRule.onNodeWithText("Pomoć").assertExists()
    }

    @Test
    fun textFieldShowsErrorAsTextAndSemantics() {
        composeRule.setCoreContent {
            TgTextField(value = "abc", onValueChange = {}, label = "Broj", errorText = "Unesi broj")
        }
        composeRule.onNodeWithText("Unesi broj").assertExists()
        composeRule.onNodeWithText("abc").assert(SemanticsMatcher.expectValue(SemanticsProperties.Error, "Unesi broj"))
    }

    @Test
    fun disabledTextFieldIsNotEnabled() {
        composeRule.setCoreContent { TgTextField(value = "x", onValueChange = {}, label = "Polje", enabled = false) }
        composeRule.onNodeWithText("x").assertIsNotEnabled()
    }

    @Test
    fun textFieldRendersWithoutClippingAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            TgTextField(
                value = "Vrednost",
                onValueChange = {},
                label = "Naziv vežbe",
                supportingText = "Pomoćni tekst ispod polja",
            )
        }
        composeRule.assertCoreNoClipping()
    }

    // TgSwitch

    @Test
    fun switchTogglesFromRowAndHasSwitchRole() {
        composeRule.setCoreContent {
            var on by remember { mutableStateOf(false) }
            TgSwitch(checked = on, onCheckedChange = { on = it }, label = "Podsetnici", description = "Svako jutro")
        }
        composeRule
            .onNodeWithText("Podsetnici")
            .assert(hasRole(Role.Switch))
            .assertIsOff()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Podsetnici").performClick()
        composeRule.onNodeWithText("Podsetnici").assertIsOn()
        composeRule.onNodeWithText("Svako jutro").assertExists()
    }

    @Test
    fun disabledSwitchIgnoresClicks() {
        var changes = 0
        composeRule.setCoreContent {
            TgSwitch(checked = true, onCheckedChange = { changes++ }, label = "Zaključano", enabled = false)
        }
        composeRule.onNodeWithText("Zaključano").assertIsNotEnabled().performClick()
        assertEquals(0, changes)
    }

    @Test
    fun switchRendersWithoutClippingAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            TgSwitch(checked = true, onCheckedChange = {}, label = "Zvučni signal na kraju pauze", description = "Opis")
        }
        composeRule.assertCoreNoClipping()
    }

    // TgTabs

    @Test
    fun tabsExposeSelectionAndReportClicks() {
        composeRule.setCoreContent {
            var selected by remember { mutableIntStateOf(0) }
            TgTabs(options = listOf("Nedelja", "Ciklus"), selectedIndex = selected, onSelect = { selected = it })
        }
        composeRule
            .onNodeWithText("Nedelja")
            .assert(hasRole(Role.Tab))
            .assertIsSelected()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Ciklus").assertIsNotSelected().performClick()
        composeRule.onNodeWithText("Ciklus").assertIsSelected()
        composeRule.onNodeWithText("Nedelja").assertIsNotSelected()
    }

    @Test
    fun tabsRenderWithoutClippingAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            TgTabs(options = listOf("Nedelja", "Ciklus", "Plan"), selectedIndex = 1, onSelect = {})
        }
        composeRule.assertCoreNoClipping()
    }

    // TgProgress

    @Test
    fun progressExposesRangeInfoAndDescription() {
        composeRule.setCoreContent { TgProgress(progress = 0.4f, contentDescription = "Napredak 40 posto") }
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
            .assertRangeInfoEquals(ProgressBarRangeInfo(0.4f, 0f..1f))
            .assertContentDescriptionEquals("Napredak 40 posto")
    }

    @Test
    fun stepProgressShowsStepAsText() {
        composeRule.setCoreContent { Column { TgStepProgress(step = 2, totalSteps = 5) } }
        composeRule.onNodeWithText("Korak 2 od 5").assertExists()
        composeRule
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo), useUnmergedTree = true)
            .assertRangeInfoEquals(ProgressBarRangeInfo(0.4f, 0f..1f))
    }

    @Test
    fun stepProgressClampsOutOfRangeValues() {
        composeRule.setCoreContent { TgStepProgress(step = 9, totalSteps = 5) }
        composeRule.onNodeWithText("Korak 5 od 5").assertTextEquals("Korak 5 od 5")
    }

    @Test
    fun progressRendersWithoutClippingAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) { TgStepProgress(step = 3, totalSteps = 7) }
        composeRule.assertCoreNoClipping()
    }
}
