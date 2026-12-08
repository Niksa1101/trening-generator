package dev.trening.designsystem.component

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate
import java.time.YearMonth

private val Today = LocalDate.of(2026, 12, 8)
private val Monday = LocalDate.of(2026, 12, 7)

private fun day(
    date: LocalDate,
    status: TgStatus? = TgStatus.Planned,
    clickable: Boolean = true,
) = TgCalendarDay(
    date = date,
    status = status,
    isToday = date == Today,
    clickable = clickable,
    a11yLabel = "dan $date",
)

private val Week = (0L..6L).map { day(Monday.plusDays(it)) }

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgCalendarTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun cell(date: LocalDate) = composeRule.onNodeWithTag(tgCalendarDayTag(date))

    private fun assertWithinScreen(date: LocalDate) {
        val bounds = cell(date).getUnclippedBoundsInRoot()
        assertTrue("ćelija $date izlazi iz 360dp: $bounds", bounds.left >= 0.dp && bounds.right <= 360.5.dp)
    }

    @Test
    fun weekStripShowsSevenCellsAndClickOpensThatDay() {
        var opened: LocalDate? = null
        composeRule.setCoreContent {
            TgWeekStrip(Week, onDay = { opened = it }, modifier = Modifier.padding(horizontal = TgTheme.spacing.gutter))
        }
        Week.forEach {
            cell(it.date)
                .assertHasClickAction()
                .assert(hasRole(Role.Button))
                .assertContentDescriptionEquals("dan ${it.date}")
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(72.dp)
        }
        cell(Today.plusDays(2)).performClick()
        assertEquals(Today.plusDays(2), opened)
    }

    @Test
    fun weekStripFitsAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            TgWeekStrip(Week, onDay = {}, modifier = Modifier.padding(horizontal = TgTheme.spacing.gutter))
        }
        Week.forEach {
            cell(it.date).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(72.dp)
            assertWithinScreen(it.date)
        }
        composeRule.assertCoreNoClipping()
    }

    @Test
    fun monthStartsOnMondayAndHasNoDaysOfOtherMonths() {
        composeRule.setCoreContent { Month() }
        // 1. decembar 2026. je utorak: druga kolona, desno od praznog ponedeljka.
        val first = cell(LocalDate.of(2026, 12, 1)).getUnclippedBoundsInRoot()
        val monday = cell(Monday).getUnclippedBoundsInRoot()
        assertTrue("prvi dan nije u drugoj koloni", first.left > monday.left)
        cell(LocalDate.of(2026, 11, 30)).assertDoesNotExist()
        cell(LocalDate.of(2027, 1, 1)).assertDoesNotExist()
        cell(LocalDate.of(2026, 12, 31)).assertExists()
        composeRule.onNodeWithTag(TG_MONTH_TITLE_TAG).assertTextEquals("Decembar 2026.")
        composeRule
            .onNodeWithTag(TG_MONTH_TITLE_TAG)
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }

    @Test
    fun legendNamesEveryStatus() {
        composeRule.setCoreContent { Month() }
        composeRule.onNodeWithTag(TG_CALENDAR_LEGEND_TAG).assertExists()
        listOf(
            "Urađeno",
            "Delimično",
            "Preskočeno",
            "Propušteno",
            "Danas",
            "Planirano",
            "Odmor: bez oznake, sivi broj",
            "Okvirno: plan se pravi na početku ciklusa",
        ).forEach { composeRule.onNodeWithText(it).assertExists() }
    }

    @Test
    fun onlyClickableDaysReact() {
        var opened: LocalDate? = null
        composeRule.setCoreContent { Month(onDay = { opened = it }) }
        // dan van mape i dan koji nije dodirljiv
        cell(LocalDate.of(2026, 12, 20)).assertHasNoClickAction()
        cell(LocalDate.of(2026, 12, 21)).assertHasNoClickAction()
        cell(Today).assertHeightIsAtLeast(56.dp).performClick()
        assertEquals(Today, opened)
    }

    @Test
    fun arrowsChangeMonthAndAreDisabledAtEdges() {
        var month by mutableStateOf(YearMonth.of(2026, 12))
        val first = YearMonth.of(2026, 11)
        val last = YearMonth.of(2027, 1)
        composeRule.setCoreContent {
            TgMonthCalendar(
                month = month,
                days = emptyMap(),
                onDay = {},
                onPrev = { month = month.minusMonths(1) },
                onNext = { month = month.plusMonths(1) },
                canPrev = month > first,
                canNext = month < last,
            )
        }
        composeRule.onNodeWithContentDescription("Prethodni mesec").assertExists()
        composeRule.onNodeWithContentDescription("Sledeći mesec").assertExists()
        composeRule.onNodeWithTag(TG_MONTH_NEXT_TAG).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag(TG_MONTH_NEXT_TAG).performClick()
        composeRule.onNodeWithTag(TG_MONTH_TITLE_TAG).assertTextEquals("Januar 2027.")
        composeRule.onNodeWithTag(TG_MONTH_NEXT_TAG).assertIsNotEnabled()
        composeRule.onNodeWithTag(TG_MONTH_PREV_TAG).assertIsEnabled().performClick()
        composeRule.onNodeWithTag(TG_MONTH_PREV_TAG).performClick()
        composeRule.onNodeWithTag(TG_MONTH_TITLE_TAG).assertTextEquals("Novembar 2026.")
        composeRule.onNodeWithTag(TG_MONTH_PREV_TAG).assertIsNotEnabled()
    }

    @Test
    fun monthFitsAtFontScaleTwoWithoutHorizontalScroll() {
        composeRule.setCoreContent(fontScale = 2f) {
            Month(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = TgTheme.spacing.gutter),
            )
        }
        (1..31).forEach {
            val date = LocalDate.of(2026, 12, it)
            cell(date).assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(56.dp)
            assertWithinScreen(date)
        }
        composeRule
            .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .assertCountEquals(0)
    }

    @Composable
    private fun Month(
        modifier: Modifier = Modifier,
        onDay: (LocalDate) -> Unit = {},
    ) {
        val month = YearMonth.of(2026, 12)
        val days =
            (1..month.lengthOfMonth())
                .map { month.atDay(it) }
                .filter { it.dayOfMonth != 20 }
                .associateWith { day(it, clickable = it.dayOfMonth != 21) }
        TgMonthCalendar(
            month = month,
            days = days,
            onDay = onDay,
            onPrev = {},
            onNext = {},
            canPrev = true,
            canNext = true,
            modifier = modifier,
        )
    }
}
