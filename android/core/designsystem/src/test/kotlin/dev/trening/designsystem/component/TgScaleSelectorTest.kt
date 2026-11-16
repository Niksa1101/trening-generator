package dev.trening.designsystem.component

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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
class TgScaleSelectorTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val taps = mutableListOf<Int>()

    private fun show(
        range: IntRange,
        initial: Int? = null,
        labels: Map<Int, String> = emptyMap(),
        fontScale: Float = 1f,
    ) {
        composeRule.setContent {
            var selected by remember { mutableStateOf(initial) }
            TgTheme {
                OverlaysFontScale(fontScale) {
                    TgScaleSelector(
                        range = range,
                        selected = selected,
                        onSelect = {
                            taps += it
                            selected = it
                        },
                        modifier = Modifier.width(328.dp),
                        valueLabels = labels,
                    )
                }
            }
        }
    }

    private fun assertOneTapPerValue(range: IntRange) {
        show(range)
        range.forEach { v -> composeRule.onNodeWithTag(tgScaleTag(v)).performClick() }
        assertEquals(range.toList(), taps)
        composeRule.onNodeWithTag(tgScaleTag(range.last)).assertIsSelected()
    }

    @Test
    fun oneTapPerValueZeroToFour() = assertOneTapPerValue(TgScales.ZeroToFour)

    @Test
    fun oneTapPerValueOneToFive() = assertOneTapPerValue(TgScales.OneToFive)

    @Test
    fun oneTapPerValueZeroToTen() = assertOneTapPerValue(TgScales.ZeroToTen)

    @Test
    fun valueAndLabelAreAnnounced() {
        show(range = TgScales.ZeroToFour, initial = 2, labels = mapOf(2 to "Srednje"))
        composeRule.onNodeWithContentDescription("2, Srednje").assertExists()
        composeRule.onNodeWithText("Izabrano: 2 – Srednje").assertExists()
        composeRule.onNodeWithTag(tgScaleTag(2)).assertIsSelected()
    }

    @Test
    fun buttonsMeetTouchTargetsAndWrapOnNarrowWidth() {
        show(range = TgScales.ZeroToTen, fontScale = 2f)
        TgScales.ZeroToTen.forEach { v ->
            composeRule.onNodeWithTag(tgScaleTag(v)).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(56.dp)
        }
        val first = composeRule.onNodeWithTag(tgScaleTag(0)).getUnclippedBoundsInRoot()
        val last = composeRule.onNodeWithTag(tgScaleTag(10)).getUnclippedBoundsInRoot()
        assertTrue("0-10 se lomi u dva reda na 328dp", last.top > first.top)
        assertTrue(last.right <= 328.dp)
    }

    @Test
    fun shortScaleStaysInOneRow() {
        show(range = TgScales.OneToFive)
        val first = composeRule.onNodeWithTag(tgScaleTag(1)).getUnclippedBoundsInRoot()
        val last = composeRule.onNodeWithTag(tgScaleTag(5)).getUnclippedBoundsInRoot()
        assertEquals(first.top, last.top)
    }
}
