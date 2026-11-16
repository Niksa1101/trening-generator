package dev.trening.designsystem.component

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TgSetSquareTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun stateIs(text: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, text)

    @Test
    fun stateDescriptionsNameSetPartAndState() {
        composeRule.setContent {
            TgTheme {
                TgSetSquareGroup(title = "JR 1–6") {
                    TgSetSquare("1", TgSetState.Done, onClick = {}, setNumber = 2, partNumber = 1)
                    TgSetSquare("2", TgSetState.Active, onClick = {}, setNumber = 2, partNumber = 2)
                    TgSetSquare("3", TgSetState.Pending, onClick = {}, setNumber = 2, partNumber = 3)
                    TgSetSquare("4", TgSetState.Skipped, onClick = {}, setNumber = 2, partNumber = 4)
                    TgSetSquare("12", TgSetState.Done, onClick = {}, setNumber = 3)
                }
            }
        }
        composeRule.onNodeWithText("1").assert(stateIs("Serija 2, deo 1, urađeno"))
        composeRule.onNodeWithText("2").assert(stateIs("Serija 2, deo 2, aktivna"))
        composeRule.onNodeWithText("3").assert(stateIs("Serija 2, deo 3, nije urađeno"))
        composeRule.onNodeWithText("4").assert(stateIs("Serija 2, deo 4, preskočeno"))
        composeRule.onNodeWithText("12").assert(stateIs("Serija 3, urađeno"))
        composeRule.onNodeWithText("JR 1–6").assertExists()
    }

    @Test
    fun squareIsTrainingSizeAndClickable() {
        var clicks = 0
        composeRule.setContent {
            TgTheme { TgSetSquare("12", TgSetState.Pending, onClick = { clicks++ }, setNumber = 1) }
        }
        composeRule
            .onNodeWithText("12")
            .assertWidthIsAtLeast(56.dp)
            .assertHeightIsAtLeast(56.dp)
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun longClickEditsActualCount() {
        var longClicks = 0
        composeRule.setContent {
            TgTheme {
                TgSetSquare(
                    label = "12",
                    state = TgSetState.Done,
                    onClick = {},
                    setNumber = 1,
                    onLongClick = { longClicks++ },
                    onLongClickLabel = "Izmeni broj",
                )
            }
        }
        composeRule.onNodeWithText("12").performTouchInput { longClick() }
        assertEquals(1, longClicks)
    }

    @Test
    fun worksAtFontScaleTwo() {
        composeRule.setContent {
            TgTheme {
                OverlaysFontScale(2f) {
                    TgSetSquareGroup(title = "Krug 1") {
                        repeat(6) { TgSetSquare("${it + 1}", TgSetState.Done, onClick = {}, setNumber = it + 1) }
                    }
                }
            }
        }
        composeRule.onNode(hasText("6")).assertWidthIsAtLeast(56.dp).assertHeightIsAtLeast(56.dp)
    }
}
