package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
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

private val Series = listOf("3. avg" to 8f, "31. avg" to 14f, "16. nov" to 12f)

/** [TgStatTile] i [TgLineChart]. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgStatsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun statTileMergesNumberAndLabel() {
        composeRule.setCoreContent { TgStatTile("12", "Odrađeno", status = TgStatus.Done) }
        composeRule.onNodeWithText("12").assertHasNoClickAction()
        composeRule.onNodeWithText("Odrađeno").assertExists()
    }

    @Test
    fun statTilesInTwoColumnsAreNotClippedAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TgStatTile("100 %", "Procenat plana", Modifier.weight(1f))
                TgStatTile("12", "Preskočeno", Modifier.weight(1f), status = TgStatus.Skipped)
            }
        }
        composeRule.assertCoreNoClipping()
    }

    @Test
    fun statTileLabelWithStatusStaysOnOneLineAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TgStatTile("12", "Odrađeno", Modifier.weight(1f), status = TgStatus.Done)
                TgStatTile("2", "Preskočeno", Modifier.weight(1f), status = TgStatus.Skipped)
            }
        }
        val layouts = mutableListOf<TextLayoutResult>()
        composeRule
            .onNodeWithText("Preskočeno", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        assertEquals(1, layouts.single().lineCount)
    }

    @Test
    fun chartShowsLastAndBestAndOneSummary() {
        composeRule.setCoreContent { TgLineChart(Series, a11ySummary = "Zgib: poslednja 12, najbolja 14") }
        composeRule
            .onNodeWithContentDescription("Zgib: poslednja 12, najbolja 14")
            .assertContentDescriptionEquals("Zgib: poslednja 12, najbolja 14")
        listOf("Poslednja", "Najbolja", "12", "14", "3. avg", "16. nov").forEach {
            composeRule.onNodeWithText(it, useUnmergedTree = true).assertExists()
        }
        composeRule.onNodeWithTag(TG_LINE_CHART_CANVAS_TAG, useUnmergedTree = true).assertExists()
    }

    @Test
    fun chartUsesGivenRecordAndFormat() {
        composeRule.setCoreContent {
            TgLineChart(Series, a11ySummary = "sažetak", best = 20f, formatValue = { "${it.toInt()} pon." })
        }
        composeRule.onNodeWithText("20 pon.", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithText("12 pon.", useUnmergedTree = true).assertExists()
    }

    @Test
    fun emptyChartShowsNothing() {
        composeRule.setCoreContent { TgLineChart(emptyList(), a11ySummary = "prazno") }
        composeRule.onNodeWithContentDescription("prazno").assertDoesNotExist()
    }

    @Test
    fun chartIsNotClippedAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            Column(Modifier.padding(horizontal = 12.dp)) {
                TgLineChart(Series, a11ySummary = "sažetak")
                TgLineChart(listOf("jedina tačka 16. novembar" to 12.5f), a11ySummary = "jedna")
            }
        }
        composeRule.assertCoreNoClipping()
    }

    @Test
    fun valuesAreFormattedWithoutNeedlessDecimals() {
        assertEquals("12", tgFormatChartValue(12f))
        assertEquals("12,5", tgFormatChartValue(12.5f))
    }

    @Test
    fun pointsSpanWidthAndHighestValueIsOnTop() {
        val offsets = tgChartOffsets(listOf(8f, 14f, 12f), width = 100f, height = 50f, inset = 5f)
        assertEquals(listOf(5f, 50f, 95f), offsets.map { it.x })
        assertEquals(45f, offsets[0].y)
        assertEquals(5f, offsets[1].y)
        assertTrue(offsets[2].y > offsets[1].y && offsets[2].y < offsets[0].y)
        // jedna tačka i ravna serija su na sredini
        assertEquals(50f, tgChartOffsets(listOf(3f), 100f, 50f, 5f).single().x)
        assertEquals(listOf(25f, 25f), tgChartOffsets(listOf(3f, 3f), 100f, 50f, 5f).map { it.y })
        assertTrue(tgChartOffsets(emptyList(), 100f, 50f, 5f).isEmpty())
    }
}
