package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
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

private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

/** Zaglavlje ekrana, meni ⋮, naslov sekcije, nivoi kartice i zakačena akcija. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = CORE_QUALIFIERS)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TgScreenChromeTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun headerWithoutBackShowsOnlyHeadingTitle() {
        composeRule.setCoreContent { TgScreenHeader(title = "Plan") }
        composeRule.onNodeWithText("Plan").assert(isHeading)
        composeRule.onNodeWithText("Nazad").assertDoesNotExist()
        composeRule.onNodeWithTag(TG_OVERFLOW_MENU_TAG).assertDoesNotExist()
    }

    @Test
    fun headerBackIsTaggedAndAtLeast48dp() {
        var backs = 0
        composeRule.setCoreContent {
            TgScreenHeader(title = "Dan", onBack = { backs++ }, backModifier = Modifier.testTag("nazad"))
        }
        composeRule
            .onNodeWithTag("nazad")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertEquals(1, backs)
    }

    @Test
    fun headerAtFontScaleTwoPutsTitleBelowButtonsWithoutClipping() {
        composeRule.setCoreContent(fontScale = 2f) {
            TgScreenHeader(
                title = "Istorija ciklusa",
                onBack = {},
                modifier = Modifier.padding(horizontal = TgTheme.spacing.gutter),
            ) { TgOverflowMenu(listOf(TgMenuItem("Stavka", onClick = {}))) }
        }
        val back = composeRule.onNodeWithText("Nazad").getUnclippedBoundsInRoot()
        val title = composeRule.onNodeWithText("Istorija ciklusa").getUnclippedBoundsInRoot()
        assertTrue("naslov nije ispod dugmeta Nazad", title.top >= back.bottom - 1.dp)
        composeRule.onNodeWithTag(TG_OVERFLOW_MENU_TAG).assertWidthIsAtLeast(48.dp)
        composeRule.assertCoreNoClipping()
    }

    @Test
    fun overflowMenuOpensRunsItemAndCloses() {
        val clicked = mutableListOf<String>()
        composeRule.setCoreContent {
            TgOverflowMenu(
                listOf(
                    TgMenuItem("Svi ciklusi", onClick = { clicked += "svi" }),
                    TgMenuItem("Prekini ciklus", onClick = { clicked += "prekini" }, destructive = true, testTag = "x"),
                ),
            )
        }
        composeRule
            .onNodeWithTag(TG_OVERFLOW_MENU_TAG)
            .assertContentDescriptionEquals("Još opcija")
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("Svi ciklusi").assertDoesNotExist()
        composeRule.onNodeWithTag(TG_OVERFLOW_MENU_TAG).performClick()
        composeRule.onNodeWithText("Svi ciklusi").assertHeightIsAtLeast(56.dp)
        composeRule.onNodeWithTag("x").performClick()
        composeRule.onNodeWithText("Svi ciklusi").assertDoesNotExist()
        assertEquals(listOf("prekini"), clicked)
    }

    @Test
    fun overflowMenuWithoutItemsIsNotShown() {
        composeRule.setCoreContent { TgOverflowMenu(emptyList()) }
        composeRule.onNodeWithTag(TG_OVERFLOW_MENU_TAG).assertDoesNotExist()
    }

    @Test
    fun sectionTitleKeepsOriginalTextAsHeading() {
        composeRule.setCoreContent { TgSectionTitle("Rezultati testova", Modifier.testTag("sekcija")) }
        composeRule.onNodeWithText("Rezultati testova").assert(isHeading)
        composeRule.onNodeWithTag("sekcija").assertExists()
    }

    @Test
    fun cardTonesRenderContentAndKeepClick() {
        var clicks = 0
        composeRule.setCoreContent {
            Column {
                TgCardTone.entries.forEach { tone ->
                    TgCard(tone = tone, onClick = { clicks++ }) { Text("Kartica ${tone.name}") }
                }
            }
        }
        TgCardTone.entries.forEach {
            composeRule.onNodeWithText("Kartica ${it.name}").assertHeightIsAtLeast(48.dp).performClick()
        }
        assertEquals(TgCardTone.entries.size, clicks)
    }

    @Test
    fun bottomActionHoldsFullWidthPrimaryButtonAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            TgBottomAction {
                TgButton(
                    text = "Upiši kako je prošlo",
                    onClick = {},
                    size = TgButtonSize.Large,
                    modifier = Modifier.fillMaxWidth().testTag("glavno"),
                )
                TgButton(text = "Prijavi problem", onClick = {}, variant = TgButtonVariant.Ghost)
            }
        }
        // 360dp minus dva guttera od 12dp
        composeRule.onNodeWithTag("glavno").assertWidthIsAtLeast(336.dp).assertHeightIsAtLeast(56.dp)
        composeRule.assertCoreNoClipping()
    }
}
