package dev.trening.designsystem.gallery

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import dev.trening.designsystem.component.CORE_QUALIFIERS
import dev.trening.designsystem.component.SystemFontScaleRule
import dev.trening.designsystem.component.TG_CALENDAR_LEGEND_TAG
import dev.trening.designsystem.component.TG_LINE_CHART_CANVAS_TAG
import dev.trening.designsystem.component.TG_OVERFLOW_MENU_TAG
import dev.trening.designsystem.component.tgCalendarDayTag
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgLayoutGalleryTest {
    @get:Rule(order = 0)
    val systemFont = SystemFontScaleRule(2f)

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @Test
    fun themeGalleryContainsRedesignComponents() {
        composeRule.setContent { TgThemeGallery(Modifier.fillMaxSize()) }
        composeRule.onNodeWithTag(TG_LAYOUT_GALLERY_TAG).assertExists()
        TgLayoutGallerySections.forEach { title ->
            check(composeRule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()) { "Nema sekcije $title" }
        }
        composeRule.onNodeWithTag(TG_CALENDAR_LEGEND_TAG).assertExists()
        composeRule.onNodeWithTag(TG_OVERFLOW_MENU_TAG).assertExists()
        composeRule.onNodeWithTag(TG_LINE_CHART_CANVAS_TAG, useUnmergedTree = true).assertExists()
        // traka nedelje i mesec prikazuju isti "danas"
        val today = tgCalendarDayTag(LocalDate.of(2026, 12, 8))
        composeRule.onAllNodesWithTag(today).assertCountEquals(2)
        composeRule.onNodeWithText("Naslov sekcije").assertExists()
        composeRule.onNodeWithText("Zakačeno: glavna akcija").assertExists()
    }
}
