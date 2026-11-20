package dev.trening.designsystem.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import dev.trening.designsystem.theme.TgIcons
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
class TgListAndEmptyTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun plainListItemIsMergedAndNotClickable() {
        composeRule.setCoreContent { TgListItem(headline = "Naslov", supporting = "Opis") }
        composeRule.onNodeWithText("Naslov").assertHasNoClickAction().assertHeightIsAtLeast(56.dp)
        composeRule.onNodeWithText("Opis").assertExists()
    }

    @Test
    fun clickableListItemHasButtonRoleAndInvokesClick() {
        var clicks = 0
        composeRule.setCoreContent {
            TgListItem(headline = "Red", leadingIcon = TgIcons.timer, onClick = { clicks++ })
        }
        composeRule
            .onNodeWithText("Red")
            .assert(hasRole(Role.Button))
            .assertHasClickAction()
            .performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun disabledListItemIsNotEnabled() {
        var clicks = 0
        composeRule.setCoreContent { TgListItem(headline = "Red", onClick = { clicks++ }, enabled = false) }
        composeRule.onNodeWithText("Red").assertIsNotEnabled().performClick()
        assertEquals(0, clicks)
    }

    @Test
    fun listItemRendersWithoutClippingAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            TgListItem(
                headline = "Tempo i pauze između serija",
                supporting = "Podešavanje trajanja pauze",
                leadingIcon = TgIcons.timer,
                trailing = { TgBadge(text = "Novo") },
                onClick = {},
            )
        }
        composeRule.assertCoreNoClipping()
    }

    @Test
    fun separatorIsOneDpThickInBothOrientations() {
        composeRule.setCoreContent {
            Column {
                TgSeparator(Modifier.testTag("h"))
                Row(Modifier.height(24.dp)) { TgSeparator(Modifier.testTag("v"), vertical = true) }
            }
        }
        composeRule.onNodeWithTag("h").assertHeightIsEqualTo(1.dp)
        composeRule.onNodeWithTag("v").assertWidthIsEqualTo(1.dp)
    }

    @Test
    fun emptyStateShowsTitleDescriptionAndAction() {
        var clicks = 0
        composeRule.setCoreContent {
            TgEmptyState(
                title = "Nema plana",
                description = "Napravi prvi plan.",
                icon = TgIcons.info,
                action = { TgButton(text = "Napravi plan", onClick = { clicks++ }) },
            )
        }
        composeRule.onNodeWithText("Nema plana").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        composeRule.onNodeWithText("Napravi prvi plan.").assertExists()
        composeRule.onNodeWithText("Napravi plan").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(1, clicks)
    }

    @Test
    fun emptyStateRendersWithoutClippingAtFontScaleTwo() {
        composeRule.setCoreContent(fontScale = 2f) {
            TgEmptyState(
                title = "Još nema odrađenih treninga",
                description = "Kad završiš prvi trening, ovde će se pojaviti istorija.",
                icon = TgIcons.info,
                action = { TgButton(text = "Počni trening", onClick = {}) },
            )
        }
        composeRule.assertCoreNoClipping()
    }
}
