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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgNumberStepperTest {
    // Sistemski font 2.0 se postavlja pre pravljenja Activity-ja (order = 0), pa stiže i u prozore
    // dijaloga i sheet-a; posle testa se vraća na 1.0 (D136, T091 C8).
    @get:Rule(order = 0)
    val systemFont = SystemFontScaleRule(2f)

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val emitted = mutableListOf<Int>()

    private fun show(
        start: Int,
        range: IntRange,
        step: Int = 1,
    ) {
        composeRule.setCoreContent {
            var value by remember { mutableIntStateOf(start) }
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
        show(start = 12, range = 0..60)
        composeRule.onNodeWithTag(TG_STEPPER_PLUS_TAG).performClick()
        composeRule.onNodeWithContentDescription("Ponavljanja: 13").assertExists()
        composeRule.assertCoreNoClipping()
    }
}
