package dev.trening.designsystem.component

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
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
class TgScaleSelectorTest {
    // Sistemski font 2.0 se postavlja pre pravljenja Activity-ja (order = 0), pa stiže i u prozore
    // dijaloga i sheet-a; posle testa se vraća na 1.0 (D136, T091 C8).
    @get:Rule(order = 0)
    val systemFont = SystemFontScaleRule(2f)

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    private val taps = mutableListOf<Int>()

    private fun show(
        range: IntRange,
        initial: Int? = null,
        labels: Map<Int, String> = emptyMap(),
    ) {
        composeRule.setCoreContent {
            var selected by remember { mutableStateOf(initial) }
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
        show(range = TgScales.ZeroToTen)
        TgScales.ZeroToTen.forEach { v ->
            composeRule.onNodeWithTag(tgScaleTag(v)).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(56.dp)
        }
        val first = composeRule.onNodeWithTag(tgScaleTag(0)).getUnclippedBoundsInRoot()
        val last = composeRule.onNodeWithTag(tgScaleTag(10)).getUnclippedBoundsInRoot()
        assertTrue("0-10 se lomi u dva reda na 328dp", last.top > first.top)
        assertTrue(last.right <= 328.dp)
        composeRule.assertCoreNoClipping()
    }

    @Test
    fun labelsAreNotClippedAtFontScaleTwo() {
        show(range = TgScales.ZeroToFour, initial = 2, labels = mapOf(2 to "Srednje"))
        composeRule.assertCoreNoClipping()
    }

    @Test
    fun endLabelsStackAndKeepWholeWordsAtFontScaleTwo() {
        // D239: u kartici forme unutar dijaloga (unos posle treninga) "Maksimalno" se lomilo usred reči.
        composeRule.setCoreContent {
            TgScaleSelector(
                range = TgScales.ZeroToTen,
                selected = null,
                onSelect = {},
                modifier = Modifier.width(264.dp),
                lowLabel = "Lako",
                highLabel = "Maksimalno",
            )
        }
        val low = composeRule.onNodeWithText("Lako").getUnclippedBoundsInRoot()
        val high = composeRule.onNodeWithText("Maksimalno").getUnclippedBoundsInRoot()
        assertTrue("krajevi skale su jedan ispod drugog", high.top >= low.bottom)
        assertEquals(1, lineCount("Maksimalno"))
        composeRule.assertCoreNoClipping()
    }

    private fun lineCount(text: String): Int {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
        return results.first().lineCount
    }

    @Test
    fun shortScaleStaysInOneRow() {
        show(range = TgScales.OneToFive)
        val first = composeRule.onNodeWithTag(tgScaleTag(1)).getUnclippedBoundsInRoot()
        val last = composeRule.onNodeWithTag(tgScaleTag(5)).getUnclippedBoundsInRoot()
        assertEquals(first.top, last.top)
    }
}
