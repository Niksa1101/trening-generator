package dev.trening.designsystem.component

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TgNumberStepperTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val emitted = mutableListOf<Int>()

    private fun show(
        start: Int,
        range: IntRange,
        step: Int = 1,
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            var value by remember { mutableIntStateOf(start) }
            TgTheme {
                OverlaysFontScale(fontScale) {
                    TgNumberStepper(
                        value = value,
                        onValueChange = {
                            emitted += it
                            value = it
                        },
                        label = "Ponavljanja",
                        range = range,
                        step = step,
                    )
                }
            }
        }
    }

    @Test
    fun staysWithinBounds() {
        show(start = 1, range = 0..2)
        val plus = composeRule.onNodeWithTag(TG_STEPPER_PLUS_TAG)
        val minus = composeRule.onNodeWithTag(TG_STEPPER_MINUS_TAG)

        plus.performClick()
        plus.assertIsNotEnabled()
        plus.performClick() // isključeno dugme ne emituje
        minus.performClick()
        minus.performClick()
        minus.assertIsNotEnabled()
        minus.performClick()

        assertEquals(listOf(2, 1, 0), emitted)
        assertTrue(emitted.all { it in 0..2 })
        plus.assertIsEnabled()
    }

    @Test
    fun stepIsClampedToRange() {
        show(start = 8, range = 0..10, step = 5)
        composeRule.onNodeWithTag(TG_STEPPER_PLUS_TAG).performClick()
        composeRule.onNodeWithTag(TG_STEPPER_MINUS_TAG).performClick()
        assertEquals(listOf(10, 5), emitted)
    }

    @Test
    fun outOfRangeValueIsShownClamped() {
        show(start = 50, range = 0..10)
        composeRule.onNodeWithContentDescription("Ponavljanja: 10").assertExists()
        composeRule.onNodeWithTag(TG_STEPPER_PLUS_TAG).assertIsNotEnabled()
    }

    @Test
    fun buttonsAreTrainingSizeAndDescribed() {
        show(start = 5, range = 0..10)
        composeRule.onNodeWithContentDescription("Smanji: Ponavljanja").assertExists()
        composeRule.onNodeWithContentDescription("Povećaj: Ponavljanja").assertExists()
        listOf(TG_STEPPER_MINUS_TAG, TG_STEPPER_PLUS_TAG).forEach {
            composeRule.onNodeWithTag(it).assertWidthIsAtLeast(56.dp).assertHeightIsAtLeast(56.dp)
        }
    }

    @Test
    fun worksAtFontScaleTwo() {
        show(start = 12, range = 0..60, fontScale = 2f)
        composeRule.onNodeWithTag(TG_STEPPER_PLUS_TAG).performClick()
        composeRule.onNodeWithContentDescription("Ponavljanja: 13").assertExists()
    }
}
